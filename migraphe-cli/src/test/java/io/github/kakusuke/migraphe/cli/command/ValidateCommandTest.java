package io.github.kakusuke.migraphe.cli.command;

import static org.assertj.core.api.Assertions.*;

import io.github.kakusuke.migraphe.core.plugin.PluginRegistry;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

@SuppressWarnings("NullAway.Init")
class ValidateCommandTest {

    @TempDir Path tempDir;

    private PluginRegistry pluginRegistry;
    private ByteArrayOutputStream outputStream;
    private ByteArrayOutputStream errorStream;
    private PrintStream originalOut;
    private PrintStream originalErr;

    @BeforeEach
    void setUp() {
        pluginRegistry = new PluginRegistry();
        pluginRegistry.loadFromClasspath();

        outputStream = new ByteArrayOutputStream();
        errorStream = new ByteArrayOutputStream();
        originalOut = System.out;
        originalErr = System.err;
        System.setOut(new PrintStream(outputStream));
        System.setErr(new PrintStream(errorStream));
    }

    @AfterEach
    void tearDown() {
        System.setOut(originalOut);
        System.setErr(originalErr);
    }

    @Test
    void shouldReturnSuccessForValidConfiguration() throws IOException {
        // Given: 正しい設定ファイル
        createValidProject(tempDir);
        ValidateCommand command = new ValidateCommand(tempDir, pluginRegistry, null, false);

        // When
        int exitCode = command.execute();

        // Then
        assertThat(exitCode).isEqualTo(0);
        String output = outputStream.toString(StandardCharsets.UTF_8);
        assertThat(output).contains("Validation");
        assertThat(output).contains("OK");
        assertThat(output).contains("Validation successful");
    }

    @Test
    void shouldReturnFailureForMissingProjectConfig() throws IOException {
        // Given: migraphe.yaml が存在しない
        Files.createDirectories(tempDir.resolve("targets"));
        Files.createDirectories(tempDir.resolve("tasks"));
        ValidateCommand command = new ValidateCommand(tempDir, pluginRegistry, null, false);

        // When
        int exitCode = command.execute();

        // Then
        assertThat(exitCode).isEqualTo(1);
        String output = outputStream.toString(StandardCharsets.UTF_8);
        assertThat(output).contains("FAIL");
        assertThat(output).contains("migraphe.yaml");
    }

    @Test
    void shouldReturnFailureForMissingTargetType() throws IOException {
        // Given: target の type が欠落
        createProjectWithMissingTargetType(tempDir);
        ValidateCommand command = new ValidateCommand(tempDir, pluginRegistry, null, false);

        // When
        int exitCode = command.execute();

        // Then
        assertThat(exitCode).isEqualTo(1);
        String output = outputStream.toString(StandardCharsets.UTF_8);
        assertThat(output).contains("FAIL");
        assertThat(output).contains("type");
    }

    @Test
    void shouldListATaskErrorFoundUnderEveryConfigurationUnderTasks() throws IOException {
        // Given: overlay があり、task の target がどの構成でも存在しない
        createValidProject(tempDir);
        Files.writeString(
                tempDir.resolve("tasks").resolve("test-db").resolve("001_create_users.yaml"),
                """
                name: Create users table
                target: nonexistent
                up: CREATE TABLE users (id SERIAL PRIMARY KEY);
                down: DROP TABLE users;
                """);
        Path environmentsDir = tempDir.resolve("environments");
        Files.createDirectories(environmentsDir);
        Files.writeString(environmentsDir.resolve("dev.yaml"), "greeting: dev\n");
        ValidateCommand command = new ValidateCommand(tempDir, pluginRegistry, null, false);

        // When
        int exitCode = command.execute();

        // Then
        assertThat(exitCode).isEqualTo(1);
        String output = outputStream.toString(StandardCharsets.UTF_8);
        assertThat(output)
                .contains("Checking tasks (1)... FAIL")
                .contains(
                        "[base, env: dev] tasks/test-db/001_create_users.yaml: Target"
                                + " 'nonexistent' not found");
    }

    @Test
    void shouldListABrokenOverlayWhenEveryOverlayIsChecked() throws IOException {
        // Given: --env なしで、読めない overlay がある
        createValidProject(tempDir);
        Path environmentsDir = tempDir.resolve("environments");
        Files.createDirectories(environmentsDir);
        Files.writeString(environmentsDir.resolve("dev.yaml"), "a: [unclosed\n");
        ValidateCommand command = new ValidateCommand(tempDir, pluginRegistry, null, false);

        // When
        int exitCode = command.execute();

        // Then
        assertThat(exitCode).isEqualTo(1);
        String output = outputStream.toString(StandardCharsets.UTF_8);
        assertThat(output)
                .contains("Checking environment overlays... FAIL")
                .contains("[env: dev] environments/dev.yaml: Invalid YAML");
    }

    @Test
    void shouldDisplayErrorCountInSummary() throws IOException {
        // Given: 複数のエラー
        createProjectWithMultipleErrors(tempDir);
        ValidateCommand command = new ValidateCommand(tempDir, pluginRegistry, null, false);

        // When
        int exitCode = command.execute();

        // Then
        assertThat(exitCode).isEqualTo(1);
        String output = outputStream.toString(StandardCharsets.UTF_8);
        assertThat(output).contains("Validation failed with");
        assertThat(output).contains("errors");
    }

    @Test
    void shouldUseColorsWhenEnabled() throws IOException {
        // Given: 色が有効
        createValidProject(tempDir);
        ValidateCommand command = new ValidateCommand(tempDir, pluginRegistry, null, true);

        // When
        command.execute();

        // Then: 出力にANSI色コードが含まれる
        String output = outputStream.toString(StandardCharsets.UTF_8);
        assertThat(output).contains("\u001B[");
    }

    @Test
    void shouldNotUseColorsWhenDisabled() throws IOException {
        // Given: 色が無効
        createValidProject(tempDir);
        ValidateCommand command = new ValidateCommand(tempDir, pluginRegistry, null, false);

        // When
        command.execute();

        // Then: 出力にANSI色コードが含まれない
        String output = outputStream.toString(StandardCharsets.UTF_8);
        assertThat(output).doesNotContain("\u001B[32m"); // green
        assertThat(output).doesNotContain("\u001B[31m"); // red
    }

    @Test
    void shouldFailWhenPluginsDeclaredButLockfileMissing() throws IOException {
        createValidProject(tempDir);
        // 既存 migraphe.yaml に plugins: 追加 (lock は配置しない)
        Files.writeString(
                tempDir.resolve("migraphe.yaml"),
                """
                project:
                  name: test-project
                history:
                  target: test-db
                plugins:
                  - io.example:plugin-a:1.0
                """);
        ValidateCommand command = new ValidateCommand(tempDir, pluginRegistry, null, false);

        int exitCode = command.execute();

        assertThat(exitCode).isEqualTo(1);
        String output = outputStream.toString(StandardCharsets.UTF_8);
        assertThat(output).contains("FAIL");
        assertThat(output).contains("migraphe.lock.yaml");
    }

    @Test
    void shouldDisplayCheckingSteps() throws IOException {
        // Given: 正しい設定ファイル
        createValidProject(tempDir);
        ValidateCommand command = new ValidateCommand(tempDir, pluginRegistry, null, false);

        // When
        command.execute();

        // Then: 各ステップが表示される
        String output = outputStream.toString(StandardCharsets.UTF_8);
        assertThat(output).contains("project configuration");
        assertThat(output).contains("targets");
        assertThat(output).contains("tasks");
        assertThat(output).contains("dependencies");
        assertThat(output).contains("graph structure");
    }

    // Helper methods

    @Test
    void shouldFailWhenNamedEnvironmentOverlayIsMissing() throws IOException {
        // Given: 正しい設定だが environments/ が無い
        createValidProject(tempDir);
        ValidateCommand command = new ValidateCommand(tempDir, pluginRegistry, "prodction", false);

        // When: 存在しないオーバーレイ名を指定
        int exitCode = command.execute();

        // Then: 黙って無視せず検証エラーとして報告する
        assertThat(exitCode).isEqualTo(1);
        assertThat(outputStream.toString(StandardCharsets.UTF_8)).contains("prodction");
    }

    @Test
    void shouldShowEveryErrorIncludingThoseNotTiedToAFile() throws IOException {
        // Given: オーバーレイが、壊れた task キー・target のない task・type の誤った target を定義する
        createValidProject(tempDir);
        Path environmentsDir = tempDir.resolve("environments");
        Files.createDirectories(environmentsDir);
        Files.writeString(
                environmentsDir.resolve("production.yaml"),
                """
                task:
                  test-db/broken: Broken
                  test-db/003_seed:
                    name: Seed
                target:
                  broken-db:
                    type: not-a-registered-plugin
                """);
        ValidateCommand command = new ValidateCommand(tempDir, pluginRegistry, "production", false);

        // When
        int exitCode = command.execute();

        // Then: どのエラーも出力に現れる
        assertThat(exitCode).isEqualTo(1);
        assertThat(outputStream.toString(StandardCharsets.UTF_8))
                .contains("task.test-db/broken")
                .contains("task test-db/003_seed (no task file; defined by task.* keys)")
                .contains("target broken-db (no target file; defined by target.* keys)")
                .contains("Validation failed with 3 errors.");
    }

    @Test
    void shouldListAFileLessTaskOrTargetUnderItsSectionAndCountIds() throws IOException {
        createValidProject(tempDir);
        Path environmentsDir = tempDir.resolve("environments");
        Files.createDirectories(environmentsDir);
        Files.writeString(
                environmentsDir.resolve("production.yaml"),
                """
                task:
                  test-db/003_seed:
                    name: Seed
                target:
                  broken-db:
                    type: not-a-registered-plugin
                """);
        ValidateCommand command = new ValidateCommand(tempDir, pluginRegistry, "production", false);

        command.execute();

        String newline = System.lineSeparator();
        assertThat(outputStream.toString(StandardCharsets.UTF_8))
                .contains(
                        "Checking targets (2)... FAIL"
                                + newline
                                + "  × target broken-db (no target file; defined by target.* keys):"
                                + " Unknown plugin type 'not-a-registered-plugin'"
                                + newline
                                + "Checking tasks (2)... FAIL"
                                + newline
                                + "  × task test-db/003_seed (no task file; defined by task.*"
                                + " keys): Missing required property 'target'"
                                + newline)
                .doesNotContain("Checking other configuration...");
    }

    @Test
    void shouldListAFileLessTaskOrTargetFoundUnderAnOverlayUnderItsSection() throws IOException {
        createValidProject(tempDir);
        Path environmentsDir = tempDir.resolve("environments");
        Files.createDirectories(environmentsDir);
        Files.writeString(
                environmentsDir.resolve("production.yaml"),
                """
                task:
                  test-db/003_seed:
                    name: Seed
                target:
                  broken-db:
                    type: not-a-registered-plugin
                """);
        ValidateCommand command = new ValidateCommand(tempDir, pluginRegistry, null, false);

        command.execute();

        String newline = System.lineSeparator();
        assertThat(outputStream.toString(StandardCharsets.UTF_8))
                .contains(
                        "Checking targets (2)... FAIL"
                                + newline
                                + "  × [env: production] target broken-db (no target file; defined"
                                + " by target.* keys): Unknown plugin type"
                                + " 'not-a-registered-plugin'"
                                + newline
                                + "Checking tasks (2)... FAIL"
                                + newline
                                + "  × [env: production] task test-db/003_seed (no task file;"
                                + " defined by task.* keys): Missing required property 'target'"
                                + newline)
                .doesNotContain("Checking other configuration...");
    }

    @Test
    void shouldCountAnUnparsableFileInItsSection() throws IOException {
        createValidProject(tempDir);
        Files.writeString(tempDir.resolve("targets/broken-db.yaml"), "type: [unclosed\n");
        Files.writeString(tempDir.resolve("tasks/test-db/002_broken.yaml"), "name: [unclosed\n");
        ValidateCommand command = new ValidateCommand(tempDir, pluginRegistry, null, false);

        command.execute();

        String newline = System.lineSeparator();
        assertThat(outputStream.toString(StandardCharsets.UTF_8))
                .contains("Checking targets (2)... FAIL" + newline + "  × targets/broken-db.yaml:")
                .contains(
                        "Checking tasks (2)... FAIL"
                                + newline
                                + "  × tasks/test-db/002_broken.yaml:");
    }

    @Test
    void shouldListEachErrorOnlyUnderItsOwnSection() throws IOException {
        createValidProject(tempDir);
        Path environmentsDir = tempDir.resolve("environments");
        Files.createDirectories(environmentsDir);
        Files.writeString(
                environmentsDir.resolve("Circular.yaml"),
                """
                task:
                  test-db/003_seed:
                    name: Seed
                """);
        Path nestedTasksDir = tempDir.resolve("tasks").resolve("targets");
        Files.createDirectories(nestedTasksDir);
        Files.writeString(
                nestedTasksDir.resolve("seed.yaml"),
                """
                name: Seed
                target: missing-db
                up: INSERT INTO users VALUES (1);
                down: DELETE FROM users;
                """);
        ValidateCommand command = new ValidateCommand(tempDir, pluginRegistry, null, false);

        command.execute();

        String newline = System.lineSeparator();
        assertThat(outputStream.toString(StandardCharsets.UTF_8))
                .contains("Checking targets (1)... OK" + newline)
                .contains("Checking tasks (3)... FAIL" + newline)
                .contains("Checking graph structure... OK" + newline);
    }

    @Test
    void shouldListATaskFileUnderADirectoryNamedEnvironmentsUnderTasks() throws IOException {
        createValidProject(tempDir);
        Path nestedTasksDir = tempDir.resolve("tasks").resolve("environments");
        Files.createDirectories(nestedTasksDir);
        Files.writeString(
                nestedTasksDir.resolve("seed.yaml"),
                """
                name: Seed
                target: missing-db
                up: INSERT INTO users VALUES (1);
                down: DELETE FROM users;
                """);
        ValidateCommand command = new ValidateCommand(tempDir, pluginRegistry, null, false);

        command.execute();

        String newline = System.lineSeparator();
        assertThat(outputStream.toString(StandardCharsets.UTF_8))
                .contains("Checking tasks (2)... FAIL" + newline)
                .doesNotContain("Checking environment overlays...");
    }

    @Test
    void shouldListAMissingDependencyOfATaskUnderADirectoryNamedTargetsUnderDependencies()
            throws IOException {
        createValidProject(tempDir);
        Path nestedTasksDir = tempDir.resolve("tasks").resolve("targets");
        Files.createDirectories(nestedTasksDir);
        Files.writeString(
                nestedTasksDir.resolve("seed.yaml"),
                """
                name: Seed
                target: test-db
                dependencies:
                  - missing-dep
                up: INSERT INTO users VALUES (1);
                down: DELETE FROM users;
                """);
        ValidateCommand command = new ValidateCommand(tempDir, pluginRegistry, null, false);

        command.execute();

        String newline = System.lineSeparator();
        assertThat(outputStream.toString(StandardCharsets.UTF_8))
                .contains("Checking targets (1)... OK" + newline)
                .contains("Checking dependencies... FAIL" + newline);
    }

    @Test
    void shouldListATaskErrorUnderTasksWhateverWordsItsIdContains() throws IOException {
        createValidProject(tempDir);
        Path tasksDir = tempDir.resolve("tasks").resolve("test-db");
        String taskWithoutName =
                """
                target: test-db
                up: SELECT 1;
                down: SELECT 1;
                """;
        Files.writeString(tasksDir.resolve("migraphe.yaml"), taskWithoutName);
        Files.writeString(tasksDir.resolve("add_Dependency_Circular.yaml"), taskWithoutName);
        ValidateCommand command = new ValidateCommand(tempDir, pluginRegistry, null, false);

        command.execute();

        String newline = System.lineSeparator();
        assertThat(outputStream.toString(StandardCharsets.UTF_8))
                .contains("Checking project configuration... OK" + newline)
                .contains("Checking tasks (3)... FAIL" + newline)
                .contains("Checking dependencies... OK" + newline)
                .contains("Checking graph structure... OK" + newline);
    }

    @Test
    void shouldListATaskErrorUnderTasksWhateverWordsItsValuesContain() throws IOException {
        createValidProject(tempDir);
        Files.writeString(
                tempDir.resolve("tasks").resolve("test-db").resolve("seed.yaml"),
                """
                name: Seed
                target: "x: Dependency 'y"
                up: SELECT 1;
                down: SELECT 1;
                """);
        ValidateCommand command = new ValidateCommand(tempDir, pluginRegistry, null, false);

        command.execute();

        String newline = System.lineSeparator();
        assertThat(outputStream.toString(StandardCharsets.UTF_8))
                .contains("Checking tasks (2)... FAIL" + newline)
                .contains("Checking dependencies... OK" + newline);
    }

    @Test
    void shouldStopAtTheProjectWhenAnOverlaySetsAProjectValueThatDoesNotBind() throws IOException {
        createValidProject(tempDir);
        Path environmentsDir = tempDir.resolve("environments");
        Files.createDirectories(environmentsDir);
        Files.writeString(
                environmentsDir.resolve("production.yaml"),
                """
                execution:
                  max-parallelism: abc
                """);
        ValidateCommand command = new ValidateCommand(tempDir, pluginRegistry, "production", false);

        command.execute();

        String newline = System.lineSeparator();
        assertThat(outputStream.toString(StandardCharsets.UTF_8))
                .contains("Checking project configuration... FAIL" + newline)
                .contains("execution.max-parallelism")
                .doesNotContain("Checking targets")
                .doesNotContain("Checking other configuration");
    }

    private void createValidProject(Path baseDir) throws IOException {
        String projectYaml =
                """
                project:
                  name: test-project
                history:
                  target: test-db
                """;
        Files.writeString(baseDir.resolve("migraphe.yaml"), projectYaml);

        Path targetsDir = baseDir.resolve("targets");
        Files.createDirectories(targetsDir);
        String targetYaml =
                """
                type: postgresql
                jdbc_url: jdbc:postgresql://localhost:5432/test
                username: test
                password: test
                """;
        Files.writeString(targetsDir.resolve("test-db.yaml"), targetYaml);

        Path tasksDir = baseDir.resolve("tasks").resolve("test-db");
        Files.createDirectories(tasksDir);
        String taskYaml =
                """
                name: Create users table
                target: test-db
                up: CREATE TABLE users (id SERIAL PRIMARY KEY);
                down: DROP TABLE users;
                """;
        Files.writeString(tasksDir.resolve("001_create_users.yaml"), taskYaml);
    }

    private void createProjectWithMissingTargetType(Path baseDir) throws IOException {
        String projectYaml =
                """
                project:
                  name: test-project
                history:
                  target: test-db
                """;
        Files.writeString(baseDir.resolve("migraphe.yaml"), projectYaml);

        Path targetsDir = baseDir.resolve("targets");
        Files.createDirectories(targetsDir);
        String targetYaml =
                """
                jdbc_url: jdbc:postgresql://localhost:5432/test
                username: test
                password: test
                """;
        Files.writeString(targetsDir.resolve("test-db.yaml"), targetYaml);
    }

    private void createProjectWithMultipleErrors(Path baseDir) throws IOException {
        String projectYaml =
                """
                project:
                  name: test-project
                history:
                  target: test-db
                """;
        Files.writeString(baseDir.resolve("migraphe.yaml"), projectYaml);

        Path targetsDir = baseDir.resolve("targets");
        Files.createDirectories(targetsDir);
        String targetYaml =
                """
                type: postgresql
                jdbc_url: jdbc:postgresql://localhost:5432/test
                username: test
                password: test
                """;
        Files.writeString(targetsDir.resolve("test-db.yaml"), targetYaml);

        Path tasksDir = baseDir.resolve("tasks").resolve("test-db");
        Files.createDirectories(tasksDir);

        // エラー1: 存在しない dependency
        String task1Yaml =
                """
                name: Task 1
                target: test-db
                dependencies:
                  - missing-dep
                up: SELECT 1;
                down: SELECT 1;
                """;
        Files.writeString(tasksDir.resolve("task1.yaml"), task1Yaml);

        // エラー2: 存在しない target
        String task2Yaml =
                """
                name: Task 2
                target: nonexistent-target
                up: SELECT 1;
                down: SELECT 1;
                """;
        Files.writeString(tasksDir.resolve("task2.yaml"), task2Yaml);
    }
}
