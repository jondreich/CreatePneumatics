package com.jondreich.createpneumatics.client;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Runs the GitHub CLI workflows behind the pause-menu Report a Bug button. Kept free of Minecraft
 * client classes so command construction, parsing and text formatting can be unit-tested in GameTests.
 */
public final class BugReportCli {
    private BugReportCli() {}

    public static final String REPOSITORY = "jondreich/CreatePneumatics";

    private static final Pattern ISSUE_URL = Pattern.compile("https://github\\.com/[^\\s/]+/[^\\s/]+/issues/\\d+");
    private static final String ATTACH_FLAG = "--attach";

    public enum AuthState { READY, NOT_LOGGED_IN, MISSING, OUTDATED, ERROR }

    public record AuthResult(AuthState state, String detail) {
        public boolean ready() {
            return state == AuthState.READY;
        }
    }

    /** Result of running one external process. {@code startError} is non-null if the process could not start. */
    public record ProcessResult(int exitCode, String output, boolean timedOut, String startError) {
        public boolean launched() {
            return startError == null;
        }

        public boolean ok() {
            return launched() && !timedOut && exitCode == 0;
        }
    }

    @FunctionalInterface
    public interface ProcessRunner {
        ProcessResult run(List<String> command, long timeoutSeconds);
    }

    public record SubmitResult(boolean success, String issueUrl, String error) {}

    /**
     * Checks that gh is installed, logged in, and new enough to support {@code gh issue create --attach}
     * (first-party attachment upload; added in gh 2.99.0).
     */
    public static AuthResult checkGh(ProcessRunner runner) {
        ProcessResult auth = runner.run(List.of("gh", "auth", "status"), 20);
        if (!auth.launched()) {
            return new AuthResult(AuthState.MISSING, auth.startError());
        }
        if (auth.timedOut()) {
            return new AuthResult(AuthState.ERROR, "`gh auth status` timed out");
        }
        if (auth.exitCode() != 0) {
            return new AuthResult(AuthState.NOT_LOGGED_IN, auth.output());
        }

        ProcessResult help = runner.run(List.of("gh", "issue", "create", "--help"), 20);
        if (!help.launched()) {
            return new AuthResult(AuthState.MISSING, help.startError());
        }
        if (help.timedOut()) {
            return new AuthResult(AuthState.ERROR, "`gh issue create --help` timed out");
        }
        if (help.exitCode() != 0) {
            return new AuthResult(AuthState.ERROR, help.output());
        }
        if (!help.output().contains(ATTACH_FLAG)) {
            return new AuthResult(AuthState.OUTDATED,
                    "This GitHub CLI does not support `gh issue create --attach`; update to gh 2.99.0 or newer.");
        }
        return new AuthResult(AuthState.READY, auth.output());
    }

    /**
     * Creates the issue with {@code gh issue create}, using the first-party {@code --attach} flag to
     * upload the screenshot and rewrite the body's relative image reference to the hosted asset URL.
     */
    public static SubmitResult submit(Path screenshot, String title, String description, String systemInfo,
                                      ProcessRunner runner) {
        String issueTitle = sanitizeTitle(title);
        boolean hasScreenshot = screenshot != null && Files.isRegularFile(screenshot);

        Path bodyFile = null;
        try {
            Path bodyDir = hasScreenshot ? screenshot.toAbsolutePath().getParent() : null;
            bodyFile = bodyDir != null
                    ? Files.createTempFile(bodyDir, ".create-pneumatics-bug-report-", ".md")
                    : Files.createTempFile("create-pneumatics-bug-report-", ".md");
            String bodyReference = hasScreenshot ? "./" + screenshot.getFileName() : null;
            Files.writeString(bodyFile, buildIssueBody(description, bodyReference, systemInfo),
                    StandardCharsets.UTF_8);

            List<String> command = new ArrayList<>(List.of("gh", "issue", "create", "--repo", REPOSITORY,
                    "--title", issueTitle, "--body-file", bodyFile.toString()));
            if (hasScreenshot) {
                command.add(ATTACH_FLAG);
                command.add(screenshot.toAbsolutePath() + "#Bug report screenshot");
            }
            ProcessResult issue = runner.run(command, 60);
            if (!issue.ok()) {
                return new SubmitResult(false, null,
                        "`gh issue create` failed: " + describeFailure(issue));
            }
            String issueUrl = extractIssueUrl(issue.output());
            if (issueUrl == null) issueUrl = issue.output().trim();
            return new SubmitResult(true, issueUrl, null);
        } catch (IOException e) {
            return new SubmitResult(false, null, "Could not prepare the issue body: " + e.getMessage());
        } finally {
            if (bodyFile != null) {
                try {
                    Files.deleteIfExists(bodyFile);
                } catch (IOException ignored) {}
            }
        }
    }

    public static String buildIssueBody(String description, String screenshotReference, String systemInfo) {
        StringBuilder body = new StringBuilder();
        body.append("### Description\n\n");
        String details = description == null ? "" : description.strip();
        body.append(details.isEmpty() ? "_No description provided._" : details).append("\n\n");

        body.append("### Screenshot\n\n");
        if (screenshotReference != null && !screenshotReference.isBlank()) {
            body.append("![Bug report screenshot](").append(screenshotReference).append(")\n\n");
        } else {
            body.append("_No screenshot was attached._\n\n");
        }

        body.append("### System Information\n\n");
        String info = systemInfo == null ? "" : systemInfo.strip();
        body.append(info.isEmpty() ? "- System information unavailable" : info).append('\n');
        body.append("\n---\n_Submitted from the in-game Report a Bug button._\n");
        return body.toString();
    }

    public static String sanitizeTitle(String title) {
        String clean = title == null ? "" : title.replaceAll("[\\r\\n]+", " ").trim();
        if (clean.isEmpty()) return "Bug report";
        return clean.length() > 120 ? clean.substring(0, 120) : clean;
    }

    public static String extractIssueUrl(String output) {
        if (output == null) return null;
        Matcher matcher = ISSUE_URL.matcher(output);
        return matcher.find() ? matcher.group() : null;
    }

    private static String describeFailure(ProcessResult result) {
        if (!result.launched()) return "command could not start (" + result.startError() + ")";
        if (result.timedOut()) return "command timed out";
        String output = shorten(result.output());
        return output.isEmpty() ? "exit code " + result.exitCode() : "exit code " + result.exitCode() + ": " + output;
    }

    private static String shorten(String text) {
        if (text == null) return "";
        String clean = text.strip();
        return clean.length() <= 600 ? clean : clean.substring(0, 600) + "…";
    }

    /** Runs a command with merged stdout/stderr captured to a temp file, so pipes cannot block. */
    public static ProcessResult runSystem(List<String> command, long timeoutSeconds) {
        Path outputFile = null;
        try {
            outputFile = Files.createTempFile("create-pneumatics-gh-", ".log");
            ProcessBuilder builder = new ProcessBuilder(new ArrayList<>(command));
            builder.redirectErrorStream(true);
            builder.redirectOutput(outputFile.toFile());
            Process process = builder.start();
            boolean finished = process.waitFor(timeoutSeconds, TimeUnit.SECONDS);
            if (!finished) {
                process.destroyForcibly();
                String output = readOutput(outputFile);
                return new ProcessResult(-1, output, true, null);
            }
            return new ProcessResult(process.exitValue(), readOutput(outputFile), false, null);
        } catch (IOException e) {
            return new ProcessResult(-1, "", false, e.getMessage() != null ? e.getMessage() : e.toString());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return new ProcessResult(-1, "", false, "interrupted");
        } finally {
            if (outputFile != null) {
                try {
                    Files.deleteIfExists(outputFile);
                } catch (IOException ignored) {}
            }
        }
    }

    private static String readOutput(Path file) {
        try {
            return Files.readString(file, StandardCharsets.UTF_8).strip();
        } catch (IOException e) {
            return "";
        }
    }
}
