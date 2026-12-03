package io.github.kakusuke.migraphe.cli.command;

import io.github.kakusuke.migraphe.cli.resolver.LockFile;
import io.github.kakusuke.migraphe.cli.resolver.LockFileReader;
import io.github.kakusuke.migraphe.cli.resolver.LockOutOfSyncException;
import io.github.kakusuke.migraphe.cli.resolver.LockSyncChecker;
import io.github.kakusuke.migraphe.cli.resolver.PluginConfigParseResult;
import io.github.kakusuke.migraphe.cli.resolver.PluginConfigPreParser;
import io.github.kakusuke.migraphe.cli.util.AnsiColor;
import io.github.kakusuke.migraphe.core.config.ConfigValidator;
import io.github.kakusuke.migraphe.core.config.ConfigValidator.Kind;
import io.github.kakusuke.migraphe.core.config.ConfigValidator.ValidationOutput;
import io.github.kakusuke.migraphe.core.plugin.PluginRegistry;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.jspecify.annotations.Nullable;

/**
 * The {@code validate} command, which checks the project configuration offline.
 *
 * <p>Runs without any database connection: it validates the project file, targets, tasks,
 * dependencies, graph structure, and the plugin lockfile, accumulating every error and printing
 * them as grouped per-step results. Exits with {@code 0} only when all checks pass.
 */
public class ValidateCommand implements Command {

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
        // 1. Project configuration
        List<String> projectErrors = errorsOf(result, Kind.PROJECT);
        printCheckResult(
                "Checking project configuration...", projectErrors.isEmpty(), projectErrors);

        // Early exit when migraphe.yaml is missing.
        if (!projectErrors.isEmpty()) {
            return;
        }

        // 1b. Environment overlays: the requested one, or every overlay that has errors.
        List<String> envErrors = errorsOf(result, Kind.ENVIRONMENT);
        if (envName != null) {
            printCheckResult(
                    "Checking environment overlay (" + envName + ")...",
                    envErrors.isEmpty(),
                    envErrors);
        } else if (!envErrors.isEmpty()) {
            printCheckResult("Checking environment overlays...", false, envErrors);
        }

        // 2. Targets
        List<String> targetErrors = errorsOf(result, Kind.TARGET);
        printCheckResult(
                "Checking targets (" + result.targetCount() + ")...",
                targetErrors.isEmpty(),
                targetErrors);

        // 3. Tasks
        List<String> taskFileErrors = errorsOf(result, Kind.TASK);
        printCheckResult(
                "Checking tasks (" + result.taskCount() + ")...",
                taskFileErrors.isEmpty(),
                taskFileErrors);

        // 4. Dependencies
        List<String> depErrors = errorsOf(result, Kind.DEPENDENCY);
        printCheckResult("Checking dependencies...", depErrors.isEmpty(), depErrors);

        // 5. Graph structure
        List<String> cycleErrors = errorsOf(result, Kind.CYCLE);
        printCheckResult("Checking graph structure...", cycleErrors.isEmpty(), cycleErrors);

        // 6. Errors not tied to one target or task, such as a key that names no task field.
        List<String> otherErrors = errorsOf(result, Kind.OTHER);
        if (!otherErrors.isEmpty()) {
            printCheckResult("Checking other configuration...", false, otherErrors);
        }
    }

    /** The errors of one kind, as shown. */
    private static List<String> errorsOf(ValidationOutput result, Kind kind) {
        List<String> errors = new ArrayList<>();
        for (int i = 0; i < result.problems().size(); i++) {
            if (result.problems().get(i).kind() == kind) {
                errors.add(result.errors().get(i));
            }
        }
        return errors;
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
