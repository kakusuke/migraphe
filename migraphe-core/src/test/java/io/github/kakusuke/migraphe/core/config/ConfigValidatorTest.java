package io.github.kakusuke.migraphe.core.config;

import static org.assertj.core.api.Assertions.*;

import io.github.kakusuke.migraphe.core.plugin.PluginRegistry;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

@SuppressWarnings("NullAway.Init")
class ConfigValidatorTest {

    @TempDir Path tempDir;

    private PluginRegistry pluginRegistry;
    private ConfigValidator validator;

    @BeforeEach
    void setUp() {
        pluginRegistry = new PluginRegistry();
        pluginRegistry.loadFromClasspath();
        validator = new ConfigValidator(pluginRegistry);
    }

    @Test
    void shouldReturnValidForCorrectConfiguration() throws IOException {
        // Given: 正しい設定ファイル
        createValidProject(tempDir);

        // When
        ConfigValidator.ValidationOutput result = validator.validate(tempDir);

        // Then
        assertThat(result.isValid()).isTrue();
        assertThat(result.errors()).isEmpty();
    }

    @Test
    void shouldDetectMissingProjectConfig() throws IOException {
        // Given: migraphe.yaml が存在しない
        Files.createDirectories(tempDir.resolve("targets"));
        Files.createDirectories(tempDir.resolve("tasks"));

        // When
        ConfigValidator.ValidationOutput result = validator.validate(tempDir);

        // Then
        assertThat(result.isValid()).isFalse();
        assertThat(result.errors()).anyMatch(e -> e.contains("migraphe.yaml"));
    }

    @Test
    void shouldDetectMissingTargetType() throws IOException {
        // Given: target の type が欠落
        createProjectWithMissingTargetType(tempDir);

        // When
        ConfigValidator.ValidationOutput result = validator.validate(tempDir);

        // Then
        assertThat(result.isValid()).isFalse();
        assertThat(result.errors()).anyMatch(e -> e.contains("type"));
    }

    @Test
    void shouldAcceptATargetWithARawTaggedValue() throws IOException {
        // Given: !raw タグ付きの値を持つ target
        createValidProject(tempDir);
        Files.writeString(
                tempDir.resolve("targets").resolve("test-db.yaml"),
                """
                type: postgresql
                jdbc_url: jdbc:postgresql://localhost:5432/test
                username: test
                password: !raw "pa$$word"
                """);

        // When
        ConfigValidator.ValidationOutput result = validator.validate(tempDir);

        // Then
        assertThat(result.isValid()).isTrue();
        assertThat(result.errors()).isEmpty();
    }

    @Test
    void shouldAcceptATaskWithARawTaggedValue() throws IOException {
        // Given: !raw タグ付きの up: を持つタスク
        createValidProject(tempDir);
        Files.writeString(
                tempDir.resolve("tasks").resolve("test-db").resolve("001_create_users.yaml"),
                """
                name: Create users table
                target: test-db
                up: !raw "DO $$ BEGIN NULL; END $$;"
                down: DROP TABLE users;
                """);

        // When
        ConfigValidator.ValidationOutput result = validator.validate(tempDir);

        // Then
        assertThat(result.isValid()).isTrue();
        assertThat(result.errors()).isEmpty();
    }

    @Test
    void shouldDetectARawTaggedTaskThatNeitherRollsBackNorSaysWhyNot() throws IOException {
        // Given: !raw タグ付きの up: を持ち、down: も no_way_back: も無いタスク
        createValidProject(tempDir);
        Files.writeString(
                tempDir.resolve("tasks").resolve("test-db").resolve("002_do_block.yaml"),
                """
                name: Run a DO block
                target: test-db
                up: !raw "DO $$ BEGIN NULL; END $$;"
                """);

        // When
        ConfigValidator.ValidationOutput result = validator.validate(tempDir);

        // Then
        assertThat(result.isValid()).isFalse();
        assertThat(result.errors()).anyMatch(e -> e.contains("no_way_back"));
    }

    @Test
    void shouldDetectATaskThatNeitherRollsBackNorSaysWhyNot() throws IOException {
        // Given: down: も no_way_back: も無いタスク
        createValidProject(tempDir);
        Files.writeString(
                tempDir.resolve("tasks").resolve("test-db").resolve("002_drop_legacy.yaml"),
                """
                name: Drop legacy column
                target: test-db
                up: ALTER TABLE users DROP COLUMN legacy;
                """);

        // When
        ConfigValidator.ValidationOutput result = validator.validate(tempDir);

        // Then
        assertThat(result.isValid()).isFalse();
        assertThat(result.errors()).anyMatch(e -> e.contains("no_way_back"));
    }

    @Test
    void shouldDetectMissingTaskName() throws IOException {
        // Given: task の name が欠落
        createProjectWithMissingTaskName(tempDir);

        // When
        ConfigValidator.ValidationOutput result = validator.validate(tempDir);

        // Then
        assertThat(result.isValid()).isFalse();
        assertThat(result.errors()).anyMatch(e -> e.contains("name"));
    }

    @Test
    void shouldDetectNonExistentTarget() throws IOException {
        // Given: task が存在しない target を参照
        createProjectWithNonExistentTarget(tempDir);

        // When
        ConfigValidator.ValidationOutput result = validator.validate(tempDir);

        // Then
        assertThat(result.isValid()).isFalse();
        assertThat(result.errors())
                .anyMatch(e -> e.contains("nonexistent") && e.contains("Target"));
    }

    @Test
    void shouldDetectNonExistentDependency() throws IOException {
        // Given: task が存在しない dependency を参照
        createProjectWithNonExistentDependency(tempDir);

        // When
        ConfigValidator.ValidationOutput result = validator.validate(tempDir);

        // Then
        assertThat(result.isValid()).isFalse();
        assertThat(result.errors())
                .anyMatch(e -> e.contains("missing-task") && e.contains("Dependency"));
    }

    @Test
    void shouldDetectCircularDependency() throws IOException {
        // Given: 循環依存
        createProjectWithCircularDependency(tempDir);

        // When
        ConfigValidator.ValidationOutput result = validator.validate(tempDir);

        // Then
        assertThat(result.isValid()).isFalse();
        assertThat(result.errors()).anyMatch(e -> e.toLowerCase(Locale.ROOT).contains("circular"));
    }

    @Test
    void shouldDetectCircularDependencyBetweenRawTaggedTasks() throws IOException {
        // Given: !raw タグ付きの up: を持つタスク同士の循環依存
        createProjectWithCircularDependency(tempDir);
        Path tasksDir = tempDir.resolve("tasks").resolve("test-db");
        Files.writeString(
                tasksDir.resolve("a.yaml"),
                """
                name: Task A
                target: test-db
                dependencies:
                  - test-db/b
                up: !raw "DO $$ BEGIN NULL; END $$;"
                down: SELECT 1;
                """);
        Files.writeString(
                tasksDir.resolve("b.yaml"),
                """
                name: Task B
                target: test-db
                dependencies:
                  - test-db/a
                up: !raw "DO $$ BEGIN NULL; END $$;"
                down: SELECT 1;
                """);

        // When
        ConfigValidator.ValidationOutput result = validator.validate(tempDir);

        // Then
        assertThat(result.isValid()).isFalse();
        assertThat(result.errors()).anyMatch(e -> e.toLowerCase(Locale.ROOT).contains("circular"));
    }

    @Test
    void shouldAccumulateMultipleErrors() throws IOException {
        // Given: 複数のエラー
        createProjectWithMultipleErrors(tempDir);

        // When
        ConfigValidator.ValidationOutput result = validator.validate(tempDir);

        // Then
        assertThat(result.isValid()).isFalse();
        assertThat(result.errors()).hasSizeGreaterThanOrEqualTo(2);
    }

    @Test
    void shouldValidateUsingScanRootForTargetsAndTasks() throws IOException {
        Files.writeString(
                tempDir.resolve("migraphe.yaml"),
                """
                project:
                  name: test
                  scan-root: subdir
                history:
                  target: db1
                """);
        Path subTargets = tempDir.resolve("subdir/targets");
        Files.createDirectories(subTargets);
        Files.writeString(subTargets.resolve("db1.yaml"), "type: noop\n");

        Path subTasks = tempDir.resolve("subdir/tasks/db1");
        Files.createDirectories(subTasks);
        Files.writeString(
                subTasks.resolve("create.yaml"),
                """
                name: Create
                target: db1
                up: "Create table"
                down: "Drop table"
                """);

        ConfigValidator.ValidationOutput result = validator.validate(tempDir);

        assertThat(result.errors()).isEmpty();
        assertThat(result.isValid()).isTrue();
    }

    // Helper methods to create test projects

    @Test
    void shouldReportMissingEnvironmentOverlayAsValidationError() throws IOException {
        // Given: environments/ が無い正しいプロジェクト
        createValidProject(tempDir);

        // When: 存在しないオーバーレイ名で検証（例外ではなく検証エラーとして報告する）
        ConfigValidator.ValidationOutput result = validator.validate(tempDir, "prodction");

        // Then
        assertThat(result.isValid()).isFalse();
        assertThat(result.errors()).anyMatch(e -> e.contains("prodction"));
    }

    @Test
    void shouldAcceptAnEnvironmentOverlayWithARawTaggedValue() throws IOException {
        // Given: !raw タグ付きの値を持つオーバーレイ
        createValidProject(tempDir);
        Path environmentsDir = tempDir.resolve("environments");
        Files.createDirectories(environmentsDir);
        Files.writeString(
                environmentsDir.resolve("production.yaml"),
                """
                target:
                  test-db:
                    password: !raw "pa$$word"
                """);

        // When
        ConfigValidator.ValidationOutput result = validator.validate(tempDir, "production");

        // Then
        assertThat(result.isValid()).isTrue();
        assertThat(result.errors()).isEmpty();
    }

    @Test
    void shouldValidateTargetTypeIntroducedByEnvironmentOverlay() throws IOException {
        // Given: ベースは正しいが、オーバーレイが未知のプラグイン型に差し替える
        createValidProject(tempDir);
        Path environmentsDir = tempDir.resolve("environments");
        Files.createDirectories(environmentsDir);
        Files.writeString(
                environmentsDir.resolve("production.yaml"),
                """
                target:
                  test-db:
                    type: not-a-registered-plugin
                """);

        // 対照群: ベースの type: postgresql は妥当で、エラーはオーバーレイの下でだけ出る
        assertThat(validator.validate(tempDir).errors())
                .isNotEmpty()
                .allMatch(e -> e.startsWith("[env: production] "));

        // When: オーバーレイ適用時は実際に使われる型を検証する
        ConfigValidator.ValidationOutput result = validator.validate(tempDir, "production");

        // Then
        assertThat(result.isValid()).isFalse();
        assertThat(result.errors()).anyMatch(e -> e.contains("not-a-registered-plugin"));
    }

    @Test
    void shouldAcceptTargetTypeFixedByEnvironmentOverlay() throws IOException {
        // Given: ベースの type は未登録だが、オーバーレイが正しい型へ差し替える
        createValidProject(tempDir);
        Files.writeString(
                tempDir.resolve("targets").resolve("test-db.yaml"),
                """
                type: not-a-registered-plugin
                jdbc_url: jdbc:postgresql://localhost:5432/test
                username: test
                """);
        Path environmentsDir = tempDir.resolve("environments");
        Files.createDirectories(environmentsDir);
        Files.writeString(
                environmentsDir.resolve("production.yaml"),
                """
                target:
                  test-db:
                    type: postgresql
                """);

        // When
        ConfigValidator.ValidationOutput result = validator.validate(tempDir, "production");

        // Then: オーバーレイが勝つので妥当（ファイル単体の検証で終わっていない証拠）
        assertThat(result.errors()).isEmpty();
    }

    @Test
    void shouldResolveATargetTypeFromAVariable() throws IOException {
        // Given: target の type が migraphe.yaml の変数で決まる
        createValidProject(tempDir);
        Files.writeString(
                tempDir.resolve("migraphe.yaml"),
                """
                project:
                  name: test-project
                history:
                  target: test-db
                dbtype: postgresql
                """);
        Files.writeString(
                tempDir.resolve("targets").resolve("test-db.yaml"),
                """
                type: ${dbtype}
                jdbc_url: jdbc:postgresql://localhost:5432/test
                username: test
                password: test
                """);

        // When
        ConfigValidator.ValidationOutput result = validator.validate(tempDir);

        // Then
        assertThat(result.errors()).isEmpty();
    }

    @Test
    void shouldAcceptATaskWhoseTargetComesFromAnEnvironmentOverlay() throws IOException {
        // Given: task ファイルに target がなく、オーバーレイが与える
        createValidProject(tempDir);
        Files.writeString(
                tempDir.resolve("tasks").resolve("test-db").resolve("001_create_users.yaml"),
                """
                name: Create users table
                up: CREATE TABLE users (id SERIAL PRIMARY KEY);
                down: DROP TABLE users;
                """);
        Path environmentsDir = tempDir.resolve("environments");
        Files.createDirectories(environmentsDir);
        Files.writeString(
                environmentsDir.resolve("production.yaml"),
                """
                task:
                  test-db/001_create_users:
                    target: test-db
                """);

        // When
        ConfigValidator.ValidationOutput result = validator.validate(tempDir, "production");

        // Then
        assertThat(result.errors()).isEmpty();
    }

    @Test
    void shouldReportAnUnresolvableVariableInATask() throws IOException {
        // Given: task が未定義の変数を参照する
        createValidProject(tempDir);
        Files.writeString(
                tempDir.resolve("tasks").resolve("test-db").resolve("001_create_users.yaml"),
                """
                name: Create users table
                target: test-db
                up: CREATE SCHEMA ${app.schema};
                down: DROP SCHEMA ${app.schema};
                """);

        // When
        ConfigValidator.ValidationOutput result = validator.validate(tempDir);

        // Then
        assertThat(result.errors())
                .anyMatch(
                        e ->
                                e.startsWith("tasks/test-db/001_create_users.yaml: ")
                                        && e.contains("app.schema"));
    }

    @Test
    void shouldReportASelfReferencingVariableInATask() throws IOException {
        // Given: task が自分自身を参照する変数を使う
        createValidProject(tempDir);
        Files.writeString(
                tempDir.resolve("migraphe.yaml"),
                """
                project:
                  name: test-project
                history:
                  target: test-db
                loop: ${loop}
                """);
        Files.writeString(
                tempDir.resolve("tasks").resolve("test-db").resolve("001_create_users.yaml"),
                """
                name: Create ${loop}
                target: test-db
                up: CREATE TABLE users (id SERIAL PRIMARY KEY);
                down: DROP TABLE users;
                """);

        // When
        ConfigValidator.ValidationOutput result = validator.validate(tempDir);

        // Then
        assertThat(result.errors())
                .anyMatch(e -> e.startsWith("tasks/test-db/001_create_users.yaml: "));
    }

    @Test
    void shouldReportASelfReferencingEnabledOnce() throws IOException {
        createValidProject(tempDir);
        Files.writeString(
                tempDir.resolve("migraphe.yaml"),
                """
                project:
                  name: test-project
                history:
                  target: test-db
                loop: ${loop}
                """);
        Files.writeString(
                tempDir.resolve("tasks").resolve("test-db").resolve("002_seed.yaml"),
                """
                name: Seed
                target: test-db
                enabled: ${loop}
                up: INSERT INTO users DEFAULT VALUES;
                down: DELETE FROM users;
                """);

        ConfigValidator.ValidationOutput result = validator.validate(tempDir);

        assertThat(result.errors())
                .filteredOn(e -> e.startsWith("tasks/test-db/002_seed.yaml: "))
                .hasSize(1);
    }

    @Test
    void shouldReportAnUnresolvableVariableInATargetType() throws IOException {
        // Given: target の type が未定義の変数を参照する
        createValidProject(tempDir);
        Files.writeString(
                tempDir.resolve("targets").resolve("test-db.yaml"),
                """
                type: ${db.type}
                jdbc_url: jdbc:postgresql://localhost:5432/test
                """);

        // When
        ConfigValidator.ValidationOutput result = validator.validate(tempDir);

        // Then
        assertThat(result.errors())
                .anyMatch(e -> e.startsWith("targets/test-db.yaml: ") && e.contains("db.type"))
                .noneMatch(e -> e.contains("Missing required property 'type'"));
    }

    @Test
    void shouldReportAnUnresolvableVariableInATargetValueOtherThanType() throws IOException {
        // Given: target の type 以外の値が未定義の変数を参照する
        createValidProject(tempDir);
        Files.writeString(
                tempDir.resolve("targets").resolve("test-db.yaml"),
                """
                type: postgresql
                jdbc_url: jdbc:postgresql://${db.host}:5432/test
                username: test
                password: test
                """);

        // When
        ConfigValidator.ValidationOutput result = validator.validate(tempDir);

        // Then
        assertThat(result.errors())
                .anyMatch(e -> e.startsWith("targets/test-db.yaml: ") && e.contains("db.host"));
    }

    @Test
    void shouldReportASelfReferencingVariableInATargetType() throws IOException {
        // Given: target の type が自分自身を参照する変数を使う
        createValidProject(tempDir);
        Files.writeString(
                tempDir.resolve("migraphe.yaml"),
                """
                project:
                  name: test-project
                history:
                  target: test-db
                loop: ${loop}
                """);
        Files.writeString(
                tempDir.resolve("targets").resolve("test-db.yaml"),
                """
                type: ${loop}
                jdbc_url: jdbc:postgresql://localhost:5432/test
                """);

        // When
        ConfigValidator.ValidationOutput result = validator.validate(tempDir);

        // Then
        assertThat(result.errors()).anyMatch(e -> e.startsWith("targets/test-db.yaml: "));
    }

    @Test
    void shouldValidateATaskDefinedOnlyByConfigurationKeys() throws IOException {
        // Given: ファイルのない task をオーバーレイが定義し、ファイルの task がそれに依存する
        createValidProject(tempDir);
        Files.writeString(
                tempDir.resolve("tasks").resolve("test-db").resolve("001_create_users.yaml"),
                """
                name: Create users table
                target: test-db
                dependencies:
                  - test-db/seed
                up: CREATE TABLE users (id SERIAL PRIMARY KEY);
                down: DROP TABLE users;
                """);
        Path environmentsDir = tempDir.resolve("environments");
        Files.createDirectories(environmentsDir);
        Files.writeString(
                environmentsDir.resolve("production.yaml"),
                """
                task:
                  test-db/seed:
                    name: Seed
                    target: test-db
                    up: SELECT 1;
                    down: SELECT 1;
                """);

        // When
        ConfigValidator.ValidationOutput result = validator.validate(tempDir, "production");

        // Then: ファイルのない task も task として数えられ、依存が解決する
        assertThat(result.errors()).isEmpty();
    }

    @Test
    void shouldValidateATargetDefinedOnlyByConfigurationKeys() throws IOException {
        // Given: ファイルのない target をオーバーレイが 2 つ定義し、片方の type が誤っている
        createValidProject(tempDir);
        Files.writeString(
                tempDir.resolve("tasks").resolve("test-db").resolve("001_create_users.yaml"),
                """
                name: Create users table
                target: replica-db
                up: CREATE TABLE users (id SERIAL PRIMARY KEY);
                down: DROP TABLE users;
                """);
        Path environmentsDir = tempDir.resolve("environments");
        Files.createDirectories(environmentsDir);
        Files.writeString(
                environmentsDir.resolve("production.yaml"),
                """
                target:
                  replica-db:
                    type: postgresql
                    jdbc_url: jdbc:postgresql://localhost:5432/replica
                    username: test
                    password: test
                  broken-db:
                    type: not-a-registered-plugin
                """);

        // When
        ConfigValidator.ValidationOutput result = validator.validate(tempDir, "production");

        // Then: ファイルのない target も target として数えられ、type も検査される
        assertThat(result.errors())
                .noneMatch(e -> e.contains("replica-db"))
                .anyMatch(e -> e.contains("Unknown plugin type 'not-a-registered-plugin'"));
    }

    @Test
    void shouldNameAFileLessTaskOrTargetByItsIdRatherThanAFile() throws IOException {
        // Given: オーバーレイが、ファイルのない task（target なし）と target（type 誤り）を定義する
        createValidProject(tempDir);
        Path environmentsDir = tempDir.resolve("environments");
        Files.createDirectories(environmentsDir);
        Files.writeString(
                environmentsDir.resolve("production.yaml"),
                """
                task:
                  test-db/003_seed_userz:
                    name: Seed users
                target:
                  broken-db:
                    type: not-a-registered-plugin
                """);

        // When
        ConfigValidator.ValidationOutput result = validator.validate(tempDir, "production");

        // Then
        assertThat(result.errors())
                .noneMatch(e -> e.contains("tasks/test-db/003_seed_userz.yaml"))
                .noneMatch(e -> e.contains("targets/broken-db.yaml"))
                .anyMatch(
                        e ->
                                e.startsWith(
                                                "task test-db/003_seed_userz (no task file;"
                                                        + " defined by task.* keys): ")
                                        && e.contains("'target'"))
                .anyMatch(
                        e ->
                                e.startsWith(
                                        "target broken-db (no target file; defined by"
                                                + " target.* keys): "));
    }

    @Test
    void shouldReportATaskKeyThatNamesNoField() throws IOException {
        // Given: オーバーレイの task がマップではなくスカラー
        createValidProject(tempDir);
        Path environmentsDir = tempDir.resolve("environments");
        Files.createDirectories(environmentsDir);
        Files.writeString(
                environmentsDir.resolve("production.yaml"),
                """
                task:
                  test-db/seed: Seed
                """);

        // When
        ConfigValidator.ValidationOutput result = validator.validate(tempDir, "production");

        // Then
        assertThat(result.errors()).anyMatch(e -> e.contains("task.test-db/seed"));
    }

    @Test
    void shouldReportADependencyOnADisabledTaskAsDisabled() throws IOException {
        // Given: 有効なタスクが、無効なタスクに依存する
        createValidProject(tempDir);
        Path tasksDir = tempDir.resolve("tasks").resolve("test-db");
        Files.writeString(
                tasksDir.resolve("seed.yaml"),
                """
                name: Seed
                target: test-db
                enabled: false
                up: SELECT 1;
                down: SELECT 1;
                """);
        Files.writeString(
                tasksDir.resolve("report.yaml"),
                """
                name: Report
                target: test-db
                enabled: true
                dependencies:
                  - test-db/seed
                up: SELECT 1;
                down: SELECT 1;
                """);

        // When
        ConfigValidator.ValidationOutput result = validator.validate(tempDir);

        // Then
        assertThat(result.errors())
                .containsExactly(
                        "tasks/test-db/report.yaml: Dependency 'test-db/seed' is disabled"
                                + " (enabled: is false)");
        assertThat(result.problems())
                .extracting(ConfigValidator.Problem::kind)
                .containsExactly(ConfigValidator.Kind.DEPENDENCY);
    }

    @Test
    void shouldReportADependencyOnADisabledTaskWhoseValuesCannotBeResolvedAsDisabled()
            throws IOException {
        createValidProject(tempDir);
        Path tasksDir = tempDir.resolve("tasks").resolve("test-db");
        Files.writeString(
                tasksDir.resolve("seed.yaml"),
                """
                name: Seed
                target: test-db
                enabled: false
                up: ${undefined}
                down: SELECT 1;
                """);
        Files.writeString(
                tasksDir.resolve("report.yaml"),
                """
                name: Report
                target: test-db
                enabled: true
                dependencies:
                  - test-db/seed
                up: SELECT 1;
                down: SELECT 1;
                """);

        ConfigValidator.ValidationOutput result = validator.validate(tempDir);

        assertThat(result.errors())
                .contains(
                        "tasks/test-db/report.yaml: Dependency 'test-db/seed' is disabled"
                                + " (enabled: is false)");
    }

    @Test
    void shouldReportAnEnabledValueThatIsNotABoolean() throws IOException {
        // Given: enabled: の値が true/false 以外
        createValidProject(tempDir);
        Files.writeString(
                tempDir.resolve("tasks").resolve("test-db").resolve("seed.yaml"),
                """
                name: Seed
                target: test-db
                enabled: ture
                up: SELECT 1;
                down: SELECT 1;
                """);

        // When
        ConfigValidator.ValidationOutput result = validator.validate(tempDir);

        // Then
        assertThat(result.errors())
                .containsExactly(
                        "tasks/test-db/seed.yaml: enabled: of task test-db/seed must be true or"
                                + " false, but is: ture");
        assertThat(result.problems())
                .extracting(ConfigValidator.Problem::kind)
                .containsExactly(ConfigValidator.Kind.TASK);
    }

    @Test
    void shouldCheckADisabledTaskUnderTheConfigurationThatDisablesIt() throws IOException {
        createValidProject(tempDir);
        Path environmentsDir = tempDir.resolve("environments");
        Files.createDirectories(environmentsDir);
        Files.writeString(
                environmentsDir.resolve("prod.yaml"),
                """
                task:
                  test-db/sed:
                    enabled: false
                """);

        ConfigValidator.ValidationOutput result = validator.validate(tempDir, "prod");

        assertThat(result.errors())
                .contains(
                        "task test-db/sed (no task file; defined by task.* keys): Missing"
                                + " required property 'target'");
    }

    @Test
    void shouldTreatATaskWithAnInvalidEnabledAsDeclaringIt() throws IOException {
        createValidProject(tempDir);
        Path tasksDir = tempDir.resolve("tasks").resolve("test-db");
        Files.writeString(
                tasksDir.resolve("seed.yaml"),
                """
                name: Seed
                target: test-db
                enabled: true
                up: SELECT 1;
                down: SELECT 1;
                """);
        Files.writeString(
                tasksDir.resolve("more_seed.yaml"),
                """
                name: More seed
                target: test-db
                enabled: ture
                dependencies:
                  - test-db/seed
                up: SELECT 1;
                down: SELECT 1;
                """);

        ConfigValidator.ValidationOutput result = validator.validate(tempDir);

        assertThat(result.errors())
                .singleElement()
                .satisfies(
                        e ->
                                assertThat(e)
                                        .startsWith("tasks/test-db/more_seed.yaml: ")
                                        .contains("ture"));
    }

    @Test
    void shouldReportATaskWithoutEnabledThatDependsOnOneWithIt() throws IOException {
        // Given: enabled: を宣言しないタスクが、宣言するタスク（値は true）に依存する
        createValidProject(tempDir);
        Path tasksDir = tempDir.resolve("tasks").resolve("test-db");
        Files.writeString(
                tasksDir.resolve("seed.yaml"),
                """
                name: Seed
                target: test-db
                enabled: true
                up: SELECT 1;
                down: SELECT 1;
                """);
        Files.writeString(
                tasksDir.resolve("report.yaml"),
                """
                name: Report
                target: test-db
                dependencies:
                  - test-db/seed
                up: SELECT 1;
                down: SELECT 1;
                """);
        Files.writeString(
                tasksDir.resolve("more_seed.yaml"),
                """
                name: More seed
                target: test-db
                enabled: true
                dependencies:
                  - test-db/seed
                up: SELECT 1;
                down: SELECT 1;
                """);

        // When
        ConfigValidator.ValidationOutput result = validator.validate(tempDir);

        // Then: enabled: を宣言したタスク同士の依存は問わない
        assertThat(result.errors())
                .containsExactly(
                        "tasks/test-db/report.yaml: Dependency 'test-db/seed' declares enabled:"
                                + " and this task does not; declare enabled: here too, or drop"
                                + " the dependency");
        assertThat(result.problems())
                .extracting(ConfigValidator.Problem::kind)
                .containsExactly(ConfigValidator.Kind.DEPENDENCY);
    }

    @Test
    void shouldCheckTheBaseConfigurationAndEveryOverlayWhenNoEnvironmentIsGiven()
            throws IOException {
        // Given: dev でだけ有効になる seed は、dev でだけ target が壊れている。report の依存は全構成で未定義
        createValidProject(tempDir);
        Path tasksDir = tempDir.resolve("tasks").resolve("test-db");
        Files.writeString(
                tasksDir.resolve("seed.yaml"),
                """
                name: Seed
                target: ${seed.target:test-db}
                enabled: ${seed.enabled:false}
                up: SELECT 1;
                down: SELECT 1;
                """);
        Files.writeString(
                tasksDir.resolve("report.yaml"),
                """
                name: Report
                target: test-db
                dependencies:
                  - test-db/nothing
                up: SELECT 1;
                down: SELECT 1;
                """);
        Path environmentsDir = tempDir.resolve("environments");
        Files.createDirectories(environmentsDir);
        Files.writeString(
                environmentsDir.resolve("dev.yaml"),
                "seed:\n  enabled: true\n  target: missing-db\n");
        Files.writeString(environmentsDir.resolve("prod.yaml"), "seed:\n  enabled: false\n");

        // When
        ConfigValidator.ValidationOutput result = validator.validate(tempDir);

        // Then: 全構成で同じエラーは1行にまとめ、dev でだけ出るエラーは dev として出る
        assertThat(result.errors())
                .containsExactly(
                        "[base, env: dev, env: prod] tasks/test-db/report.yaml: Dependency"
                                + " 'test-db/nothing' not found",
                        "[env: dev] tasks/test-db/seed.yaml: Target 'missing-db' not found");
    }

    @Test
    void shouldKeepEachErrorApartFromTheConfigurationsItOccursUnder() throws IOException {
        createValidProject(tempDir);
        Path tasksDir = tempDir.resolve("tasks").resolve("test-db");
        Files.writeString(
                tasksDir.resolve("seed.yaml"),
                """
                name: Seed
                target: ${seed.target:test-db}
                enabled: ${seed.enabled:false}
                up: SELECT 1;
                down: SELECT 1;
                """);
        Files.writeString(
                tasksDir.resolve("report.yaml"),
                """
                name: Report
                target: test-db
                dependencies:
                  - test-db/nothing
                up: SELECT 1;
                down: SELECT 1;
                """);
        Path environmentsDir = tempDir.resolve("environments");
        Files.createDirectories(environmentsDir);
        Files.writeString(
                environmentsDir.resolve("dev.yaml"),
                "seed:\n  enabled: true\n  target: missing-db\n");
        Files.writeString(environmentsDir.resolve("prod.yaml"), "seed:\n  enabled: false\n");

        ConfigValidator.ValidationOutput result = validator.validate(tempDir);

        assertThat(result.problems())
                .containsExactly(
                        new ConfigValidator.Problem(
                                ConfigValidator.Kind.DEPENDENCY,
                                "tasks/test-db/report.yaml: Dependency 'test-db/nothing' not found",
                                List.of("base", "env: dev", "env: prod")),
                        new ConfigValidator.Problem(
                                ConfigValidator.Kind.TASK,
                                "tasks/test-db/seed.yaml: Target 'missing-db' not found",
                                List.of("env: dev")));
        assertThat(validator.validate(tempDir, "dev").problems())
                .containsExactly(
                        new ConfigValidator.Problem(
                                ConfigValidator.Kind.TASK,
                                "tasks/test-db/seed.yaml: Target 'missing-db' not found",
                                List.of()),
                        new ConfigValidator.Problem(
                                ConfigValidator.Kind.DEPENDENCY,
                                "tasks/test-db/report.yaml: Dependency 'test-db/nothing' not found",
                                List.of()));
    }

    @Test
    void shouldNotLetACallerChangeTheProblems() throws IOException {
        createProjectWithNonExistentTarget(tempDir);

        List<ConfigValidator.Problem> ofOneConfiguration = validator.validate(tempDir).problems();
        Files.createDirectories(tempDir.resolve("environments"));
        Files.writeString(tempDir.resolve("environments/dev.yaml"), "seed: 1\n");
        List<ConfigValidator.Problem> ofEveryConfiguration = validator.validate(tempDir).problems();

        assertThatThrownBy(ofOneConfiguration::clear)
                .isInstanceOf(UnsupportedOperationException.class);
        assertThatThrownBy(ofEveryConfiguration::clear)
                .isInstanceOf(UnsupportedOperationException.class);
    }

    @Test
    void shouldNameAFailureThatCarriesNoMessageByItsType() {
        assertThat(ConfigValidator.describe(new IllegalStateException()))
                .isEqualTo("java.lang.IllegalStateException");
        assertThat(ConfigValidator.describe(new IllegalStateException("boom"))).isEqualTo("boom");
    }

    @Test
    void shouldShowAProblemWithTheConfigurationsItOccursUnder() {
        assertThat(
                        new ConfigValidator.Problem(
                                        ConfigValidator.Kind.TASK,
                                        "tasks/a.yaml: Target 'x' not found",
                                        List.of("base", "env: dev"))
                                .display())
                .isEqualTo("[base, env: dev] tasks/a.yaml: Target 'x' not found");
        assertThat(
                        new ConfigValidator.Problem(
                                        ConfigValidator.Kind.TASK,
                                        "tasks/a.yaml: Target 'x' not found",
                                        List.of())
                                .display())
                .isEqualTo("tasks/a.yaml: Target 'x' not found");
    }

    @Test
    void shouldTellWhatEachProblemIsAbout() throws IOException {
        createValidProject(tempDir);
        Files.writeString(tempDir.resolve("targets/broken-db.yaml"), "type: \"\"\n");
        Path tasksDir = tempDir.resolve("tasks").resolve("test-db");
        Files.writeString(
                tasksDir.resolve("orphan.yaml"),
                """
                name: Orphan
                target: missing-db
                up: SELECT 1;
                down: SELECT 1;
                """);
        Files.writeString(
                tasksDir.resolve("report.yaml"),
                """
                name: Report
                target: test-db
                dependencies:
                  - test-db/nothing
                up: SELECT 1;
                down: SELECT 1;
                """);
        Files.writeString(
                tasksDir.resolve("loop.yaml"),
                """
                name: Loop
                target: test-db
                dependencies:
                  - test-db/loop
                up: SELECT 1;
                down: SELECT 1;
                """);
        Path malformedKeyProject = tempDir.resolve("malformed-key");
        Files.createDirectories(malformedKeyProject);
        createValidProject(malformedKeyProject);
        Files.createDirectories(malformedKeyProject.resolve("environments"));
        Files.writeString(
                malformedKeyProject.resolve("environments/production.yaml"),
                "task:\n  test-db/seed: Seed\n");
        Path emptyProject = tempDir.resolve("empty");
        Files.createDirectories(emptyProject);

        assertThat(validator.validate(tempDir, "nope").problems())
                .extracting(ConfigValidator.Problem::kind, ConfigValidator.Problem::message)
                .containsExactlyInAnyOrder(
                        tuple(
                                ConfigValidator.Kind.ENVIRONMENT,
                                "environments/nope.yaml: Environment overlay not found for --env"
                                        + " nope (available: (none))"),
                        tuple(
                                ConfigValidator.Kind.TARGET,
                                "targets/broken-db.yaml: Missing required property 'type'"),
                        tuple(
                                ConfigValidator.Kind.TASK,
                                "tasks/test-db/orphan.yaml: Target 'missing-db' not found"),
                        tuple(
                                ConfigValidator.Kind.DEPENDENCY,
                                "tasks/test-db/report.yaml: Dependency 'test-db/nothing' not"
                                        + " found"),
                        tuple(
                                ConfigValidator.Kind.CYCLE,
                                "Circular dependency detected: test-db/loop -> test-db/loop"));
        assertThat(validator.validate(malformedKeyProject, "production").problems())
                .extracting(ConfigValidator.Problem::kind, ConfigValidator.Problem::message)
                .containsExactly(
                        tuple(
                                ConfigValidator.Kind.OTHER,
                                "A task key must name a field of the task, such as"
                                        + " task.test-db/seed.name: task.test-db/seed"));
        assertThat(validator.validate(emptyProject).problems())
                .extracting(ConfigValidator.Problem::kind, ConfigValidator.Problem::message)
                .containsExactly(
                        tuple(
                                ConfigValidator.Kind.PROJECT,
                                "migraphe.yaml: Project configuration file not found"));
    }

    @Test
    void shouldReportADottedTaskKeyThatNamesNoField() throws IOException {
        createValidProject(tempDir);
        Path environmentsDir = tempDir.resolve("environments");
        Files.createDirectories(environmentsDir);
        Files.writeString(
                environmentsDir.resolve("production.yaml"),
                """
                task:
                  test-db/v1.0: Seed
                """);

        ConfigValidator.ValidationOutput result = validator.validate(tempDir, "production");

        assertThat(result.errors())
                .containsExactly(
                        "A task key must name a field of the task, such as"
                                + " task.\"test-db/v1.0\".name: task.\"test-db/v1.0\"");
    }

    @Test
    void shouldReportAnUnparsableFileOnceEvenWhenTheOverlayAlsoSetsItsKeys() throws IOException {
        // Given: 構文の壊れた task ファイルと target ファイルがあり、オーバーレイがそれぞれのキーも設定する
        createValidProject(tempDir);
        Files.writeString(
                tempDir.resolve("tasks").resolve("test-db").resolve("002_broken.yaml"),
                "name: [unclosed\n");
        Files.writeString(
                tempDir.resolve("targets").resolve("broken-db.yaml"), "type: [unclosed\n");
        Path environmentsDir = tempDir.resolve("environments");
        Files.createDirectories(environmentsDir);
        Files.writeString(
                environmentsDir.resolve("production.yaml"),
                """
                task:
                  test-db/002_broken:
                    name: Fixed name
                target:
                  broken-db:
                    username: test
                """);

        // When
        ConfigValidator.ValidationOutput result = validator.validate(tempDir, "production");

        // Then: 構文エラーだけが、それぞれのファイルに対して報告される
        assertThat(result.errors())
                .anyMatch(e -> e.startsWith("tasks/test-db/002_broken.yaml: Invalid YAML"))
                .anyMatch(e -> e.startsWith("targets/broken-db.yaml: Invalid YAML"))
                .noneMatch(e -> e.contains("no task file"))
                .noneMatch(e -> e.contains("no target file"));
    }

    @Test
    void shouldKeepCheckingOtherTasksPastATaskKeyThatNamesNoField() throws IOException {
        // Given: オーバーレイの task キーが壊れており、別の task ファイルには target がない
        createValidProject(tempDir);
        Files.writeString(
                tempDir.resolve("tasks").resolve("test-db").resolve("001_create_users.yaml"),
                """
                name: Create users table
                up: CREATE TABLE users (id SERIAL PRIMARY KEY);
                down: DROP TABLE users;
                """);
        Path environmentsDir = tempDir.resolve("environments");
        Files.createDirectories(environmentsDir);
        Files.writeString(
                environmentsDir.resolve("production.yaml"),
                """
                task:
                  test-db/seed: Seed
                """);

        // When
        ConfigValidator.ValidationOutput result = validator.validate(tempDir, "production");

        // Then: 壊れたキーと、もう一方の task の問題が両方報告される
        assertThat(result.errors())
                .anyMatch(e -> e.contains("task.test-db/seed"))
                .anyMatch(
                        e ->
                                e.equals(
                                        "tasks/test-db/001_create_users.yaml: Missing required"
                                                + " property 'target'"));
    }

    @Test
    void shouldReportAProjectValueFromAnEnvironmentOverlayThatDoesNotBind() throws IOException {
        // Given: オーバーレイが project レベルの値を型の合わない値で上書きする
        createValidProject(tempDir);
        Path environmentsDir = tempDir.resolve("environments");
        Files.createDirectories(environmentsDir);
        Files.writeString(
                environmentsDir.resolve("production.yaml"),
                """
                execution:
                  max-parallelism: abc
                """);

        // When
        ConfigValidator.ValidationOutput result = validator.validate(tempDir, "production");

        // Then
        assertThat(result.errors()).anyMatch(e -> e.contains("execution.max-parallelism"));
        assertThat(result.problems())
                .extracting(ConfigValidator.Problem::kind)
                .containsOnly(ConfigValidator.Kind.PROJECT);
    }

    @Test
    void shouldReportAnEmptyRequiredValueAsMissing() throws IOException {
        createValidProject(tempDir);
        Files.writeString(
                tempDir.resolve("targets/blank-db.yaml"),
                """
                type: ""
                """);
        Files.writeString(
                tempDir.resolve("tasks/test-db/002_blank.yaml"),
                """
                name: ""
                target: ""
                up: SELECT 1;
                down: SELECT 1;
                """);

        ConfigValidator.ValidationOutput result = validator.validate(tempDir);

        assertThat(result.errors())
                .containsExactlyInAnyOrder(
                        "targets/blank-db.yaml: Missing required property 'type'",
                        "tasks/test-db/002_blank.yaml: Missing required property 'name'",
                        "tasks/test-db/002_blank.yaml: Missing required property 'target'");
    }

    @Test
    void shouldCountEveryIdCheckedUnderAnyConfigurationWhenEveryOverlayIsChecked()
            throws IOException {
        createValidProject(tempDir);
        Path environmentsDir = tempDir.resolve("environments");
        Files.createDirectories(environmentsDir);
        Files.writeString(
                environmentsDir.resolve("dev.yaml"),
                """
                target:
                  dev-db:
                    type: postgresql
                    jdbc_url: jdbc:postgresql://localhost:5432/dev
                    username: dev
                    password: dev
                task:
                  test-db/002_seed:
                    name: Seed users
                    target: dev-db
                    up: INSERT INTO users DEFAULT VALUES;
                    down: DELETE FROM users;
                """);
        Files.writeString(
                environmentsDir.resolve("prod.yaml"),
                """
                target:
                  prod-db:
                    type: postgresql
                    jdbc_url: jdbc:postgresql://localhost:5432/prod
                    username: prod
                    password: prod
                task:
                  test-db/003_audit:
                    name: Audit users
                    target: prod-db
                    up: CREATE TABLE audit (id SERIAL PRIMARY KEY);
                    down: DROP TABLE audit;
                """);

        ConfigValidator.ValidationOutput result = validator.validate(tempDir);

        assertThat(result.errors()).isEmpty();
        assertThat(result.targetCount()).isEqualTo(3);
        assertThat(result.taskCount()).isEqualTo(3);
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
        // type が欠落
        String targetYaml =
                """
                jdbc_url: jdbc:postgresql://localhost:5432/test
                username: test
                password: test
                """;
        Files.writeString(targetsDir.resolve("test-db.yaml"), targetYaml);
    }

    private void createProjectWithMissingTaskName(Path baseDir) throws IOException {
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
        // name が欠落
        String taskYaml =
                """
                target: test-db
                up: CREATE TABLE users (id SERIAL PRIMARY KEY);
                down: DROP TABLE users;
                """;
        Files.writeString(tasksDir.resolve("001_create_users.yaml"), taskYaml);
    }

    private void createProjectWithNonExistentTarget(Path baseDir) throws IOException {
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
        // 存在しない target を参照
        String taskYaml =
                """
                name: Create users table
                target: nonexistent
                up: CREATE TABLE users (id SERIAL PRIMARY KEY);
                down: DROP TABLE users;
                """;
        Files.writeString(tasksDir.resolve("001_create_users.yaml"), taskYaml);
    }

    private void createProjectWithNonExistentDependency(Path baseDir) throws IOException {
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
        // 存在しない dependency を参照
        String taskYaml =
                """
                name: Create users table
                target: test-db
                dependencies:
                  - missing-task
                up: CREATE TABLE users (id SERIAL PRIMARY KEY);
                down: DROP TABLE users;
                """;
        Files.writeString(tasksDir.resolve("001_create_users.yaml"), taskYaml);
    }

    private void createProjectWithCircularDependency(Path baseDir) throws IOException {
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

        // a -> b
        String taskAYaml =
                """
                name: Task A
                target: test-db
                dependencies:
                  - test-db/b
                up: SELECT 1;
                down: SELECT 1;
                """;
        Files.writeString(tasksDir.resolve("a.yaml"), taskAYaml);

        // b -> a (循環)
        String taskBYaml =
                """
                name: Task B
                target: test-db
                dependencies:
                  - test-db/a
                up: SELECT 1;
                down: SELECT 1;
                """;
        Files.writeString(tasksDir.resolve("b.yaml"), taskBYaml);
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
