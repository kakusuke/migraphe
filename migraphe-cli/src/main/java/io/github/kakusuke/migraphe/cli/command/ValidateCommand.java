package io.github.kakusuke.migraphe.cli.command;

import io.github.kakusuke.migraphe.cli.resolver.LockFile;
import io.github.kakusuke.migraphe.cli.resolver.LockFileReader;
import io.github.kakusuke.migraphe.cli.resolver.LockOutOfSyncException;
import io.github.kakusuke.migraphe.cli.resolver.LockSyncChecker;
import io.github.kakusuke.migraphe.cli.resolver.PluginConfigParseResult;
import io.github.kakusuke.migraphe.cli.resolver.PluginConfigPreParser;
import io.github.kakusuke.migraphe.cli.util.AnsiColor;
import io.github.kakusuke.migraphe.core.config.ConfigValidator;
import io.github.kakusuke.migraphe.core.config.ConfigValidator.ValidationOutput;
import io.github.kakusuke.migraphe.core.plugin.PluginRegistry;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Optional;
import java.util.function.Predicate;
import org.jspecify.annotations.Nullable;

/**
 * The {@code validate} command, which checks the project configuration offline.
 *
 * <p>Runs without any database connection: it validates the project file, targets, tasks,
 * dependencies, graph structure, and the plugin lockfile, accumulating every error and printing
 * them as grouped per-step results. Exits with {@code 0} only when all checks pass.
 */
public class ValidateCommand implements Command {

    /** What every dependency error holds right after its task's source. */
    private static final String DEPENDENCY_ERROR = ": Dependency '";

    private final Path baseDir;
    private final PluginRegistry pluginRegistry;
    private final @Nullable String envName;
    private final boolean colorEnabled;

    /**
     * Creates the validate command with color support auto-detected.
     *
     * @param baseDir the project base directory containing {@code migraphe.yaml}
     * @param pluginRegistry the registry of loaded plugins used to validate plugin-typed entries
     * @param envName the deployment-environment name whose {@code environments/<envName>.yaml}
     *     overlay is applied, or {@code null} to validate the base configuration and every overlay
     */
    public ValidateCommand(Path baseDir, PluginRegistry pluginRegistry, @Nullable String envName) {
        this(baseDir, pluginRegistry, envName, AnsiColor.isColorEnabled());
    }

    /**
     * Full constructor exposing the color flag, intended primarily for testing.
     *
     * @param baseDir the project base directory containing {@code migraphe.yaml}
     * @param pluginRegistry the registry of loaded plugins used to validate plugin-typed entries
     * @param envName the deployment-environment name whose {@code environments/<envName>.yaml}
     *     overlay is applied, or {@code null} to validate the base configuration and every overlay
     * @param colorEnabled {@code true} to colorize console output
     */
    public ValidateCommand(
            Path baseDir,
            PluginRegistry pluginRegistry,
            @Nullable String envName,
            boolean colorEnabled) {
        this.baseDir = baseDir;
        this.pluginRegistry = pluginRegistry;
        this.envName = envName;
        this.colorEnabled = colorEnabled;
    }

    @Override
    public int execute() {
        printHeader();

        ConfigValidator validator = new ConfigValidator(pluginRegistry);
        ValidationOutput result = validator.validate(baseDir, envName);

        // Display each check step.
        displayCheckResults(result);

        // 6. Plugin lockfile (declared plugins only)
        List<String> lockErrors = checkLockfile();
        printCheckResult("Checking plugin lockfile...", lockErrors.isEmpty(), lockErrors);

        // Display the summary.
        boolean valid = result.isValid() && lockErrors.isEmpty();
        if (valid) {
            System.out.println();
            printSuccess("Validation successful.");
            return 0;
        } else {
            System.out.println();
            int errorCount = result.errors().size() + lockErrors.size();
            printError(
                    "Validation failed with "
                            + errorCount
                            + " error"
                            + (errorCount == 1 ? "" : "s")
                            + ".");
            return 1;
        }
    }

    private List<String> checkLockfile() {
        Path yamlPath = baseDir.resolve("migraphe.yaml");
        if (!java.nio.file.Files.exists(yamlPath)) {
            return List.of();
        }
        PluginConfigParseResult parsed = new PluginConfigPreParser().parse(yamlPath);
        if (parsed.plugins().isEmpty()) {
            return List.of();
        }
        Path lockPath = baseDir.resolve("migraphe.lock.yaml");
        Optional<LockFile> lock;
        try {
            lock = new LockFileReader().read(lockPath);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        if (lock.isEmpty()) {
            return List.of("migraphe.lock.yaml is missing. Run 'migraphe pin' to generate it.");
        }
        try {
            new LockSyncChecker().check(parsed, lock.get());
            return List.of();
        } catch (LockOutOfSyncException e) {
            return List.of(e.getMessage());
        }
    }

    private void printHeader() {
        System.out.println("Validation");
        System.out.println("==========");
        System.out.println();
    }

    private void displayCheckResults(ValidationOutput result) {
        List<String> errors = result.errors();
        List<Integer> unclaimed = new ArrayList<>();
        for (int i = 0; i < errors.size(); i++) {
            unclaimed.add(i);
        }

        // 1. Project configuration
        List<String> projectErrors =
                claim(result, unclaimed, message -> message.startsWith("migraphe.yaml"));
        printCheckResult(
                "Checking project configuration...", projectErrors.isEmpty(), projectErrors);

        // Early exit when migraphe.yaml is missing.
        if (!projectErrors.isEmpty() && errors.stream().anyMatch(e -> e.contains("not found"))) {
            return;
        }

        // 1b. Environment overlays: the requested one, or every overlay that has errors.
        List<String> envErrors =
                claim(result, unclaimed, message -> message.startsWith("environments/"));
        if (envName != null) {
            printCheckResult(
                    "Checking environment overlay (" + envName + ")...",
                    envErrors.isEmpty(),
                    envErrors);
        } else if (!envErrors.isEmpty()) {
            printCheckResult("Checking environment overlays...", false, envErrors);
        }

        // 2. Targets
        List<String> targetErrors =
                claim(
                        result,
                        unclaimed,
                        message -> message.startsWith("targets/") || message.startsWith("target "));
        printCheckResult(
                "Checking targets (" + result.targetCount() + ")...",
                targetErrors.isEmpty(),
                targetErrors);

        // 3. Tasks
        List<String> taskFileErrors =
                claim(
                        result,
                        unclaimed,
                        message ->
                                (message.startsWith("tasks/") || message.startsWith("task "))
                                        && !message.contains(DEPENDENCY_ERROR));
        printCheckResult(
                "Checking tasks (" + result.taskCount() + ")...",
                taskFileErrors.isEmpty(),
                taskFileErrors);

        // 4. Dependencies
        List<String> depErrors =
                claim(result, unclaimed, message -> message.contains(DEPENDENCY_ERROR));
        printCheckResult("Checking dependencies...", depErrors.isEmpty(), depErrors);

        // 5. Graph structure
        List<String> cycleErrors =
                claim(result, unclaimed, message -> message.contains("Circular"));
        printCheckResult("Checking graph structure...", cycleErrors.isEmpty(), cycleErrors);

        // 6. Whatever no check above claimed: an error not tied to a file, such as a task or
        // target only configuration keys define, still has to be shown.
        List<String> otherErrors = claim(result, unclaimed, message -> true);
        if (!otherErrors.isEmpty()) {
            printCheckResult("Checking other configuration...", false, otherErrors);
        }
    }

    /**
     * Takes, out of the errors no section has claimed yet, those whose text — without the
     * configurations it occurs under — {@code belongs} accepts, and returns them as shown. Each
     * error is thereby listed under one section only.
     */
    private static List<String> claim(
            ValidationOutput result, List<Integer> unclaimed, Predicate<String> belongs) {
        List<String> claimed = new ArrayList<>();
        for (Iterator<Integer> it = unclaimed.iterator(); it.hasNext(); ) {
            int i = it.next();
            if (belongs.test(result.problems().get(i).message())) {
                claimed.add(result.errors().get(i));
                it.remove();
            }
        }
        return claimed;
    }

    private void printCheckResult(String label, boolean success, List<String> errors) {
        if (success) {
            String ok = colorEnabled ? AnsiColor.green("OK") : "OK";
            System.out.println(label + " " + ok);
        } else {
            String fail = colorEnabled ? AnsiColor.red("FAIL") : "FAIL";
            System.out.println(label + " " + fail);
            for (String error : errors) {
                String marker = colorEnabled ? AnsiColor.red("×") : "×";
                System.out.println("  " + marker + " " + error);
            }
        }
    }

    private void printSuccess(String message) {
        if (colorEnabled) {
            System.out.println(AnsiColor.green(message));
        } else {
            System.out.println(message);
        }
    }

    private void printError(String message) {
        if (colorEnabled) {
            System.out.println(AnsiColor.red(message));
        } else {
            System.out.println(message);
        }
    }
}
