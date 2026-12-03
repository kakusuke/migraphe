package io.github.kakusuke.migraphe.core.config;

import static org.assertj.core.api.Assertions.*;

import io.github.kakusuke.migraphe.api.graph.NodeId;
import io.github.kakusuke.migraphe.api.spi.TaskDefinition;
import io.github.kakusuke.migraphe.core.plugin.PluginRegistry;
import io.smallrye.config.SmallRyeConfig;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ConfigLoaderTest {

    @Test
    void shouldLoadConfigFromYamlFiles(@TempDir Path tempDir) throws IOException {
        // Given: 完全なプロジェクト構造
        createProjectStructure(tempDir);

        ConfigLoader loader = new ConfigLoader();

        // When
        SmallRyeConfig config = loader.loadConfig(tempDir, null);

        // Then: ProjectConfig がロードされる
        ProjectConfig projectConfig = config.getConfigMapping(ProjectConfig.class);
        assertThat(projectConfig.project().name()).isEqualTo("my-migrations");
        assertThat(projectConfig.history().target()).isEqualTo("history");
    }

    @Test
    void shouldLoadTargetConfigs(@TempDir Path tempDir) throws IOException {
        // Given
        createProjectStructure(tempDir);

        ConfigLoader loader = new ConfigLoader();

        // When
        SmallRyeConfig config = loader.loadConfig(tempDir, null);

        // Then: TargetConfig がロードされる (プレフィックス付き)
        assertThat(config.getValue("target.db1.type", String.class)).isEqualTo("postgresql");
        assertThat(config.getValue("target.db1.jdbc_url", String.class))
                .isEqualTo("jdbc:postgresql://localhost:5432/mydb");
    }

    @Test
    void shouldLoadTaskConfigs(@TempDir Path tempDir) throws IOException {
        // Given
        createProjectStructure(tempDir);

        ConfigLoader loader = new ConfigLoader();

        // When
        SmallRyeConfig config = loader.loadConfig(tempDir, null);

        // Then: TaskConfig がロードされる (プレフィックス付き)
        assertThat(config.getValue("task.db1/create_users.name", String.class))
                .isEqualTo("Create users table");
        assertThat(config.getValue("task.db1/create_users.target", String.class)).isEqualTo("db1");
        assertThat(config.getValue("task.db1/create_users.up.sql", String.class))
                .contains("CREATE TABLE users");
    }

    @Test
    void shouldLoadEnvironmentVariablesWhenEnvSpecified(@TempDir Path tempDir) throws IOException {
        // Given: environments/development.yaml が存在
        createProjectStructure(tempDir);

        Path environmentsDir = tempDir.resolve("environments");
        Files.createDirectories(environmentsDir);

        Path devEnv = environmentsDir.resolve("development.yaml");
        Files.writeString(devEnv, "DB_HOST: localhost\nDB_USER: devuser\n");

        ConfigLoader loader = new ConfigLoader();

        // When: --env=development を指定
        SmallRyeConfig config = loader.loadConfig(tempDir, "development");

        // Then: 環境変数がロードされる
        assertThat(config.getValue("DB_HOST", String.class)).isEqualTo("localhost");
        assertThat(config.getValue("DB_USER", String.class)).isEqualTo("devuser");
    }

    @Test
    void shouldExpandEnvironmentVariables(@TempDir Path tempDir) throws IOException {
        // Given: 環境変数と ${VAR} を含む設定
        createProjectStructure(tempDir);

        Path environmentsDir = tempDir.resolve("environments");
        Files.createDirectories(environmentsDir);

        Path devEnv = environmentsDir.resolve("development.yaml");
        Files.writeString(devEnv, "DB_HOST: localhost\n");

        // targets/db1.yaml に ${DB_HOST} を含める
        Path targetsDir = tempDir.resolve("targets");
        Path db1Config = targetsDir.resolve("db1.yaml");
        Files.writeString(
                db1Config,
                """
                type: postgresql
                jdbc_url: jdbc:postgresql://${DB_HOST}:5432/mydb
                username: dbuser
                password: secret
                """);

        ConfigLoader loader = new ConfigLoader();

        // When
        SmallRyeConfig config = loader.loadConfig(tempDir, "development");

        // Then: ${DB_HOST} が展開される
        assertThat(config.getValue("target.db1.jdbc_url", String.class))
                .isEqualTo("jdbc:postgresql://localhost:5432/mydb");
    }

    @Test
    void shouldThrowWhenNamedEnvironmentFileIsMissing(@TempDir Path tempDir) throws IOException {
        // Given: environments/ ディレクトリが存在しない
        createProjectStructure(tempDir);

        ConfigLoader loader = new ConfigLoader();

        // When/Then: --env=production を明示したのにファイルが無ければ停止する（タイポの黙殺を防ぐ）
        assertThatThrownBy(() -> loader.loadConfig(tempDir, "production"))
                .isInstanceOf(ConfigurationException.class)
                .hasMessageContaining("production")
                .hasMessageContaining(
                        tempDir.resolve("environments").resolve("production.yaml").toString());
    }

    @Test
    void shouldListAvailableEnvironmentsWhenNamedFileIsMissing(@TempDir Path tempDir)
            throws IOException {
        // Given: 別名のオーバーレイだけが存在する（= タイポの典型）
        createProjectStructure(tempDir);
        Path environmentsDir = tempDir.resolve("environments");
        Files.createDirectories(environmentsDir);
        Files.writeString(environmentsDir.resolve("production.yaml"), "DB_HOST: prod\n");
        Files.writeString(environmentsDir.resolve("development.yaml"), "DB_HOST: dev\n");

        ConfigLoader loader = new ConfigLoader();

        // When/Then: 利用可能な名前を案内する
        assertThatThrownBy(() -> loader.loadConfig(tempDir, "prodction"))
                .isInstanceOf(ConfigurationException.class)
                .hasMessageContaining("development")
                .hasMessageContaining("production");
    }

    @Test
    void shouldLoadWithoutOverlayWhenNoEnvironmentIsRequested(@TempDir Path tempDir)
            throws IOException {
        // Given: environments/ ディレクトリが存在しない
        createProjectStructure(tempDir);

        ConfigLoader loader = new ConfigLoader();

        // When: --env 未指定（envName = null）
        SmallRyeConfig config = loader.loadConfig(tempDir, null);

        // Then: 従来どおりオーバーレイなしでロードされる
        assertThat(config).isNotNull();
        ProjectConfig projectConfig = config.getConfigMapping(ProjectConfig.class);
        assertThat(projectConfig.project().name()).isEqualTo("my-migrations");
    }

    @Test
    void shouldThrowExceptionWhenProjectConfigNotFound(@TempDir Path tempDir) {
        // Given: migraphe.yaml が存在しない
        ConfigLoader loader = new ConfigLoader();

        // When & Then
        assertThatThrownBy(() -> loader.loadConfig(tempDir, null))
                .isInstanceOf(ConfigurationException.class)
                .hasMessageContaining("Project config file not found");
    }

    @Test
    void shouldOverrideConfigWithVariables(@TempDir Path tempDir) throws IOException {
        // Given: variables で jdbc_url を上書き
        createProjectStructure(tempDir);

        ConfigLoader loader = new ConfigLoader();
        Map<String, String> variables =
                Map.of("target.db1.jdbc_url", "jdbc:postgresql://override-host:5432/overridedb");

        // When
        SmallRyeConfig config = loader.load(tempDir, variables);

        // Then: variables の値で上書きされる
        assertThat(config.getValue("target.db1.jdbc_url", String.class))
                .isEqualTo("jdbc:postgresql://override-host:5432/overridedb");
    }

    @Test
    void shouldResolveVariableExpressions(@TempDir Path tempDir) throws IOException {
        // Given: ${DB_HOST} を含むターゲット設定
        createProjectStructure(tempDir);

        // targets/db1.yaml を ${DB_HOST} を含む版に書き換え
        Path db1Config = tempDir.resolve("targets/db1.yaml");
        Files.writeString(
                db1Config,
                """
                type: postgresql
                jdbc_url: jdbc:postgresql://${DB_HOST}:5432/mydb
                username: dbuser
                password: secret
                """);

        ConfigLoader loader = new ConfigLoader();
        Map<String, String> variables = Map.of("DB_HOST", "variables-host");

        // When
        SmallRyeConfig config = loader.load(tempDir, variables);

        // Then: ${DB_HOST} が variables から解決される
        assertThat(config.getValue("target.db1.jdbc_url", String.class))
                .isEqualTo("jdbc:postgresql://variables-host:5432/mydb");
    }

    @Test
    void shouldReturnEmptyScanRootWhenNotConfigured(@TempDir Path tempDir) throws IOException {
        createProjectStructure(tempDir);

        ConfigLoader loader = new ConfigLoader();
        SmallRyeConfig config = loader.loadConfig(tempDir, null);

        assertThat(config.getConfigMapping(ProjectConfig.class).project().scanRoot())
                .isEqualTo(Optional.empty());
    }

    @Test
    void shouldScanTargetsUnderScanRoot(@TempDir Path tempDir) throws IOException {
        Files.writeString(
                tempDir.resolve("migraphe.yaml"),
                """
                project:
                  name: test
                  scan-root: subdir
                history:
                  target: h1
                """);
        Path subTargets = tempDir.resolve("subdir/targets");
        Files.createDirectories(subTargets);
        Files.writeString(
                subTargets.resolve("db1.yaml"), """
                type: noop
                """);

        ConfigLoader loader = new ConfigLoader();
        SmallRyeConfig config = loader.loadConfig(tempDir, null);

        assertThat(config.getValue("target.db1.type", String.class)).isEqualTo("noop");
    }

    @Test
    void shouldScanTasksUnderScanRoot(@TempDir Path tempDir) throws IOException {
        Files.writeString(
                tempDir.resolve("migraphe.yaml"),
                """
                project:
                  name: test
                  scan-root: subdir
                history:
                  target: db1
                """);
        Path subTasksDir = tempDir.resolve("subdir/tasks/db1");
        Files.createDirectories(subTasksDir);
        Files.writeString(
                subTasksDir.resolve("create.yaml"),
                """
                name: Create
                target: db1
                up:
                  sql: CREATE TABLE t1
                """);
        Path subTargetsDir = tempDir.resolve("subdir/targets");
        Files.createDirectories(subTargetsDir);
        Files.writeString(subTargetsDir.resolve("db1.yaml"), "type: noop\n");

        ConfigLoader loader = new ConfigLoader();
        SmallRyeConfig config = loader.loadConfig(tempDir, null);

        assertThat(config.getValue("task.db1/create.up.sql", String.class))
                .isEqualTo("CREATE TABLE t1");
    }

    @Test
    void shouldScanWithAbsoluteScanRoot(@TempDir Path tempDir, @TempDir Path externalDir)
            throws IOException {
        Files.writeString(
                tempDir.resolve("migraphe.yaml"),
                """
                project:
                  name: test
                  scan-root: %s
                history:
                  target: db1
                """
                        .formatted(externalDir.toAbsolutePath()));

        Path externalTargets = externalDir.resolve("targets");
        Files.createDirectories(externalTargets);
        Files.writeString(externalTargets.resolve("db1.yaml"), "type: noop\n");

        Path externalTasks = externalDir.resolve("tasks/db1");
        Files.createDirectories(externalTasks);
        Files.writeString(
                externalTasks.resolve("create.yaml"),
                """
                name: Create
                target: db1
                up:
                  sql: CREATE TABLE ext1
                """);

        ConfigLoader loader = new ConfigLoader();
        SmallRyeConfig config = loader.loadConfig(tempDir, null);

        assertThat(config.getValue("target.db1.type", String.class)).isEqualTo("noop");
        assertThat(config.getValue("task.db1/create.up.sql", String.class))
                .isEqualTo("CREATE TABLE ext1");
    }

    @Test
    void shouldLoadEnvironmentFileUnderScanRoot(@TempDir Path tempDir) throws IOException {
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

        Path subEnvDir = tempDir.resolve("subdir/environments");
        Files.createDirectories(subEnvDir);
        Files.writeString(subEnvDir.resolve("dev.yaml"), "DB_HOST: subdir-host\n");

        ConfigLoader loader = new ConfigLoader();
        SmallRyeConfig config = loader.loadConfig(tempDir, "dev");

        assertThat(config.getValue("DB_HOST", String.class)).isEqualTo("subdir-host");
    }

    @Test
    void shouldExpandSystemPropertyInYamlValue(@TempDir Path tempDir) throws IOException {
        createProjectStructure(tempDir);
        Path db1Config = tempDir.resolve("targets/db1.yaml");
        Files.writeString(
                db1Config,
                """
                type: postgresql
                jdbc_url: jdbc:postgresql://${TEST_DB_HOST}:5432/mydb
                username: dbuser
                password: secret
                """);
        System.setProperty("TEST_DB_HOST", "sysprop-host");
        ConfigLoader loader = new ConfigLoader();
        try {
            SmallRyeConfig config = loader.loadConfig(tempDir, null);
            assertThat(config.getValue("target.db1.jdbc_url", String.class))
                    .isEqualTo("jdbc:postgresql://sysprop-host:5432/mydb");
        } finally {
            System.clearProperty("TEST_DB_HOST");
        }
    }

    @Test
    void shouldExpandEnvVarWithEnvPrefix(@TempDir Path tempDir) throws IOException {
        createProjectStructure(tempDir);
        String pathValue = System.getenv("PATH");
        org.junit.jupiter.api.Assumptions.assumeTrue(pathValue != null);

        Path db1Config = tempDir.resolve("targets/db1.yaml");
        Files.writeString(
                db1Config,
                """
                type: postgresql
                jdbc_url: jdbc:postgresql://${env.PATH}/mydb
                username: dbuser
                password: secret
                """);
        ConfigLoader loader = new ConfigLoader();

        SmallRyeConfig config = loader.loadConfig(tempDir, null);

        assertThat(config.getValue("target.db1.jdbc_url", String.class))
                .isEqualTo("jdbc:postgresql://" + pathValue + "/mydb");
    }

    @Test
    void shouldNotExpandEnvVarWithBareKey(@TempDir Path tempDir) throws IOException {
        createProjectStructure(tempDir);
        org.junit.jupiter.api.Assumptions.assumeTrue(System.getenv("PATH") != null);

        Path db1Config = tempDir.resolve("targets/db1.yaml");
        Files.writeString(
                db1Config,
                """
                type: postgresql
                jdbc_url: jdbc:postgresql://${PATH}/mydb
                username: dbuser
                password: secret
                """);
        ConfigLoader loader = new ConfigLoader();
        SmallRyeConfig config = loader.loadConfig(tempDir, null);

        assertThatThrownBy(() -> config.getValue("target.db1.jdbc_url", String.class))
                .hasMessageContaining("SRCFG00011");
    }

    @Test
    void shouldKeepRawTaggedValueExactlyAsWritten(@TempDir Path tempDir) throws IOException {
        Files.writeString(
                tempDir.resolve("migraphe.yaml"),
                """
                project:
                  name: test
                history:
                  target: db1
                x: expanded
                """);
        Path targetsDir = tempDir.resolve("targets");
        Files.createDirectories(targetsDir);
        Files.writeString(
                targetsDir.resolve("db1.yaml"),
                """
                type: noop
                password: !raw "pa$$word ${x} ${abc"
                """);

        ConfigLoader loader = new ConfigLoader();
        SmallRyeConfig config = loader.loadConfig(tempDir, null);

        assertThat(config.getValue("target.db1.password", String.class))
                .isEqualTo("pa$$word ${x} ${abc");
    }

    @Test
    void shouldKeepRawTaggedTaskValueExactlyAsWritten(@TempDir Path tempDir) throws IOException {
        Files.writeString(
                tempDir.resolve("migraphe.yaml"),
                """
                project:
                  name: test
                history:
                  target: db1
                x: expanded
                """);
        Path targetsDir = tempDir.resolve("targets");
        Files.createDirectories(targetsDir);
        Files.writeString(targetsDir.resolve("db1.yaml"), "type: noop\n");
        Path tasksDir = tempDir.resolve("tasks/db1");
        Files.createDirectories(tasksDir);
        Files.writeString(
                tasksDir.resolve("fn.yaml"),
                """
                name: Function
                target: db1
                up: !raw "DO $$ ${x} $$"
                """);

        ConfigLoader loader = new ConfigLoader();
        SmallRyeConfig config = loader.loadConfig(tempDir, null);

        assertThat(config.getValue("task.db1/fn.up", String.class)).isEqualTo("DO $$ ${x} $$");
    }

    @Test
    void shouldBindTaskDefinitionsFromTheWholeConfiguration(@TempDir Path tempDir)
            throws IOException {
        Files.writeString(
                tempDir.resolve("migraphe.yaml"),
                """
                project:
                  name: test
                history:
                  target: db1
                greeting: base
                x: expanded
                """);
        Path targetsDir = tempDir.resolve("targets");
        Files.createDirectories(targetsDir);
        Files.writeString(targetsDir.resolve("db1.yaml"), "type: noop\n");
        Path tasksDir = tempDir.resolve("tasks/db1");
        Files.createDirectories(tasksDir);
        Files.writeString(
                tasksDir.resolve("greet.yaml"),
                """
                name: "hello ${greeting}"
                target: db1
                up: !raw "DO $$ ${x} $$"
                """);
        Path environmentsDir = tempDir.resolve("environments");
        Files.createDirectories(environmentsDir);
        Files.writeString(environmentsDir.resolve("dev.yaml"), "greeting: overlay\n");
        PluginRegistry pluginRegistry = new PluginRegistry();
        pluginRegistry.loadFromClasspath();
        ConfigLoader loader = new ConfigLoader();

        TaskDefinition<?> base =
                loader.loadTaskDefinitions(
                                tempDir, loader.loadConfig(tempDir, null), pluginRegistry)
                        .get(NodeId.of("db1/greet"));
        TaskDefinition<?> overlay =
                loader.loadTaskDefinitions(
                                tempDir, loader.loadConfig(tempDir, "dev"), pluginRegistry)
                        .get(NodeId.of("db1/greet"));

        assertThat(base.name()).isEqualTo("hello base");
        assertThat(overlay.name()).isEqualTo("hello overlay");
        assertThat(base.up()).isEqualTo("DO $$ ${x} $$");
    }

    @Test
    void shouldOverrideATaskValueFromAnEnvironmentOverlay(@TempDir Path tempDir)
            throws IOException {
        Files.writeString(
                tempDir.resolve("migraphe.yaml"),
                """
                project:
                  name: test
                history:
                  target: db1
                """);
        Path targetsDir = tempDir.resolve("targets");
        Files.createDirectories(targetsDir);
        Files.writeString(targetsDir.resolve("db1.yaml"), "type: noop\n");
        Path tasksDir = tempDir.resolve("tasks/db1");
        Files.createDirectories(tasksDir);
        Files.writeString(
                tasksDir.resolve("greet.yaml"),
                """
                name: from the task file
                target: db1
                up: SELECT 1;
                """);
        Path environmentsDir = tempDir.resolve("environments");
        Files.createDirectories(environmentsDir);
        Files.writeString(
                environmentsDir.resolve("dev.yaml"),
                """
                task:
                  db1/greet:
                    name: from the overlay
                """);
        PluginRegistry pluginRegistry = new PluginRegistry();
        pluginRegistry.loadFromClasspath();
        ConfigLoader loader = new ConfigLoader();

        TaskDefinition<?> overridden =
                loader.loadTaskDefinitions(
                                tempDir, loader.loadConfig(tempDir, "dev"), pluginRegistry)
                        .get(NodeId.of("db1/greet"));

        assertThat(overridden.name()).isEqualTo("from the overlay");
    }

    @Test
    void shouldOverrideATaskWhoseIdContainsADotFromAnEnvironmentOverlay(@TempDir Path tempDir)
            throws IOException {
        Files.writeString(
                tempDir.resolve("migraphe.yaml"),
                """
                project:
                  name: test
                history:
                  target: db1
                """);
        Path targetsDir = tempDir.resolve("targets");
        Files.createDirectories(targetsDir);
        Files.writeString(targetsDir.resolve("db1.yaml"), "type: noop\n");
        Path tasksDir = tempDir.resolve("tasks/db1");
        Files.createDirectories(tasksDir);
        Files.writeString(
                tasksDir.resolve("v1.2.yaml"),
                """
                name: from the task file
                target: db1
                up: SELECT 1;
                """);
        Path environmentsDir = tempDir.resolve("environments");
        Files.createDirectories(environmentsDir);
        Files.writeString(
                environmentsDir.resolve("dev.yaml"),
                """
                task:
                  db1/v1.2:
                    name: from the overlay
                """);
        PluginRegistry pluginRegistry = new PluginRegistry();
        pluginRegistry.loadFromClasspath();
        ConfigLoader loader = new ConfigLoader();

        TaskDefinition<?> overridden =
                loader.loadTaskDefinitions(
                                tempDir, loader.loadConfig(tempDir, "dev"), pluginRegistry)
                        .get(NodeId.of("db1/v1.2"));

        assertThat(overridden.name()).isEqualTo("from the overlay");
    }

    @Test
    void shouldDiscoverATaskDefinedOnlyByConfigurationKeys(@TempDir Path tempDir)
            throws IOException {
        Files.writeString(
                tempDir.resolve("migraphe.yaml"),
                """
                project:
                  name: test
                history:
                  target: db1
                """);
        Path targetsDir = tempDir.resolve("targets");
        Files.createDirectories(targetsDir);
        Files.writeString(targetsDir.resolve("db1.yaml"), "type: noop\n");
        Path environmentsDir = tempDir.resolve("environments");
        Files.createDirectories(environmentsDir);
        Files.writeString(
                environmentsDir.resolve("dev.yaml"),
                """
                task:
                  db1/seed:
                    name: Seed
                    target: db1
                    up: SELECT 1;
                """);
        PluginRegistry pluginRegistry = new PluginRegistry();
        pluginRegistry.loadFromClasspath();
        ConfigLoader loader = new ConfigLoader();

        Map<NodeId, TaskDefinition<?>> tasks =
                loader.loadTaskDefinitions(
                        tempDir, loader.loadConfig(tempDir, "dev"), pluginRegistry);

        assertThat(tasks).containsOnlyKeys(NodeId.of("db1/seed"));
        assertThat(tasks.get(NodeId.of("db1/seed")).name()).isEqualTo("Seed");
    }

    @Test
    void shouldLoadTasksInIdOrder(@TempDir Path tempDir) throws IOException {
        Files.writeString(
                tempDir.resolve("migraphe.yaml"),
                """
                project:
                  name: test
                history:
                  target: db1
                """);
        Path targetsDir = tempDir.resolve("targets");
        Files.createDirectories(targetsDir);
        Files.writeString(targetsDir.resolve("db1.yaml"), "type: noop\n");
        Path tasksDir = tempDir.resolve("tasks/db1");
        Files.createDirectories(tasksDir);
        for (String name : List.of("005_e", "001_a", "004_d", "002_b", "003_c")) {
            Files.writeString(
                    tasksDir.resolve(name + ".yaml"),
                    """
                    name: %s
                    target: db1
                    up: SELECT 1;
                    """
                            .formatted(name));
        }
        Path environmentsDir = tempDir.resolve("environments");
        Files.createDirectories(environmentsDir);
        Files.writeString(
                environmentsDir.resolve("dev.yaml"),
                """
                task:
                  db1/000_seed:
                    name: Seed
                    target: db1
                    up: SELECT 1;
                """);
        PluginRegistry pluginRegistry = new PluginRegistry();
        pluginRegistry.loadFromClasspath();
        ConfigLoader loader = new ConfigLoader();

        Map<NodeId, TaskDefinition<?>> tasks =
                loader.loadTaskDefinitions(
                        tempDir, loader.loadConfig(tempDir, "dev"), pluginRegistry);

        assertThat(tasks.keySet())
                .containsExactly(
                        NodeId.of("db1/000_seed"),
                        NodeId.of("db1/001_a"),
                        NodeId.of("db1/002_b"),
                        NodeId.of("db1/003_c"),
                        NodeId.of("db1/004_d"),
                        NodeId.of("db1/005_e"));
    }

    @Test
    void shouldNameATaskNoFileDeclaresByItsIdWhenItFailsToLoad(@TempDir Path tempDir)
            throws IOException {
        Files.writeString(
                tempDir.resolve("migraphe.yaml"),
                """
                project:
                  name: test
                history:
                  target: db1
                """);
        Path targetsDir = tempDir.resolve("targets");
        Files.createDirectories(targetsDir);
        Files.writeString(targetsDir.resolve("db1.yaml"), "type: noop\n");
        Path environmentsDir = tempDir.resolve("environments");
        Files.createDirectories(environmentsDir);
        Files.writeString(
                environmentsDir.resolve("dev.yaml"),
                """
                task:
                  db1/seed:
                    name: Seed
                """);
        PluginRegistry pluginRegistry = new PluginRegistry();
        pluginRegistry.loadFromClasspath();
        ConfigLoader loader = new ConfigLoader();
        SmallRyeConfig config = loader.loadConfig(tempDir, "dev");

        assertThatThrownBy(() -> loader.loadTaskDefinitions(tempDir, config, pluginRegistry))
                .isInstanceOf(ConfigurationException.class)
                .hasMessageContaining(
                        "task db1/seed (no task file; defined by task.* keys) has no target");
    }

    @Test
    void shouldRejectATaskKeyThatNamesNoField(@TempDir Path tempDir) throws IOException {
        Files.writeString(
                tempDir.resolve("migraphe.yaml"),
                """
                project:
                  name: test
                history:
                  target: db1
                """);
        Path targetsDir = tempDir.resolve("targets");
        Files.createDirectories(targetsDir);
        Files.writeString(targetsDir.resolve("db1.yaml"), "type: noop\n");
        Path environmentsDir = tempDir.resolve("environments");
        Files.createDirectories(environmentsDir);
        Files.writeString(
                environmentsDir.resolve("dev.yaml"),
                """
                task:
                  db1/seed: Seed
                """);
        PluginRegistry pluginRegistry = new PluginRegistry();
        pluginRegistry.loadFromClasspath();
        ConfigLoader loader = new ConfigLoader();
        SmallRyeConfig config = loader.loadConfig(tempDir, "dev");

        assertThatThrownBy(() -> loader.loadTaskDefinitions(tempDir, config, pluginRegistry))
                .isInstanceOf(ConfigurationException.class)
                .hasMessageContaining("task.db1/seed");
    }

    @Test
    void shouldLeaveOutATaskWhoseEnabledResolvesToFalse(@TempDir Path tempDir) throws IOException {
        Files.writeString(
                tempDir.resolve("migraphe.yaml"),
                """
                project:
                  name: test
                history:
                  target: db1
                """);
        Path targetsDir = tempDir.resolve("targets");
        Files.createDirectories(targetsDir);
        Files.writeString(targetsDir.resolve("db1.yaml"), "type: noop\n");
        Path tasksDir = tempDir.resolve("tasks/db1");
        Files.createDirectories(tasksDir);
        Files.writeString(
                tasksDir.resolve("schema.yaml"),
                """
                name: Schema
                target: db1
                up: SELECT 1;
                """);
        Files.writeString(
                tasksDir.resolve("seed.yaml"),
                """
                name: Seed
                target: db1
                enabled: ${seed.enabled:false}
                up: SELECT 1;
                """);
        Path environmentsDir = tempDir.resolve("environments");
        Files.createDirectories(environmentsDir);
        Files.writeString(
                environmentsDir.resolve("dev.yaml"),
                """
                seed:
                  enabled: true
                """);
        PluginRegistry pluginRegistry = new PluginRegistry();
        pluginRegistry.loadFromClasspath();
        ConfigLoader loader = new ConfigLoader();

        Map<NodeId, TaskDefinition<?>> base =
                loader.loadTaskDefinitions(
                        tempDir, loader.loadConfig(tempDir, null), pluginRegistry);
        Map<NodeId, TaskDefinition<?>> dev =
                loader.loadTaskDefinitions(
                        tempDir, loader.loadConfig(tempDir, "dev"), pluginRegistry);

        assertThat(base).containsOnlyKeys(NodeId.of("db1/schema"));
        assertThat(dev).containsOnlyKeys(NodeId.of("db1/schema"), NodeId.of("db1/seed"));
    }

    @Test
    void shouldRejectAnEnabledValueThatIsNotABoolean(@TempDir Path tempDir) throws IOException {
        Files.writeString(
                tempDir.resolve("migraphe.yaml"),
                """
                project:
                  name: test
                history:
                  target: db1
                """);
        Path targetsDir = tempDir.resolve("targets");
        Files.createDirectories(targetsDir);
        Files.writeString(targetsDir.resolve("db1.yaml"), "type: noop\n");
        Path tasksDir = tempDir.resolve("tasks/db1");
        Files.createDirectories(tasksDir);
        Files.writeString(
                tasksDir.resolve("seed.yaml"),
                """
                name: Seed
                target: db1
                enabled: ture
                up: SELECT 1;
                """);
        PluginRegistry pluginRegistry = new PluginRegistry();
        pluginRegistry.loadFromClasspath();
        ConfigLoader loader = new ConfigLoader();
        SmallRyeConfig config = loader.loadConfig(tempDir, null);

        assertThatThrownBy(() -> loader.loadTaskDefinitions(tempDir, config, pluginRegistry))
                .isInstanceOf(ConfigurationException.class)
                .hasMessageContaining("db1/seed")
                .hasMessageContaining("ture");
    }

    @Test
    void shouldNameTheTaskSourceWhenItsEnabledCannotBeRead(@TempDir Path tempDir)
            throws IOException {
        Files.writeString(
                tempDir.resolve("migraphe.yaml"),
                """
                project:
                  name: test
                history:
                  target: db1
                """);
        Path targetsDir = tempDir.resolve("targets");
        Files.createDirectories(targetsDir);
        Files.writeString(targetsDir.resolve("db1.yaml"), "type: noop\n");
        Path tasksDir = tempDir.resolve("tasks/db1");
        Files.createDirectories(tasksDir);
        Path seedFile = tasksDir.resolve("seed.yaml");
        Files.writeString(
                seedFile,
                """
                name: Seed
                target: db1
                enabled: ture
                up: SELECT 1;
                """);
        Path environmentsDir = tempDir.resolve("environments");
        Files.createDirectories(environmentsDir);
        Files.writeString(
                environmentsDir.resolve("dev.yaml"),
                """
                task:
                  db1/seed:
                    enabled: true
                  db1/extra:
                    name: Extra
                    target: db1
                    enabled: ${task.db1/extra.enabled}
                    up: SELECT 1;
                """);
        PluginRegistry pluginRegistry = new PluginRegistry();
        pluginRegistry.loadFromClasspath();
        ConfigLoader loader = new ConfigLoader();
        SmallRyeConfig baseConfig = loader.loadConfig(tempDir, null);
        SmallRyeConfig devConfig = loader.loadConfig(tempDir, "dev");

        assertThatThrownBy(() -> loader.loadTaskDefinitions(tempDir, baseConfig, pluginRegistry))
                .isInstanceOf(ConfigurationException.class)
                .hasMessageContaining("task file " + seedFile)
                .hasMessageContaining("ture");
        assertThatThrownBy(() -> loader.loadTaskDefinitions(tempDir, devConfig, pluginRegistry))
                .isInstanceOf(ConfigurationException.class)
                .hasMessageContaining("task db1/extra (no task file; defined by task.* keys)");
    }

    @Test
    void shouldCheckADisabledTaskBeforeLeavingItOut(@TempDir Path tempDir) throws IOException {
        Files.writeString(
                tempDir.resolve("migraphe.yaml"),
                """
                project:
                  name: test
                history:
                  target: db1
                """);
        Path targetsDir = tempDir.resolve("targets");
        Files.createDirectories(targetsDir);
        Files.writeString(targetsDir.resolve("db1.yaml"), "type: noop\n");
        Path tasksDir = tempDir.resolve("tasks/db1");
        Files.createDirectories(tasksDir);
        Files.writeString(
                tasksDir.resolve("seed.yaml"),
                """
                name: Seed
                target: db1
                up: SELECT 1;
                """);
        Path environmentsDir = tempDir.resolve("environments");
        Files.createDirectories(environmentsDir);
        Files.writeString(
                environmentsDir.resolve("prod.yaml"),
                """
                task:
                  db1/sed:
                    enabled: false
                """);
        PluginRegistry pluginRegistry = new PluginRegistry();
        pluginRegistry.loadFromClasspath();
        ConfigLoader loader = new ConfigLoader();
        SmallRyeConfig config = loader.loadConfig(tempDir, "prod");

        assertThatThrownBy(() -> loader.loadTaskDefinitions(tempDir, config, pluginRegistry))
                .isInstanceOf(ConfigurationException.class)
                .hasMessageContaining(
                        "task db1/sed (no task file; defined by task.* keys) has no target");
    }

    @Test
    void shouldKeepRawTaggedOverlayValueExactlyAsWritten(@TempDir Path tempDir) throws IOException {
        Files.writeString(
                tempDir.resolve("migraphe.yaml"),
                """
                project:
                  name: test
                history:
                  target: db1
                x: expanded
                """);
        Path environmentsDir = tempDir.resolve("environments");
        Files.createDirectories(environmentsDir);
        Files.writeString(environmentsDir.resolve("dev.yaml"), "secret: !raw \"pa$$ ${x}\"\n");

        ConfigLoader loader = new ConfigLoader();
        SmallRyeConfig config = loader.loadConfig(tempDir, "dev");

        assertThat(config.getValue("secret", String.class)).isEqualTo("pa$$ ${x}");
    }

    @Test
    void shouldKeepRawTaggedProjectValueExactlyAsWritten(@TempDir Path tempDir) throws IOException {
        Files.writeString(
                tempDir.resolve("migraphe.yaml"),
                """
                project:
                  name: test
                history:
                  target: db1
                x: expanded
                banner: !raw "pa$$ ${x}"
                """);

        ConfigLoader loader = new ConfigLoader();
        SmallRyeConfig config = loader.loadConfig(tempDir, null);

        assertThat(config.getValue("banner", String.class)).isEqualTo("pa$$ ${x}");
    }

    @Test
    void shouldKeepRawTaggedListElementExactlyAsWritten(@TempDir Path tempDir) throws IOException {
        Files.writeString(
                tempDir.resolve("migraphe.yaml"),
                """
                project:
                  name: test
                history:
                  target: db1
                """);
        Path targetsDir = tempDir.resolve("targets");
        Files.createDirectories(targetsDir);
        Files.writeString(
                targetsDir.resolve("db1.yaml"),
                """
                type: noop
                hosts: [ !raw "a$$b", plain ]
                """);

        ConfigLoader loader = new ConfigLoader();
        SmallRyeConfig config = loader.loadConfig(tempDir, null);

        assertThat(config.getValue("target.db1.hosts[0]", String.class)).isEqualTo("a$$b");
        assertThat(config.getValue("target.db1.hosts[1]", String.class)).isEqualTo("plain");
        assertThat(config.getValue("target.db1.hosts", String[].class))
                .containsExactly("a$$b", "plain");
    }

    @Test
    void shouldLoadTaskWhoseOptionalFieldsAreWrittenEmpty(@TempDir Path tempDir)
            throws IOException {
        Files.writeString(
                tempDir.resolve("migraphe.yaml"),
                """
                project:
                  name: test
                history:
                  target: db1
                """);
        Path targetsDir = tempDir.resolve("targets");
        Files.createDirectories(targetsDir);
        Files.writeString(targetsDir.resolve("db1.yaml"), "type: noop\n");
        Path tasksDir = tempDir.resolve("tasks/db1");
        Files.createDirectories(tasksDir);
        Files.writeString(
                tasksDir.resolve("first.yaml"),
                """
                name: first
                description: ""
                target: db1
                dependencies: []
                up: SELECT 1
                down: ~
                """);
        PluginRegistry pluginRegistry = new PluginRegistry();
        pluginRegistry.loadFromClasspath();
        ConfigLoader loader = new ConfigLoader();

        TaskDefinition<?> first =
                loader.loadTaskDefinitions(
                                tempDir, loader.loadConfig(tempDir, null), pluginRegistry)
                        .get(NodeId.of("db1/first"));

        assertThat(first.name()).isEqualTo("first");
        assertThat(first.description().orElse("")).isEmpty();
        assertThat(first.dependencies().orElse(List.of())).isEmpty();
        assertThat(first.down()).isEmpty();
    }

    @Test
    void shouldNameTheTaskFileWhenAValueCannotBeExpanded(@TempDir Path tempDir) throws IOException {
        Files.writeString(
                tempDir.resolve("migraphe.yaml"),
                """
                project:
                  name: test
                history:
                  target: db1
                """);
        Path targetsDir = tempDir.resolve("targets");
        Files.createDirectories(targetsDir);
        Files.writeString(targetsDir.resolve("db1.yaml"), "type: noop\n");
        Path tasksDir = tempDir.resolve("tasks/db1");
        Files.createDirectories(tasksDir);
        Path taskFile = tasksDir.resolve("first.yaml");
        Files.writeString(
                taskFile,
                """
                name: first
                target: db1
                up: SELECT 1
                down: "DELETE FROM t WHERE v = '${placeholder}'"
                """);
        PluginRegistry pluginRegistry = new PluginRegistry();
        pluginRegistry.loadFromClasspath();
        ConfigLoader loader = new ConfigLoader();
        SmallRyeConfig config = loader.loadConfig(tempDir, null);

        assertThatThrownBy(() -> loader.loadTaskDefinitions(tempDir, config, pluginRegistry))
                .isInstanceOf(ConfigurationException.class)
                .hasMessageContaining(taskFile.toString())
                .hasMessageContaining("placeholder");
    }

    @Test
    void shouldNameTheTaskFileWhenItsTargetIsNotDefined(@TempDir Path tempDir) throws IOException {
        Files.writeString(
                tempDir.resolve("migraphe.yaml"),
                """
                project:
                  name: test
                history:
                  target: db1
                """);
        Path targetsDir = tempDir.resolve("targets");
        Files.createDirectories(targetsDir);
        Files.writeString(targetsDir.resolve("db1.yaml"), "type: noop\n");
        Path tasksDir = tempDir.resolve("tasks/db1");
        Files.createDirectories(tasksDir);
        Path taskFile = tasksDir.resolve("first.yaml");
        Files.writeString(
                taskFile,
                """
                name: first
                target: db2
                up: SELECT 1
                """);
        PluginRegistry pluginRegistry = new PluginRegistry();
        pluginRegistry.loadFromClasspath();
        ConfigLoader loader = new ConfigLoader();
        SmallRyeConfig config = loader.loadConfig(tempDir, null);

        assertThatThrownBy(() -> loader.loadTaskDefinitions(tempDir, config, pluginRegistry))
                .isInstanceOf(ConfigurationException.class)
                .hasMessageContaining(taskFile.toString())
                .hasMessageContaining("db2");
    }

    @Test
    void shouldNameTheTaskFileWhenItHasNoTarget(@TempDir Path tempDir) throws IOException {
        Files.writeString(
                tempDir.resolve("migraphe.yaml"),
                """
                project:
                  name: test
                history:
                  target: db1
                """);
        Path targetsDir = tempDir.resolve("targets");
        Files.createDirectories(targetsDir);
        Files.writeString(targetsDir.resolve("db1.yaml"), "type: noop\n");
        Path tasksDir = tempDir.resolve("tasks/db1");
        Files.createDirectories(tasksDir);
        Path taskFile = tasksDir.resolve("first.yaml");
        Files.writeString(
                taskFile,
                """
                name: first
                up: SELECT 1
                """);
        PluginRegistry pluginRegistry = new PluginRegistry();
        pluginRegistry.loadFromClasspath();
        ConfigLoader loader = new ConfigLoader();
        SmallRyeConfig config = loader.loadConfig(tempDir, null);

        assertThatThrownBy(() -> loader.loadTaskDefinitions(tempDir, config, pluginRegistry))
                .isInstanceOf(ConfigurationException.class)
                .hasMessageContaining(taskFile.toString())
                .hasMessageContaining("has no target");
    }

    @Test
    void shouldNameTheTaskFileWhenAValueRefersToItself(@TempDir Path tempDir) throws IOException {
        Files.writeString(
                tempDir.resolve("migraphe.yaml"),
                """
                project:
                  name: test
                history:
                  target: db1
                """);
        Path targetsDir = tempDir.resolve("targets");
        Files.createDirectories(targetsDir);
        Files.writeString(targetsDir.resolve("db1.yaml"), "type: noop\n");
        Path tasksDir = tempDir.resolve("tasks/db1");
        Files.createDirectories(tasksDir);
        Path taskFile = tasksDir.resolve("first.yaml");
        Files.writeString(
                taskFile,
                """
                name: first
                target: db1
                up: "SELECT ${task.db1/first.up}"
                """);
        PluginRegistry pluginRegistry = new PluginRegistry();
        pluginRegistry.loadFromClasspath();
        ConfigLoader loader = new ConfigLoader();
        SmallRyeConfig config = loader.loadConfig(tempDir, null);

        assertThatThrownBy(() -> loader.loadTaskDefinitions(tempDir, config, pluginRegistry))
                .isInstanceOf(ConfigurationException.class)
                .hasMessageContaining(taskFile.toString());
    }

    @Test
    void shouldNameTheTaskFileWhenARequiredFieldIsMissing(@TempDir Path tempDir)
            throws IOException {
        Files.writeString(
                tempDir.resolve("migraphe.yaml"),
                """
                project:
                  name: test
                history:
                  target: db1
                """);
        Path targetsDir = tempDir.resolve("targets");
        Files.createDirectories(targetsDir);
        Files.writeString(targetsDir.resolve("db1.yaml"), "type: noop\n");
        Path tasksDir = tempDir.resolve("tasks/db1");
        Files.createDirectories(tasksDir);
        Path taskFile = tasksDir.resolve("first.yaml");
        Files.writeString(
                taskFile,
                """
                name: first
                target: db1
                """);
        PluginRegistry pluginRegistry = new PluginRegistry();
        pluginRegistry.loadFromClasspath();
        ConfigLoader loader = new ConfigLoader();
        SmallRyeConfig config = loader.loadConfig(tempDir, null);

        assertThatThrownBy(() -> loader.loadTaskDefinitions(tempDir, config, pluginRegistry))
                .isInstanceOf(ConfigurationException.class)
                .hasMessageContaining(taskFile.toString())
                .hasMessageContaining("up");
    }

    @Test
    void shouldNameTheTaskFileWhenItsTargetTypeCannotBeExpanded(@TempDir Path tempDir)
            throws IOException {
        Files.writeString(
                tempDir.resolve("migraphe.yaml"),
                """
                project:
                  name: test
                history:
                  target: db1
                """);
        Path targetsDir = tempDir.resolve("targets");
        Files.createDirectories(targetsDir);
        Files.writeString(targetsDir.resolve("db1.yaml"), "type: ${db.kind}\n");
        Path tasksDir = tempDir.resolve("tasks/db1");
        Files.createDirectories(tasksDir);
        Path taskFile = tasksDir.resolve("first.yaml");
        Files.writeString(
                taskFile,
                """
                name: first
                target: db1
                up: SELECT 1
                """);
        PluginRegistry pluginRegistry = new PluginRegistry();
        pluginRegistry.loadFromClasspath();
        ConfigLoader loader = new ConfigLoader();
        SmallRyeConfig config = loader.loadConfig(tempDir, null);

        assertThatThrownBy(() -> loader.loadTaskDefinitions(tempDir, config, pluginRegistry))
                .isInstanceOf(ConfigurationException.class)
                .hasMessageContaining(taskFile.toString())
                .hasMessageContaining("db.kind");
    }

    @Test
    void shouldNameTheTaskFileWhenItsYamlIsMalformed(@TempDir Path tempDir) throws IOException {
        createProjectStructure(tempDir);
        Path taskFile = tempDir.resolve("tasks/db1/create_users.yaml");
        Files.writeString(taskFile, "name: [unclosed\n");
        ConfigLoader loader = new ConfigLoader();

        assertThatThrownBy(() -> loader.loadConfig(tempDir, null))
                .isInstanceOf(ConfigurationException.class)
                .hasMessageContaining(taskFile.toString());
    }

    @Test
    void shouldNameTheTargetSourceWhenItCannotBeLoaded(@TempDir Path tempDir) throws IOException {
        Files.writeString(
                tempDir.resolve("migraphe.yaml"),
                """
                project:
                  name: test
                history:
                  target: db1
                """);
        Path targetsDir = tempDir.resolve("targets");
        Files.createDirectories(targetsDir);
        Path db1File = targetsDir.resolve("db1.yaml");
        Files.writeString(db1File, "type: no-such-plugin\n");
        Path environmentsDir = tempDir.resolve("environments");
        Files.createDirectories(environmentsDir);
        Files.writeString(
                environmentsDir.resolve("dev.yaml"),
                """
                target:
                  db1:
                    type: noop
                  db2:
                    type: no-such-plugin
                """);
        PluginRegistry pluginRegistry = new PluginRegistry();
        pluginRegistry.loadFromClasspath();
        ConfigLoader loader = new ConfigLoader();
        SmallRyeConfig baseConfig = loader.loadConfig(tempDir, null);
        SmallRyeConfig devConfig = loader.loadConfig(tempDir, "dev");

        assertThatThrownBy(() -> loader.loadTargetDefinitions(tempDir, baseConfig, pluginRegistry))
                .isInstanceOf(ConfigurationException.class)
                .hasMessageContaining("target file " + db1File)
                .hasMessageContaining("no-such-plugin");
        assertThatThrownBy(() -> loader.loadTargetDefinitions(tempDir, devConfig, pluginRegistry))
                .isInstanceOf(ConfigurationException.class)
                .hasMessageContaining("target db2 (no target file; defined by target.* keys)");
    }

    @Test
    void shouldNameTheTargetFileWhenItsYamlIsMalformed(@TempDir Path tempDir) throws IOException {
        createProjectStructure(tempDir);
        Path targetFile = tempDir.resolve("targets/db1.yaml");
        Files.writeString(targetFile, "type: [unclosed\n");
        ConfigLoader loader = new ConfigLoader();

        assertThatThrownBy(() -> loader.loadConfig(tempDir, null))
                .isInstanceOf(ConfigurationException.class)
                .hasMessageContaining(targetFile.toString());
    }

    @Test
    void shouldNameTheProjectFileWhenItsYamlIsMalformed(@TempDir Path tempDir) throws IOException {
        createProjectStructure(tempDir);
        Path projectFile = tempDir.resolve("migraphe.yaml");
        Files.writeString(projectFile, "project: [unclosed\n");
        ConfigLoader loader = new ConfigLoader();

        assertThatThrownBy(() -> loader.loadConfig(tempDir, null))
                .isInstanceOf(ConfigurationException.class)
                .hasMessageContaining(projectFile.toString());
    }

    @Test
    void shouldNameTheEnvironmentFileWhenItsYamlIsMalformed(@TempDir Path tempDir)
            throws IOException {
        createProjectStructure(tempDir);
        Path environmentFile = tempDir.resolve("environments/dev.yaml");
        Files.createDirectories(environmentFile.getParent());
        Files.writeString(environmentFile, "greeting: [unclosed\n");
        ConfigLoader loader = new ConfigLoader();

        assertThatThrownBy(() -> loader.loadConfig(tempDir, "dev"))
                .isInstanceOf(ConfigurationException.class)
                .hasMessageContaining(environmentFile.toString());
    }

    @Test
    void shouldOverrideTaskValuesFromAnEnvironmentOverlay(@TempDir Path tempDir)
            throws IOException {
        Files.writeString(
                tempDir.resolve("migraphe.yaml"),
                """
                project:
                  name: test
                history:
                  target: db1
                """);
        Path targetsDir = tempDir.resolve("targets");
        Files.createDirectories(targetsDir);
        Files.writeString(targetsDir.resolve("db1.yaml"), "type: noop\n");
        Path tasksDir = tempDir.resolve("tasks/db1");
        Files.createDirectories(tasksDir);
        Files.writeString(
                tasksDir.resolve("greet.yaml"),
                """
                name: base
                target: db1
                up: SELECT 1
                """);
        Files.writeString(
                tasksDir.resolve("v1.0_seed.yaml"),
                """
                name: base
                target: db1
                up: SELECT 2
                """);
        Path environmentsDir = tempDir.resolve("environments");
        Files.createDirectories(environmentsDir);
        Files.writeString(
                environmentsDir.resolve("dev.yaml"),
                """
                task:
                  db1/greet:
                    name: overridden
                  db1/v1.0_seed:
                    name: overridden too
                """);
        PluginRegistry pluginRegistry = new PluginRegistry();
        pluginRegistry.loadFromClasspath();
        ConfigLoader loader = new ConfigLoader();

        Map<NodeId, TaskDefinition<?>> tasks =
                loader.loadTaskDefinitions(
                        tempDir, loader.loadConfig(tempDir, "dev"), pluginRegistry);

        assertThat(tasks.get(NodeId.of("db1/greet")).name()).isEqualTo("overridden");
        assertThat(tasks.get(NodeId.of("db1/greet")).up()).isEqualTo("SELECT 1");
        assertThat(tasks.get(NodeId.of("db1/v1.0_seed")).name()).isEqualTo("overridden too");
    }

    /** テスト用のプロジェクト構造を作成する。 */
    private void createProjectStructure(Path baseDir) throws IOException {
        // migraphe.yaml
        Path projectConfig = baseDir.resolve("migraphe.yaml");
        Files.writeString(
                projectConfig,
                """
                project:
                  name: my-migrations

                history:
                  target: history
                """);

        // targets/db1.yaml
        Path targetsDir = baseDir.resolve("targets");
        Files.createDirectories(targetsDir);

        Path db1Config = targetsDir.resolve("db1.yaml");
        Files.writeString(
                db1Config,
                """
                type: postgresql
                jdbc_url: jdbc:postgresql://localhost:5432/mydb
                username: dbuser
                password: secret
                """);

        // tasks/db1/create_users.yaml
        Path tasksDir = baseDir.resolve("tasks/db1");
        Files.createDirectories(tasksDir);

        Path createUsersTask = tasksDir.resolve("create_users.yaml");
        Files.writeString(
                createUsersTask,
                """
                name: Create users table
                target: db1
                up:
                  sql: CREATE TABLE users (id SERIAL PRIMARY KEY);
                """);
    }
}
