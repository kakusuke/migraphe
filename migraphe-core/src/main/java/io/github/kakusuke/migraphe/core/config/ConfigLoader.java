package io.github.kakusuke.migraphe.core.config;

import io.github.kakusuke.migraphe.api.graph.NodeId;
import io.github.kakusuke.migraphe.api.spi.MigraphePlugin;
import io.github.kakusuke.migraphe.api.spi.TargetDefinition;
import io.github.kakusuke.migraphe.api.spi.TaskDefinition;
import io.github.kakusuke.migraphe.core.plugin.PluginRegistry;
import io.smallrye.config.SmallRyeConfig;
import io.smallrye.config.SmallRyeConfigBuilder;
import java.io.IOException;
import java.nio.file.Path;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import java.util.stream.StreamSupport;
import org.eclipse.microprofile.config.spi.ConfigSource;
import org.jspecify.annotations.Nullable;
import org.yaml.snakeyaml.error.YAMLException;

/**
 * Loads Migraphe's multi-file YAML configuration into a {@link SmallRyeConfig}.
 *
 * <p>This is the central entry point of the {@code config} package. It discovers the configuration
 * files via {@link YamlFileScanner}, merges them through {@link MultiFileYamlConfigSource}, and
 * stacks the additional config sources that drive {@code ${...}} expansion. The precedence (by
 * ordinal, highest wins) is:
 *
 * <ol>
 *   <li>explicit {@code variables} (ordinal 600)
 *   <li>environment-override file {@code environments/<envName>.yaml} (ordinal 500)
 *   <li>system properties, referenced as {@code ${name}} (ordinal 400)
 *   <li>OS environment, namespaced under {@code env.} and referenced as {@code ${env.NAME}}
 *       (ordinal 300)
 *   <li>the merged YAML files (ordinal 100)
 * </ol>
 *
 * <p>Only {@link ProjectConfig} is bound via {@code withMapping}; the dynamically-keyed {@code
 * target.*} and {@code task.*} entries are read programmatically through {@link
 * #loadTargetDefinitions} and {@link #loadTaskDefinitions}, which map each entry onto the relevant
 * plugin's definition type via {@link PrefixedConfigSource}.
 */
public class ConfigLoader {

    /** Creates a new {@code ConfigLoader}. */
    public ConfigLoader() {}

    /**
     * Loads the configuration with no environment file and no extra variables.
     *
     * @param baseDir the project root directory
     * @return the built config
     * @throws ConfigurationException if the configuration cannot be loaded
     */
    public SmallRyeConfig load(Path baseDir) {
        return loadConfig(baseDir, null, Collections.emptyMap());
    }

    /**
     * Loads the configuration with extra variables but no environment file.
     *
     * @param baseDir the project root directory
     * @param variables externally-supplied variables, injected at the highest precedence (ordinal
     *     600)
     * @return the built config
     * @throws ConfigurationException if the configuration cannot be loaded
     */
    public SmallRyeConfig load(Path baseDir, Map<String, String> variables) {
        return loadConfig(baseDir, null, variables);
    }

    /**
     * Loads the configuration, optionally applying a deployment-environment override file.
     *
     * @param baseDir the project root directory
     * @param envName the environment name; when {@code null} no {@code environments/*.yaml} file is
     *     loaded
     * @return the built config
     * @throws ConfigurationException if the configuration cannot be loaded
     */
    public SmallRyeConfig loadConfig(Path baseDir, @Nullable String envName) {
        return loadConfig(baseDir, envName, Collections.emptyMap());
    }

    /**
     * Loads the configuration, optionally applying an environment file and extra variables.
     *
     * <p>Discovers {@code migraphe.yaml}, resolves the scan root, scans targets and tasks, merges
     * them, and registers the environment file, system properties, OS environment and explicit
     * variables as additional sources (see the class documentation for the precedence). {@link
     * ProjectConfig} is bound as a mapping with unknown-property validation disabled.
     *
     * @param baseDir the project root directory
     * @param envName the environment name; when {@code null} no {@code environments/*.yaml} file is
     *     loaded
     * @param variables externally-supplied variables, injected at the highest precedence (ordinal
     *     600); ignored when empty
     * @return the built config
     * @throws ConfigurationException if {@code migraphe.yaml} is missing or an environment file
     *     cannot be read
     */
    public SmallRyeConfig loadConfig(
            Path baseDir, @Nullable String envName, Map<String, String> variables) {
        YamlFileScanner scanner = new YamlFileScanner();

        // 1. Discover the project config file (migraphe.yaml).
        Path projectConfigFile = scanner.findProjectConfig(baseDir);
        if (projectConfigFile == null) {
            throw new ConfigurationException(
                    "Project config file not found: " + baseDir.resolve("migraphe.yaml"));
        }

        // 2. Resolve the scan root and scan the target files (targets/*.yaml).
        Path scanRoot = resolveScanRoot(baseDir, projectConfigFile);
        List<Path> targetFiles = scanner.scanTargetFiles(scanRoot);

        // 3. Scan the task files (tasks/**/*.yaml) and generate their task ids.
        Map<NodeId, Path> taskFiles = scanTaskFiles(scanner, scanRoot);

        // 4. Build the merged MultiFileYamlConfigSource.
        MultiFileYamlConfigSource multiFileSource =
                new MultiFileYamlConfigSource(projectConfigFile, targetFiles, taskFiles);

        // 5. Load the environment override file if present (ordinal 500).
        Path envFile = envName != null ? scanner.findEnvironmentFile(scanRoot, envName) : null;

        if (envName != null && envFile == null) {
            throw new ConfigurationException(
                    environmentNotFoundMessage(scanner, scanRoot, envName));
        }

        ConfigSource envSource = null;
        if (envFile != null) {
            try {
                envSource = MultiFileYamlConfigSource.rawAwareYamlSource(envFile, 500);
            } catch (IOException | YAMLException e) {
                throw new ConfigurationException("Failed to load environment file: " + envFile, e);
            }
        }

        return buildConfig(multiFileSource, envSource, variables);
    }

    /**
     * Stacks the merged YAML files, the environment overlay, the OS environment, system properties
     * and explicit variables into one config (see the class documentation for the precedence).
     *
     * @param multiFileSource the merged YAML files
     * @param envSource the environment overlay at ordinal 500, or {@code null} for none
     * @param variables externally-supplied variables (ordinal 600); ignored when empty
     * @return the built config
     */
    static SmallRyeConfig buildConfig(
            MultiFileYamlConfigSource multiFileSource,
            @Nullable ConfigSource envSource,
            Map<String, String> variables) {
        // Note: only ProjectConfig is bound via withMapping. TargetConfig and TaskConfig live under
        // dynamic prefixes and must be retrieved programmatically.
        SmallRyeConfigBuilder builder = new SmallRyeConfigBuilder().addDefaultInterceptors();

        if (envSource != null) {
            builder.withSources(envSource, multiFileSource);
        } else {
            builder.withSources(multiFileSource);
        }

        // Register System.getenv() under env.<NAME> keys (ordinal 300): referenced as ${env.VAR}.
        Map<String, String> envVars = new HashMap<>();
        for (Map.Entry<String, String> entry : System.getenv().entrySet()) {
            envVars.put("env." + entry.getKey(), entry.getValue());
        }
        builder.withSources(new MapConfigSource(envVars, 300));

        // Register system properties under their raw keys (ordinal 400): referenced as ${name}.
        Map<String, String> sysProps = new HashMap<>();
        for (Map.Entry<Object, Object> entry : System.getProperties().entrySet()) {
            if (entry.getKey() instanceof String k && entry.getValue() instanceof String v) {
                sysProps.put(k, v);
            }
        }
        builder.withSources(new MapConfigSource(sysProps, 400));

        // Register explicit variables, if any, at the highest precedence (ordinal 600).
        if (!variables.isEmpty()) {
            builder.withSources(new MapConfigSource(variables));
        }

        builder.withMapping(ProjectConfig.class).withValidateUnknown(false); // allow unmapped keys

        return builder.build();
    }

    /**
     * Builds the error message reported when {@code --env} names an overlay that does not exist.
     *
     * <p>The message states the exact path that was searched and lists the overlay names that are
     * available, so a typo such as {@code --env prodction} is immediately actionable.
     *
     * @param scanner the scanner used to list the available overlays
     * @param scanRoot the scan-root directory (the one containing {@code environments/})
     * @param envName the requested environment name
     * @return the formatted error message
     */
    private String environmentNotFoundMessage(
            YamlFileScanner scanner, Path scanRoot, String envName) {
        Path expected = scanRoot.resolve("environments").resolve(envName + ".yaml");
        List<String> available = scanner.listEnvironmentNames(scanRoot);
        String availableText = available.isEmpty() ? "(none)" : String.join(", ", available);
        return "Environment overlay not found for --env "
                + envName
                + ": "
                + expected
                + " (available: "
                + availableText
                + ")";
    }

    /**
     * Loads a {@link TaskDefinition} for every task.
     *
     * <p>Task ids are discovered from the {@code task.*} keys of the merged config, as target ids
     * are from {@code target.*}: a task file contributes its keys under the id its path gives, and
     * a key whose id has no file defines a task of that id. Each task's {@code target} field
     * selects a target whose {@code type} identifies the plugin; the task's keys are then mapped
     * onto that plugin's task-definition type.
     *
     * <p>The task files are scanned only to name them when a task fails to load: a task's values
     * come from {@code mainConfig}, so they are expanded and can be overridden.
     *
     * @param baseDir the project base directory (the scan root is resolved internally from {@code
     *     project.scan-root})
     * @param mainConfig the merged main config holding the {@code task.*} and {@code target.*} keys
     * @param pluginRegistry the registry used to resolve plugins by type
     * @return a map from task {@link NodeId} to its loaded {@link TaskDefinition}, in id order
     * @throws ConfigurationException if a task fails to load, naming its task file or, for a task
     *     no file declares, its id
     */
    public Map<NodeId, TaskDefinition<?>> loadTaskDefinitions(
            Path baseDir, SmallRyeConfig mainConfig, PluginRegistry pluginRegistry) {

        YamlFileScanner scanner = new YamlFileScanner();
        Path projectConfigFile = scanner.findProjectConfig(baseDir);
        Path scanRoot =
                projectConfigFile != null ? resolveScanRoot(baseDir, projectConfigFile) : baseDir;
        Map<NodeId, Path> taskFiles = scanTaskFiles(scanner, scanRoot);

        Map<NodeId, TaskDefinition<?>> taskDefinitions = new LinkedHashMap<>();

        for (NodeId nodeId : extractTaskIds(mainConfig)) {
            Boolean enabled;
            try {
                enabled = declaredEnabled(mainConfig, nodeId);
            } catch (RuntimeException e) {
                throw new ConfigurationException(
                        "Failed to load "
                                + describeTaskSource(nodeId, taskFiles.get(nodeId))
                                + ": "
                                + e.getMessage(),
                        e);
            }
            TaskDefinition<?> taskDef =
                    loadTaskDefinition(nodeId, taskFiles.get(nodeId), mainConfig, pluginRegistry);
            if (Boolean.FALSE.equals(enabled)) {
                continue;
            }
            taskDefinitions.put(nodeId, taskDef);
        }

        return taskDefinitions;
    }

    /**
     * Returns the tasks whose {@code enabled:} resolved to false — the tasks {@link
     * #loadTaskDefinitions} leaves out.
     *
     * @param mainConfig the merged main config containing the {@code task.*} entries
     * @return the disabled task ids
     * @throws ConfigurationException if an {@code enabled:} is neither {@code true} nor {@code
     *     false}
     */
    public Set<NodeId> loadDisabledTaskIds(SmallRyeConfig mainConfig) {
        return taskIdsWhoseEnabled(mainConfig, Boolean.FALSE::equals);
    }

    /**
     * Returns the tasks that declare {@code enabled:}, whatever it resolved to.
     *
     * @param mainConfig the merged main config containing the {@code task.*} entries
     * @return the conditional task ids
     * @throws ConfigurationException if an {@code enabled:} is neither {@code true} nor {@code
     *     false}
     */
    public Set<NodeId> loadConditionalTaskIds(SmallRyeConfig mainConfig) {
        return taskIdsWhoseEnabled(mainConfig, Objects::nonNull);
    }

    /** The task ids whose {@link #declaredEnabled} value {@code test} accepts. */
    private static Set<NodeId> taskIdsWhoseEnabled(
            SmallRyeConfig mainConfig, Predicate<@Nullable Boolean> test) {
        Set<NodeId> taskIds = new LinkedHashSet<>();
        for (NodeId nodeId : extractTaskIds(mainConfig)) {
            if (test.test(declaredEnabled(mainConfig, nodeId))) {
                taskIds.add(nodeId);
            }
        }
        return taskIds;
    }

    /**
     * Loads a {@link TargetDefinition} for every target.
     *
     * <p>Target ids are discovered from the {@code target.*} keys of the merged config; each
     * target's {@code type} identifies the plugin, and the target's properties are mapped onto that
     * plugin's target-definition type.
     *
     * @param baseDir the project base directory, whose target files name a target in an error
     * @param mainConfig the merged main config containing the {@code target.*} entries
     * @param pluginRegistry the registry used to resolve plugins by type
     * @return a map from target id to its loaded {@link TargetDefinition}
     * @throws ConfigurationException if a target's type is missing or unknown
     */
    public Map<String, TargetDefinition> loadTargetDefinitions(
            Path baseDir, SmallRyeConfig mainConfig, PluginRegistry pluginRegistry) {

        Map<String, Path> targetFiles = new HashMap<>();
        for (Path targetFile : new YamlFileScanner().scanTargetFiles(resolveScanRoot(baseDir))) {
            targetFiles.put(
                    targetFile.getFileName().toString().replaceAll("\\.yaml$", ""), targetFile);
        }

        Map<String, TargetDefinition> targetDefinitions = new LinkedHashMap<>();

        // 1. Extract target ids from the target.* prefixed properties.
        Set<String> targetIds = extractTargetIds(mainConfig);

        for (String targetId : targetIds) {
            TargetDefinition targetDef;
            try {
                targetDef = loadTargetDefinition(targetId, mainConfig, pluginRegistry);
            } catch (RuntimeException e) {
                throw new ConfigurationException(
                        "Failed to load "
                                + describeTargetSource(targetId, targetFiles.get(targetId))
                                + ": "
                                + e.getMessage(),
                        e);
            }
            targetDefinitions.put(targetId, targetDef);
        }

        return targetDefinitions;
    }

    /**
     * Loads the {@link TargetDefinition} for a single target.
     *
     * <p>Reads {@code target.<targetId>.type}, resolves the corresponding plugin, then maps the
     * target's properties (exposed prefix-stripped via {@link PrefixedConfigSource}) onto the
     * plugin's {@link MigraphePlugin#targetDefinitionClass()}.
     *
     * @param targetId the target id
     * @param mainConfig the merged main config containing this target's properties
     * @param pluginRegistry the registry used to resolve the plugin by type
     * @return the loaded target definition
     * @throws ConfigurationException if the target's {@code type} is missing
     */
    public TargetDefinition loadTargetDefinition(
            String targetId, SmallRyeConfig mainConfig, PluginRegistry pluginRegistry) {

        String prefix = "target." + targetId + ".";

        // 1. Read the type.
        String type = mainConfig.getValue(prefix + "type", String.class);
        if (type == null) {
            throw new ConfigurationException("Target type not found for target: " + targetId);
        }

        // 2. Resolve the plugin.
        MigraphePlugin<?> plugin = pluginRegistry.getRequiredPlugin(type);

        // 3. Map onto the plugin's TargetDefinition class.
        // Build it from a prefix-stripped view of this target's properties.
        SmallRyeConfig envConfig =
                new SmallRyeConfigBuilder()
                        .withSources(new PrefixedConfigSource(mainConfig, prefix))
                        .withMapping(plugin.targetDefinitionClass())
                        .withValidateUnknown(false)
                        .build();

        return envConfig.getConfigMapping(plugin.targetDefinitionClass());
    }

    /**
     * Resolves the configuration scan root from {@code project.scan-root} in {@code migraphe.yaml}.
     *
     * <p>If {@code scan-root} is set, the result is that path resolved against {@code baseDir};
     * otherwise {@code baseDir} itself is returned. If {@code migraphe.yaml} is absent, {@code
     * baseDir} is returned unchanged.
     *
     * @param baseDir the project root directory
     * @return the resolved scan-root path
     */
    public Path resolveScanRoot(Path baseDir) {
        YamlFileScanner scanner = new YamlFileScanner();
        Path projectConfigFile = scanner.findProjectConfig(baseDir);
        if (projectConfigFile == null) {
            return baseDir;
        }
        return resolveScanRoot(baseDir, projectConfigFile);
    }

    /**
     * Resolves the scan root from a known {@code migraphe.yaml} path.
     *
     * <p>Loads only the project section, then resolves {@code project.scan-root} against {@code
     * baseDir}, falling back to {@code baseDir} when unspecified.
     *
     * @param baseDir the project root directory
     * @param projectConfigFile the path to {@code migraphe.yaml}
     * @return the resolved scan-root path
     */
    private Path resolveScanRoot(Path baseDir, Path projectConfigFile) {
        SmallRyeConfig projectOnlyConfig =
                new SmallRyeConfigBuilder()
                        .addDefaultInterceptors()
                        .withSources(
                                new MultiFileYamlConfigSource(
                                        projectConfigFile, List.of(), Map.of()))
                        .withMapping(ProjectConfig.class)
                        .withValidateUnknown(false)
                        .build();
        return projectOnlyConfig
                .getConfigMapping(ProjectConfig.class)
                .project()
                .scanRoot()
                .map(baseDir::resolve)
                .orElse(baseDir);
    }

    /**
     * Extracts the set of target ids from the {@code target.*} property names of the config.
     *
     * @param config the merged config to inspect
     * @return the distinct target ids found
     */
    static Set<String> extractTargetIds(SmallRyeConfig config) {
        Set<String> targetIds = new HashSet<>();

        StreamSupport.stream(config.getPropertyNames().spliterator(), false)
                .filter(name -> name.startsWith("target."))
                .map(name -> name.substring("target.".length()))
                .map(
                        name -> {
                            int dotIndex = name.indexOf('.');
                            return dotIndex >= 0 ? name.substring(0, dotIndex) : name;
                        })
                .forEach(targetIds::add);

        return targetIds;
    }

    /**
     * Reads what a task's {@code enabled:} resolved to.
     *
     * @param config the merged config
     * @param taskId the task
     * @return the resolved value, or {@code null} when the task does not declare {@code enabled:}
     * @throws ConfigurationException if the value is neither {@code true} nor {@code false}
     */
    static @Nullable Boolean declaredEnabled(SmallRyeConfig config, NodeId taskId) {
        String enabled =
                config.getConfigValue(MultiFileYamlConfigSource.taskKeyPrefix(taskId) + "enabled")
                        .getValue();
        if (enabled == null) {
            return null;
        }
        if (enabled.equalsIgnoreCase("true")) {
            return true;
        }
        if (enabled.equalsIgnoreCase("false")) {
            return false;
        }
        throw new ConfigurationException(
                "enabled: of task "
                        + taskId.value()
                        + " must be true or false, but is: "
                        + enabled);
    }

    /**
     * Extracts the set of task ids from the {@code task.*} property names of the config. An id
     * holding a dot is quoted in its keys (see {@link MultiFileYamlConfigSource#taskKeyPrefix}).
     *
     * @param config the merged config to inspect
     * @return the distinct task ids found, in id order so that independent tasks keep one order
     */
    static Set<NodeId> extractTaskIds(SmallRyeConfig config) {
        return extractTaskIds(
                config,
                message -> {
                    throw new ConfigurationException(message);
                });
    }

    /**
     * Extracts the task ids as {@link #extractTaskIds(SmallRyeConfig)} does, handing the message
     * for each key that names no field to {@code onMalformedKey} and skipping that key.
     *
     * @param config the merged config to inspect
     * @param onMalformedKey receives the message for each key that names no field
     * @return the distinct task ids found among the well-formed keys, in id order
     */
    static Set<NodeId> extractTaskIds(SmallRyeConfig config, Consumer<String> onMalformedKey) {
        Set<NodeId> taskIds = new LinkedHashSet<>();
        for (String name : config.getPropertyNames()) {
            if (!name.startsWith("task.")) {
                continue;
            }
            String rest = name.substring("task.".length());
            boolean quoted = rest.startsWith("\"");
            int end = quoted ? rest.indexOf('"', 1) : rest.indexOf('.');
            if (end < 0 || (quoted && !rest.startsWith(".", end + 1))) {
                onMalformedKey.accept(
                        "A task key must name a field of the task, such as "
                                + name
                                + ".name: "
                                + name);
                continue;
            }
            String id = quoted ? rest.substring(1, end) : rest.substring(0, end);
            taskIds.add(NodeId.of(id));
        }
        return taskIds.stream()
                .sorted(Comparator.comparing(NodeId::value))
                .collect(Collectors.toCollection(LinkedHashSet::new));
    }

    /**
     * Lists the task files under {@code scanRoot}, keyed by the task id each one's path gives.
     *
     * @param scanner the scanner that finds the files
     * @param scanRoot the scan root holding {@code tasks/}
     * @return the task files by id
     */
    private static Map<NodeId, Path> scanTaskFiles(YamlFileScanner scanner, Path scanRoot) {
        TaskIdGenerator idGenerator = new TaskIdGenerator();
        Map<NodeId, Path> taskFiles = new HashMap<>();
        for (Path taskFile : scanner.scanTaskFiles(scanRoot)) {
            taskFiles.put(idGenerator.generateTaskId(scanRoot, taskFile), taskFile);
        }
        return taskFiles;
    }

    /**
     * Loads a single {@link TaskDefinition} from the task's task keys ({@link
     * MultiFileYamlConfigSource#taskKeyPrefix}) in {@code mainConfig}.
     *
     * <p>First reads just the {@code target} field, looks up that target's {@code type} in {@code
     * mainConfig}, resolves the plugin, then maps the task's keys onto the plugin's task-definition
     * type. Reading them from {@code mainConfig} rather than from the file is what lets a task's
     * values be expanded and overridden the way a target's are.
     *
     * @param nodeId the task's id, which names its task keys ({@link
     *     MultiFileYamlConfigSource#taskKeyPrefix}) in {@code mainConfig}
     * @param taskFile the task file, named in error messages; {@code null} for a task only {@code
     *     task.*} keys define
     * @param mainConfig the merged main config, used to look up the target's type
     * @param pluginRegistry the registry used to resolve the plugin by type
     * @return the loaded task definition
     * @throws ConfigurationException naming {@code taskFile} (or, without one, the task's id),
     *     whatever stopped the load: a value that cannot be resolved, no target, a target with no
     *     usable type or no plugin, or a field the plugin's mapping rejects
     */
    public TaskDefinition<?> loadTaskDefinition(
            NodeId nodeId,
            @Nullable Path taskFile,
            SmallRyeConfig mainConfig,
            PluginRegistry pluginRegistry) {
        String source = describeTaskSource(nodeId, taskFile);
        try {
            return mapTaskDefinition(nodeId, source, mainConfig, pluginRegistry);
        } catch (ConfigurationException e) {
            throw e;
        } catch (RuntimeException e) {
            throw new ConfigurationException("Failed to load " + source + ": " + e.getMessage(), e);
        }
    }

    /**
     * Where a target comes from, as an error message names it: its file, or — for a target only
     * {@code target.*} keys define, such as one an environment overlay adds — its id.
     */
    private static String describeTargetSource(String targetId, @Nullable Path targetFile) {
        return targetFile != null
                ? "target file " + targetFile
                : "target " + targetId + " (no target file; defined by target.* keys)";
    }

    /**
     * Where a task comes from, as an error message names it: its file, or — for a task only {@code
     * task.*} keys define, such as one an environment overlay adds — its id.
     */
    private static String describeTaskSource(NodeId nodeId, @Nullable Path taskFile) {
        return taskFile != null
                ? "task file " + taskFile
                : "task " + nodeId.value() + " (no task file; defined by task.* keys)";
    }

    /**
     * Does the work of {@link #loadTaskDefinition}, throwing whatever SmallRye or the registry
     * throws; the caller is what puts the task's source on it.
     */
    private TaskDefinition<?> mapTaskDefinition(
            NodeId nodeId,
            String source,
            SmallRyeConfig mainConfig,
            PluginRegistry pluginRegistry) {
        PrefixedConfigSource taskSource =
                new PrefixedConfigSource(
                        mainConfig, MultiFileYamlConfigSource.taskKeyPrefix(nodeId));

        // 1. Read only the target field first.
        String targetId = taskSource.getValue("target");
        if (targetId == null || targetId.isEmpty()) {
            throw new ConfigurationException("The " + source + " has no target");
        }

        // 2. Look up the target's type. A required read, so that a type that is missing or
        // cannot be resolved says which.
        String type = mainConfig.getValue("target." + targetId + ".type", String.class);

        // 3. Resolve the plugin.
        MigraphePlugin<?> plugin = pluginRegistry.getRequiredPlugin(type);

        // 4. Map onto the plugin's TaskDefinition class.
        SmallRyeConfig taskConfig =
                new SmallRyeConfigBuilder()
                        .withSources(taskSource)
                        .withMapping(plugin.taskDefinitionClass())
                        .withValidateUnknown(false)
                        .build();

        return taskConfig.getConfigMapping(plugin.taskDefinitionClass());
    }
}
