package io.github.kakusuke.migraphe.gradle;

import static org.assertj.core.api.Assertions.*;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.gradle.testkit.runner.BuildResult;
import org.gradle.testkit.runner.GradleRunner;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class MigrapheValidateTaskFunctionalTest {

    @TempDir Path testProjectDir;

    @BeforeEach
    void setUp() throws IOException {
        String buildScript =
                """
                plugins {
                    id("io.github.kakusuke.migraphe")
                }
                """;
        Files.writeString(testProjectDir.resolve("build.gradle.kts"), buildScript);
        Files.writeString(testProjectDir.resolve("settings.gradle.kts"), "");
    }

    @Test
    void shouldSucceedWithMinimalProject() throws IOException {
        // migraphe.yaml のみの最小プロジェクト（targets/tasks なし）
        String projectYaml =
                """
                project:
                  name: test-project
                history:
                  target: test-db
                """;
        Files.writeString(testProjectDir.resolve("migraphe.yaml"), projectYaml);

        BuildResult result =
                GradleRunner.create()
                        .withProjectDir(testProjectDir.toFile())
                        .withPluginClasspath()
                        .withArguments("migrapheValidate")
                        .build();

        assertThat(result.getOutput()).contains("Validation successful");
    }

    @Test
    void shouldFailWithMissingProjectConfig() {
        // migraphe.yaml がない場合
        BuildResult result =
                GradleRunner.create()
                        .withProjectDir(testProjectDir.toFile())
                        .withPluginClasspath()
                        .withArguments("migrapheValidate")
                        .forwardOutput()
                        .buildAndFail();

        assertThat(result.getOutput()).contains("Validation failed");
    }

    @Test
    void shouldReportUnknownPluginType() throws IOException {
        // TestKit 環境では PostgreSQL プラグインが利用できないため、unknown type として報告される
        createProjectWithTargets(testProjectDir);

        BuildResult result =
                GradleRunner.create()
                        .withProjectDir(testProjectDir.toFile())
                        .withPluginClasspath()
                        .withArguments("migrapheValidate")
                        .forwardOutput()
                        .buildAndFail();

        assertThat(result.getOutput()).contains("Unknown plugin type 'postgresql'");
        assertThat(result.getOutput()).contains("Validation failed");
    }

    @Test
    void shouldSupportCustomBaseDir() throws IOException {
        // カスタムベースディレクトリ（最小プロジェクト）
        Path dbDir = testProjectDir.resolve("db");
        Files.createDirectories(dbDir);

        String projectYaml =
                """
                project:
                  name: test-project
                history:
                  target: test-db
                """;
        Files.writeString(dbDir.resolve("migraphe.yaml"), projectYaml);

        String buildScript =
                """
                plugins {
                    id("io.github.kakusuke.migraphe")
                }

                migraphe {
                    baseDir.set(layout.projectDirectory.dir("db"))
                }
                """;
        Files.writeString(testProjectDir.resolve("build.gradle.kts"), buildScript);

        BuildResult result =
                GradleRunner.create()
                        .withProjectDir(testProjectDir.toFile())
                        .withPluginClasspath()
                        .withArguments("migrapheValidate")
                        .build();

        assertThat(result.getOutput()).contains("Validation successful");
    }

    @Test
    void shouldReportMultipleErrors() throws IOException {
        // 複数のエラーがある場合
        String projectYaml =
                """
                project:
                  name: test-project
                history:
                  target: test-db
                """;
        Files.writeString(testProjectDir.resolve("migraphe.yaml"), projectYaml);

        // targets/test-db.yaml に type がない
        Path targetsDir = testProjectDir.resolve("targets");
        Files.createDirectories(targetsDir);
        Files.writeString(
                targetsDir.resolve("test-db.yaml"), "jdbc_url: jdbc:postgresql://localhost");

        BuildResult result =
                GradleRunner.create()
                        .withProjectDir(testProjectDir.toFile())
                        .withPluginClasspath()
                        .withArguments("migrapheValidate")
                        .forwardOutput()
                        .buildAndFail();

        assertThat(result.getOutput()).contains("Missing required property 'type'");
        assertThat(result.getOutput()).contains("Validation failed");
    }

    @Test
    void shouldSupportVariablesDsl() throws IOException {
        // variables DSL を使用した build.gradle.kts でビルドが成功すること
        String projectYaml =
                """
                project:
                  name: test-project
                history:
                  target: test-db
                """;
        Files.writeString(testProjectDir.resolve("migraphe.yaml"), projectYaml);

        String buildScript =
                """
                plugins {
                    id("io.github.kakusuke.migraphe")
                }

                migraphe {
                    variables.set(mapOf(
                        "DB_HOST" to "localhost",
                        "DB_USER" to "testuser"
                    ))
                }
                """;
        Files.writeString(testProjectDir.resolve("build.gradle.kts"), buildScript);

        BuildResult result =
                GradleRunner.create()
                        .withProjectDir(testProjectDir.toFile())
                        .withPluginClasspath()
                        .withArguments("migrapheValidate")
                        .build();

        assertThat(result.getOutput()).contains("Validation successful");
    }

    @Test
    void shouldResolveATaskValueFromTheVariablesDsl() throws IOException {
        Files.writeString(
                testProjectDir.resolve("migraphe.yaml"),
                """
                project:
                  name: test-project
                history:
                  target: test-db
                """);
        Path targetsDir = testProjectDir.resolve("targets");
        Files.createDirectories(targetsDir);
        Files.writeString(targetsDir.resolve("test-db.yaml"), "type: noop\n");
        Path tasksDir = testProjectDir.resolve("tasks/test-db");
        Files.createDirectories(tasksDir);
        Files.writeString(
                tasksDir.resolve("001_create.yaml"),
                """
                name: Create ${schema}
                target: test-db
                up: CREATE SCHEMA ${schema};
                down: DROP SCHEMA ${schema};
                """);
        Files.writeString(
                testProjectDir.resolve("build.gradle.kts"),
                """
                plugins {
                    id("io.github.kakusuke.migraphe")
                }

                migraphe {
                    variables.set(mapOf("schema" to "app"))
                }
                """);

        BuildResult result =
                GradleRunner.create()
                        .withProjectDir(testProjectDir.toFile())
                        .withPluginClasspath()
                        .withArguments("migrapheValidate")
                        .build();

        assertThat(result.getOutput()).contains("Validation successful");
    }

    @Test
    void shouldValidateWithScanRoot() throws IOException {
        // scan-root でタスクディレクトリをサブディレクトリに変更した場合も成功すること
        Files.writeString(
                testProjectDir.resolve("migraphe.yaml"),
                """
                project:
                  name: test-project
                  scan-root: subdir
                history:
                  target: test-db
                """);
        Path subTargets = testProjectDir.resolve("subdir/targets");
        Files.createDirectories(subTargets);
        Files.writeString(subTargets.resolve("test-db.yaml"), "type: noop\n");

        BuildResult result =
                GradleRunner.create()
                        .withProjectDir(testProjectDir.toFile())
                        .withPluginClasspath()
                        .withArguments("migrapheValidate")
                        .build();

        assertThat(result.getOutput()).contains("Validation successful");
    }

    @Test
    void shouldFailWhenEnvOptionNamesAMissingOverlay() throws IOException {
        String projectYaml =
                """
                project:
                  name: test-project
                history:
                  target: test-db
                """;
        Files.writeString(testProjectDir.resolve("migraphe.yaml"), projectYaml);

        BuildResult result =
                GradleRunner.create()
                        .withProjectDir(testProjectDir.toFile())
                        .withPluginClasspath()
                        .withArguments("migrapheValidate", "--env", "prodction")
                        .buildAndFail();

        assertThat(result.getOutput()).contains("prodction");
    }

    @Test
    void shouldApplyEnvironmentOverlayFromProjectProperty() throws IOException {
        createProjectOverriddenByProductionOverlay(testProjectDir);

        BuildResult result =
                GradleRunner.create()
                        .withProjectDir(testProjectDir.toFile())
                        .withPluginClasspath()
                        .withArguments("migrapheValidate", "-Pmigraphe.env=production")
                        .build();

        assertThat(result.getOutput()).contains("Validation successful");
    }

    @Test
    void shouldApplyEnvironmentOverlayFromExtension() throws IOException {
        createProjectOverriddenByProductionOverlay(testProjectDir);
        Files.writeString(
                testProjectDir.resolve("build.gradle.kts"),
                """
                plugins {
                    id("io.github.kakusuke.migraphe")
                }
                migraphe {
                    env = "production"
                }
                """);

        BuildResult result =
                GradleRunner.create()
                        .withProjectDir(testProjectDir.toFile())
                        .withPluginClasspath()
                        .withArguments("migrapheValidate")
                        .build();

        // オーバーレイの type が採用されるので検証が通る
        assertThat(result.getOutput()).contains("Validation successful");
    }

    /**
     * ベースの target type は未登録だが、production オーバーレイが noop へ差し替えるプロジェクトを作る。 オーバーレイが適用されなければ "Unknown
     * plugin type" で失敗するので、適用の有無が観測できる。
     */
    private void createProjectOverriddenByProductionOverlay(Path baseDir) throws IOException {
        Files.writeString(
                baseDir.resolve("migraphe.yaml"),
                """
                project:
                  name: test-project
                history:
                  target: test-db
                """);
        Path targetsDir = Files.createDirectories(baseDir.resolve("targets"));
        Files.writeString(targetsDir.resolve("test-db.yaml"), "type: not-a-registered-plugin\n");
        Path environmentsDir = Files.createDirectories(baseDir.resolve("environments"));
        Files.writeString(
                environmentsDir.resolve("production.yaml"),
                """
                target:
                  test-db:
                    type: noop
                """);
    }

    private void createProjectWithTargets(Path baseDir) throws IOException {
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
                jdbc_url: jdbc:postgresql://localhost:5432/testdb
                username: testuser
                password: testpass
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
}
