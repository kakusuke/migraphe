package io.github.kakusuke.migraphe.core.config;

import io.github.kakusuke.migraphe.api.graph.NodeId;
import io.github.kakusuke.migraphe.api.spi.TaskDefinition;
import io.github.kakusuke.migraphe.core.plugin.PluginRegistry;
import io.smallrye.config.ConfigValue;
import io.smallrye.config.SmallRyeConfig;
import io.smallrye.config.SmallRyeConfigBuilder;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.eclipse.microprofile.config.spi.ConfigSource;
import org.jspecify.annotations.Nullable;

/**
 * Validates a Migraphe configuration offline, without any database connection.
 *
 * <p>Backs the {@code migraphe validate} command. Rather than failing on the first problem, it
 * accumulates every detected error and returns them together so the user can fix them in one pass.
 * The checks cover: presence of {@code migraphe.yaml}; required and well-typed fields in each
 * {@code targets/*.yaml} and <code>tasks/&#42;&#42;/*.yaml</code> (including plugin-specific
 * mapping validation via {@link PluginRegistry}); resolvability of task {@code dependencies}; and
 * absence of circular dependencies.
 */
public class ConfigValidator {

    private final PluginRegistry pluginRegistry;

    /**
     * Creates a validator backed by the given plugin registry.
     *
     * @param pluginRegistry the registry used to resolve target types and plugin-specific task
     *     mappings
     */
    public ConfigValidator(PluginRegistry pluginRegistry) {
        this.pluginRegistry = pluginRegistry;
    }

    /**
     * The outcome of a validation run.
     *
     * @param errors each problem as shown ({@link Problem#display()}), empty when the configuration
     *     is valid
     * @param targetCount the number of target ids checked
     * @param taskCount the number of task ids checked
     * @param problems each error apart from the configurations it occurs under, in the order of
     *     {@code errors}
     */
    public record ValidationOutput(
            List<String> errors, int targetCount, int taskCount, List<Problem> problems) {
        /** Keeps copies of both lists that no caller can change, so they stay in step. */
        public ValidationOutput {
            errors = List.copyOf(errors);
            problems = List.copyOf(problems);
        }

        /**
         * Indicates whether validation passed.
         *
         * @return {@code true} if no errors were collected
         */
        public boolean isValid() {
            return errors.isEmpty();
        }
    }

    /**
     * One error, apart from the configurations it occurs under.
     *
     * @param kind what the error is about, so a reader can group errors without parsing the text
     * @param message the error, without any configuration prefix
     * @param configurations the configurations it occurs under ({@code base}, {@code env: dev}),
     *     empty when only one configuration was validated
     */
    public record Problem(Kind kind, String message, List<String> configurations) {
        /**
         * The error as shown: prefixed with the configurations it occurs under, when there are any.
         *
         * @return the error as a reader sees it
         */
        public String display() {
            return configurations.isEmpty()
                    ? message
                    : "[" + String.join(", ", configurations) + "] " + message;
        }
    }

    /** What a problem is about. */
    public enum Kind {
        /**
         * The project configuration: {@code migraphe.yaml} is missing, or a value does not bind.
         */
        PROJECT,
        /** An environment overlay is missing or cannot be read. */
        ENVIRONMENT,
        /** A target, from its file or from {@code target.*} keys. */
        TARGET,
        /** A task, from its file or from {@code task.*} keys, apart from its dependencies. */
        TASK,
        /** A task's dependency is missing, disabled, or conditional where the task is not. */
        DEPENDENCY,
        /** A dependency cycle. */
        CYCLE,
        /** Anything not tied to one target or task, such as a key that names no task field. */
        OTHER
    }

    /**
     * Validates the configuration rooted at the given directory, under the base configuration and
     * every overlay in {@code environments/} (see {@link #validate(Path, String)}).
     *
     * <p>Resolves the scan root from {@code project.scan-root}, then validates targets, tasks, task
     * dependencies and dependency cycles, accumulating all problems. If {@code migraphe.yaml} is
     * missing, that single error is returned immediately since no further check is meaningful.
     *
     * @param baseDir the project base directory
     * @return the accumulated validation result
     */
    public ValidationOutput validate(Path baseDir) {
        return validate(baseDir, null);
    }

    /**
     * Validates the configuration rooted at the given directory, applying an environment overlay.
     *
     * <p>When {@code envName} is given, the configuration is resolved through {@code
     * environments/<envName>.yaml}, so what would actually be used at run time is what is
     * validated, and only that. A requested overlay that does not exist is reported as a validation
     * error rather than thrown, because {@code validate} accumulates problems instead of aborting.
     *
     * <p>When it is {@code null}, the project is validated under the base configuration and under
     * every overlay, since a value an overlay changes can break something only there (decision 38).
     * Each distinct error is reported once, prefixed with every configuration it occurs under —
     * {@code [base, env: dev] ...}. A project without overlays is validated once, unprefixed.
     *
     * @param baseDir the project base directory
     * @param envName the deployment-environment name whose overlay is applied, or {@code null} to
     *     validate the base configuration and every overlay
     * @return the accumulated validation result
     */
    public ValidationOutput validate(Path baseDir, @Nullable String envName) {
        return validate(baseDir, envName, Map.of());
    }

    /**
     * Validates the configuration as {@link #validate(Path, String)} does, resolving values against
     * externally-supplied variables as the load does.
     *
     * @param baseDir the project base directory
     * @param envName the deployment-environment name whose overlay is applied, or {@code null} to
     *     validate the base configuration and every overlay
     * @param variables variables the load is given at the highest precedence (ordinal 600), such as
     *     the Gradle extension's {@code variables}; empty for none
     * @return the accumulated validation result
     */
    public ValidationOutput validate(
            Path baseDir, @Nullable String envName, Map<String, String> variables) {
        if (envName != null) {
            return validateUnder(baseDir, envName, variables).output();
        }
        Path scanRoot = new ConfigLoader().resolveScanRoot(baseDir);
        List<String> overlays = new YamlFileScanner().listEnvironmentNames(scanRoot);
        if (overlays.isEmpty()) {
            return validateUnder(baseDir, null, variables).output();
        }

        // Each distinct error once, labelled with every configuration it occurs under. Keyed by
        // kind and text alike; the text alone would do, since every place that finds an error
        // words it its own way, but should two kinds ever share a text, each still lands in its
        // own section.
        Map<Problem, List<String>> labelsByError = new LinkedHashMap<>();
        Set<String> targetIds = new HashSet<>();
        Set<NodeId> taskIds = new HashSet<>();
        List<@Nullable String> configurations = new ArrayList<>();
        configurations.add(null);
        configurations.addAll(overlays);
        for (@Nullable String configuration : configurations) {
            Checked checked = validateUnder(baseDir, configuration, variables);
            targetIds.addAll(checked.targetIds());
            taskIds.addAll(checked.taskIds());
            String label = configuration == null ? "base" : "env: " + configuration;
            for (Problem error : checked.errors()) {
                labelsByError.computeIfAbsent(error, e -> new ArrayList<>()).add(label);
            }
        }
        List<Problem> problems = new ArrayList<>();
        labelsByError.forEach(
                (error, labels) ->
                        problems.add(new Problem(error.kind(), error.message(), labels)));
        List<String> errors = problems.stream().map(Problem::display).toList();
        return new ValidationOutput(errors, targetIds.size(), taskIds.size(), problems);
    }

    /** Validates the configuration under the base configuration or one overlay. */
    private Checked validateUnder(
            Path baseDir, @Nullable String envName, Map<String, String> variables) {
        List<Problem> errors = new ArrayList<>();
        YamlFileScanner scanner = new YamlFileScanner();
        TaskIdGenerator idGenerator = new TaskIdGenerator();

        // 1. Ensure migraphe.yaml exists.
        Path projectConfigFile = scanner.findProjectConfig(baseDir);
        if (projectConfigFile == null) {
            report(errors, Kind.PROJECT, "migraphe.yaml: Project configuration file not found");
            // Without migraphe.yaml no further validation is meaningful.
            return new Checked(errors, Set.of(), Set.of());
        }

        // Resolve the scan root: baseDir/scan-root if project.scan-root is set, otherwise baseDir.
        Path scanRoot = new ConfigLoader().resolveScanRoot(baseDir);

        // Resolve the environment overlay when one was requested, so the effective (run-time)
        // configuration is what gets validated.
        Map<String, String> overlay = new HashMap<>();
        if (envName != null) {
            reportAll(errors, Kind.ENVIRONMENT, loadOverlay(scanner, scanRoot, envName, overlay));
        }

        // 2. Load and validate each targets/*.yaml individually.
        List<Path> targetFiles = scanner.scanTargetFiles(scanRoot);
        List<Path> readableTargetFiles = new ArrayList<>();
        Set<String> unreadableTargetIds = new HashSet<>();
        Set<String> validTargetIds = new HashSet<>();
        Map<String, String> targetTypes = new HashMap<>();

        for (Path targetFile : targetFiles) {
            String targetId = targetIdOf(targetFile);
            List<String> readErrors = readYamlFile(targetFile, "targets/" + targetId + ".yaml");
            if (readErrors.isEmpty()) {
                readableTargetFiles.add(targetFile);
            } else {
                reportAll(errors, Kind.TARGET, readErrors);
                unreadableTargetIds.add(targetId);
            }
        }

        List<Path> taskFiles = scanner.scanTaskFiles(scanRoot);
        Map<NodeId, Path> readableTaskFiles = new HashMap<>();
        Set<NodeId> unreadableTaskIds = new HashSet<>();

        for (Path taskFile : taskFiles) {
            NodeId taskId = idGenerator.generateTaskId(scanRoot, taskFile);
            List<String> readErrors = readYamlFile(taskFile, "tasks/" + taskId.value() + ".yaml");
            if (readErrors.isEmpty()) {
                readableTaskFiles.put(taskId, taskFile);
            } else {
                reportAll(errors, Kind.TASK, readErrors);
                unreadableTaskIds.add(taskId);
            }
        }

        SmallRyeConfig resolved;
        try {
            resolved =
                    ConfigLoader.buildConfig(
                            new MultiFileYamlConfigSource(
                                    projectConfigFile, readableTargetFiles, readableTaskFiles),
                            overlay.isEmpty() ? null : new MapConfigSource(overlay, 500),
                            variables);
        } catch (RuntimeException e) {
            report(errors, Kind.PROJECT, describe(e));
            return new Checked(errors, Set.of(), Set.of());
        }

        Set<String> targetIdsWithFile = new HashSet<>();
        for (Path targetFile : readableTargetFiles) {
            targetIdsWithFile.add(targetIdOf(targetFile));
        }

        Set<String> targetIds = ConfigLoader.extractTargetIds(resolved);
        for (String targetId : targetIds) {
            if (unreadableTargetIds.contains(targetId)) {
                continue;
            }
            String targetSource = describeTarget(targetId, targetIdsWithFile);
            ConfigValue typeValue;
            try {
                typeValue = resolved.getConfigValue("target." + targetId + ".type");
            } catch (RuntimeException e) {
                report(errors, Kind.TARGET, targetSource + ": " + describe(e));
                continue;
            }
            String type = typeValue.getValue();
            if (type == null && typeValue.getRawValue() != null) {
                report(
                        errors,
                        Kind.TARGET,
                        targetSource + ": Could not expand 'type': " + typeValue.getRawValue());
                continue;
            }
            List<String> targetErrors = validateTargetType(targetSource, type);
            if (targetErrors.isEmpty() && type != null) {
                reportAll(
                        errors,
                        Kind.TARGET,
                        validateTargetValues(resolved, targetId, type, targetSource));
                validTargetIds.add(targetId);
                // Capture the effective target type for later plugin-specific task validation.
                targetTypes.put(targetId, type);
            } else {
                reportAll(errors, Kind.TARGET, targetErrors);
            }
        }

        // 3. Validate each task as resolved.
        Map<NodeId, TaskInfo> validTasks = new HashMap<>();

        Set<NodeId> taskIds =
                ConfigLoader.extractTaskIds(resolved, error -> report(errors, Kind.OTHER, error));

        Set<NodeId> disabledTasks = new HashSet<>();
        Set<NodeId> conditionalTasks = new HashSet<>();
        for (NodeId taskId : taskIds) {
            if (unreadableTaskIds.contains(taskId)) {
                continue;
            }
            String taskSource = describeTask(taskId, readableTaskFiles);
            Boolean enabled = null;
            String enabledError = null;
            try {
                enabled = ConfigLoader.declaredEnabled(resolved, taskId);
            } catch (RuntimeException e) {
                enabledError = taskSource + ": " + describe(e);
                report(errors, Kind.TASK, enabledError);
                conditionalTasks.add(taskId);
            }
            if (enabled != null) {
                conditionalTasks.add(taskId);
            }
            if (Boolean.FALSE.equals(enabled)) {
                disabledTasks.add(taskId);
            }
            PrefixedConfigSource task;
            try {
                task =
                        new PrefixedConfigSource(
                                resolved, MultiFileYamlConfigSource.taskKeyPrefix(taskId));
            } catch (RuntimeException e) {
                String taskError = taskSource + ": " + describe(e);
                if (!taskError.equals(enabledError)) {
                    report(errors, Kind.TASK, taskError);
                }
                continue;
            }
            List<String> taskErrors = validateTask(task, taskSource, validTargetIds, targetTypes);
            reportAll(errors, Kind.TASK, taskErrors);
            if (!Boolean.FALSE.equals(enabled) && taskErrors.isEmpty()) {
                validTasks.put(taskId, extractTaskInfo(task));
            }
        }

        // 4. Verify every dependency reference points to a known task.
        for (Map.Entry<NodeId, TaskInfo> entry : validTasks.entrySet()) {
            NodeId taskId = entry.getKey();
            TaskInfo taskInfo = entry.getValue();

            for (String depId : taskInfo.dependencies()) {
                NodeId depNodeId = NodeId.of(depId);
                if (disabledTasks.contains(depNodeId)) {
                    report(
                            errors,
                            Kind.DEPENDENCY,
                            describeTask(taskId, readableTaskFiles)
                                    + ": Dependency '"
                                    + depId
                                    + "' is disabled (enabled: is false)");
                } else if (conditionalTasks.contains(depNodeId)
                        && !conditionalTasks.contains(taskId)) {
                    report(
                            errors,
                            Kind.DEPENDENCY,
                            describeTask(taskId, readableTaskFiles)
                                    + ": Dependency '"
                                    + depId
                                    + "' declares enabled: and this task does not; declare"
                                    + " enabled: here too, or drop the dependency");
                } else if (!validTasks.containsKey(depNodeId)) {
                    report(
                            errors,
                            Kind.DEPENDENCY,
                            describeTask(taskId, readableTaskFiles)
                                    + ": Dependency '"
                                    + depId
                                    + "' not found");
                }
            }
        }

        // 5. Detect dependency cycles (DFS).
        List<String> cycleErrors = detectCycles(validTasks);
        reportAll(errors, Kind.CYCLE, cycleErrors);

        Set<String> checkedTargetIds = new HashSet<>(targetIds);
        checkedTargetIds.addAll(unreadableTargetIds);
        Set<NodeId> checkedTaskIds = new HashSet<>(taskIds);
        checkedTaskIds.addAll(unreadableTaskIds);
        return new Checked(errors, checkedTargetIds, checkedTaskIds);
    }

    /** What one configuration's validation found: its errors and the ids it checked. */
    private record Checked(List<Problem> errors, Set<String> targetIds, Set<NodeId> taskIds) {
        ValidationOutput output() {
            return new ValidationOutput(
                    errors.stream().map(Problem::display).toList(),
                    targetIds.size(),
                    taskIds.size(),
                    errors);
        }
    }

    /** A failure's message, or its type when it carries none, so the error still says something. */
    static String describe(RuntimeException e) {
        String message = e.getMessage();
        return message == null ? e.toString() : message;
    }

    /** Records an error found under a single configuration. */
    private static void report(List<Problem> errors, Kind kind, String message) {
        errors.add(new Problem(kind, message, List.of()));
    }

    private static void reportAll(List<Problem> errors, Kind kind, List<String> messages) {
        for (String message : messages) {
            report(errors, kind, message);
        }
    }

    /** Internal holder for the fields of a task needed during validation. */
    private record TaskInfo(String target, List<String> dependencies) {}

    /**
     * Reads {@code environments/<envName>.yaml} into {@code overlay}, returning any problems found.
     *
     * <p>A missing or unreadable overlay yields a validation error rather than an exception, so the
     * rest of the configuration is still checked and every problem is reported in one run.
     *
     * @param scanner the scanner used to locate and list overlays
     * @param scanRoot the scan-root directory (the one containing {@code environments/})
     * @param envName the requested environment name
     * @param overlay the map the overlay properties are read into
     * @return the errors encountered, or an empty list when the overlay loaded cleanly
     */
    private List<String> loadOverlay(
            YamlFileScanner scanner, Path scanRoot, String envName, Map<String, String> overlay) {
        String relativePath = "environments/" + envName + ".yaml";
        Path envFile = scanner.findEnvironmentFile(scanRoot, envName);

        if (envFile == null) {
            List<String> available = scanner.listEnvironmentNames(scanRoot);
            String availableText = available.isEmpty() ? "(none)" : String.join(", ", available);
            return List.of(
                    relativePath
                            + ": Environment overlay not found for --env "
                            + envName
                            + " (available: "
                            + availableText
                            + ")");
        }

        try {
            overlay.putAll(MultiFileYamlConfigSource.rawAwareYamlSource(envFile).getProperties());
            return List.of();
        } catch (IOException e) {
            return List.of(relativePath + ": Failed to load - " + e.getMessage());
        } catch (Exception e) {
            return List.of(relativePath + ": Invalid YAML - " + e.getMessage());
        }
    }

    /** Derives a target's id from its file name ({@code db1.yaml} &rarr; {@code db1}). */
    private static String targetIdOf(Path targetFile) {
        return targetFile.getFileName().toString().replaceAll("\\.yaml$", "");
    }

    /** Reads a single YAML file, reporting it when it cannot be loaded or parsed. */
    private List<String> readYamlFile(Path file, String relativePath) {
        try {
            MultiFileYamlConfigSource.rawAwareYamlSource(file);
            return List.of();
        } catch (IOException e) {
            return List.of(relativePath + ": Failed to load - " + e.getMessage());
        } catch (Exception e) {
            return List.of(relativePath + ": Invalid YAML - " + e.getMessage());
        }
    }

    /**
     * Names a target in an error: its file, or — for a target only {@code target.*} keys define,
     * such as one an environment overlay adds — its id.
     */
    private static String describeTarget(String targetId, Set<String> targetIdsWithFile) {
        return targetIdsWithFile.contains(targetId)
                ? "targets/" + targetId + ".yaml"
                : "target " + targetId + " (no target file; defined by target.* keys)";
    }

    /**
     * Names a task in an error: its file, or — for a task only {@code task.*} keys define — its id,
     * as the load does.
     */
    private static String describeTask(NodeId taskId, Map<NodeId, Path> taskFiles) {
        return taskFiles.containsKey(taskId)
                ? "tasks/" + taskId.value() + ".yaml"
                : "task " + taskId.value() + " (no task file; defined by task.* keys)";
    }

    /** Validates a target's resolved {@code type}. */
    private List<String> validateTargetType(String source, @Nullable String type) {
        if (type == null || type.isEmpty()) {
            return List.of(source + ": Missing required property 'type'");
        }
        if (!pluginRegistry.hasPlugin(type)) {
            return List.of(source + ": Unknown plugin type '" + type + "'");
        }
        return List.of();
    }

    /** Maps a target's resolved keys onto its plugin's target definition, as the load does. */
    private List<String> validateTargetValues(
            SmallRyeConfig resolved, String targetId, String type, String source) {
        try {
            Class<?> targetDefClass =
                    pluginRegistry.getRequiredPlugin(type).targetDefinitionClass();
            new SmallRyeConfigBuilder()
                    .withSources(new PrefixedConfigSource(resolved, "target." + targetId + "."))
                    .withMapping(targetDefClass)
                    .withValidateUnknown(false)
                    .build()
                    .getConfigMapping(targetDefClass);
            return List.of();
        } catch (RuntimeException e) {
            return List.of(source + ": " + e.getMessage());
        }
    }

    /** Validates a single task's resolved keys. */
    private List<String> validateTask(
            ConfigSource task,
            String source,
            Set<String> validTargetIds,
            Map<String, String> targetTypes) {
        List<String> errors = new ArrayList<>();
        Map<String, String> props = task.getProperties();

        // 'name' is required.
        String name = props.get("name");
        if (name == null || name.isEmpty()) {
            errors.add(source + ": Missing required property 'name'");
        }

        // 'target' is required.
        String target = props.get("target");
        if (target == null || target.isEmpty()) {
            errors.add(source + ": Missing required property 'target'");
        } else if (!validTargetIds.contains(target)) {
            errors.add(source + ": Target '" + target + "' not found");
        } else {
            // Run plugin-specific validation using the target's type.
            String type = targetTypes.get(target);
            if (type != null) {
                errors.addAll(validateWithPlugin(task, type, source));
            }
        }

        return errors;
    }

    /**
     * Runs plugin-specific validation by mapping the task file onto the plugin's task definition.
     */
    private List<String> validateWithPlugin(ConfigSource task, String type, String source) {
        List<String> errors = new ArrayList<>();

        try {
            var plugin = pluginRegistry.getPlugin(type);
            if (plugin == null) {
                return errors;
            }

            Class<?> taskDefClass = plugin.taskDefinitionClass();

            // Attempt the SmallRye Config mapping.
            SmallRyeConfig config =
                    new SmallRyeConfigBuilder()
                            .withSources(task)
                            .withMapping(taskDefClass)
                            .withValidateUnknown(false)
                            .build();

            // Resolve the mapping; an exception here means a required field is missing.
            Object mapped = config.getConfigMapping(taskDefClass);

            if (mapped instanceof TaskDefinition<?> definition
                    && definition.down().isEmpty()
                    && definition.noWayBack().isEmpty()) {
                errors.add(
                        source
                                + ": defines neither down: nor no_way_back:. Write the rollback, or"
                                + " state why there is none so the decision is on record.");
            }

        } catch (io.smallrye.config.ConfigValidationException e) {
            // Extract messages from the SmallRye validation error.
            for (String problem : extractValidationProblems(e)) {
                errors.add(source + ": " + problem);
            }
        } catch (Exception e) {
            // Other errors (mapping failures, etc.).
            String message = e.getMessage();
            if (message != null && message.contains("required")) {
                errors.add(source + ": " + message);
            }
        }

        return errors;
    }

    /** Extracts human-readable error messages from a SmallRye validation exception. */
    private List<String> extractValidationProblems(
            io.smallrye.config.ConfigValidationException exception) {
        List<String> problems = new ArrayList<>();
        String message = exception.getMessage();

        if (message != null) {
            // Recognise messages of the form "property name is required".
            if (message.contains("is required")) {
                problems.add("Missing required property - " + message);
            } else {
                problems.add(message);
            }
        }

        return problems;
    }

    /** Extracts a {@link TaskInfo} (target and dependencies) from a task's resolved keys. */
    private TaskInfo extractTaskInfo(ConfigSource task) {
        Map<String, String> props = task.getProperties();

        String target = props.getOrDefault("target", "");
        List<String> dependencies = new ArrayList<>();

        // Extract dependencies (list-indexed keys).
        for (Map.Entry<String, String> entry : props.entrySet()) {
            String key = entry.getKey();
            if (key.startsWith("dependencies[") && key.endsWith("]")) {
                dependencies.add(entry.getValue());
            }
        }

        return new TaskInfo(target, dependencies);
    }

    /** Detects circular task dependencies using depth-first search. */
    private List<String> detectCycles(Map<NodeId, TaskInfo> tasks) {
        List<String> errors = new ArrayList<>();
        Set<NodeId> visited = new HashSet<>();
        Set<NodeId> recursionStack = new HashSet<>();
        List<NodeId> path = new ArrayList<>();

        for (NodeId nodeId : tasks.keySet()) {
            if (!visited.contains(nodeId)) {
                String cycleError = detectCyclesDFS(nodeId, tasks, visited, recursionStack, path);
                if (cycleError != null) {
                    errors.add(cycleError);
                    break; // Report only the first cycle found.
                }
            }
        }

        return errors;
    }

    /** Recursive DFS helper that reports the first cycle reachable from {@code nodeId}. */
    private @Nullable String detectCyclesDFS(
            NodeId nodeId,
            Map<NodeId, TaskInfo> tasks,
            Set<NodeId> visited,
            Set<NodeId> recursionStack,
            List<NodeId> path) {

        visited.add(nodeId);
        recursionStack.add(nodeId);
        path.add(nodeId);

        TaskInfo taskInfo = tasks.get(nodeId);
        if (taskInfo != null) {
            for (String depIdStr : taskInfo.dependencies()) {
                NodeId depId = NodeId.of(depIdStr);

                if (!tasks.containsKey(depId)) {
                    // Missing dependency (already reported as a separate error).
                    continue;
                }

                if (recursionStack.contains(depId)) {
                    // Cycle detected.
                    int cycleStart = path.indexOf(depId);
                    List<NodeId> cycle = new ArrayList<>(path.subList(cycleStart, path.size()));
                    cycle.add(depId);
                    return "Circular dependency detected: "
                            + cycle.stream()
                                    .map(NodeId::value)
                                    .reduce((a, b) -> a + " -> " + b)
                                    .orElse("");
                }

                if (!visited.contains(depId)) {
                    String cycleError =
                            detectCyclesDFS(depId, tasks, visited, recursionStack, path);
                    if (cycleError != null) {
                        return cycleError;
                    }
                }
            }
        }

        recursionStack.remove(nodeId);
        path.remove(path.size() - 1);
        return null;
    }
}
