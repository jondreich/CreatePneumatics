package com.jondreich.createpneumatics.client;

import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Runs the GitHub CLI workflows behind the pause-menu Report a Bug button. Kept free of Minecraft
 * client classes so the command construction, parsing and text formatting can be unit-tested in
 * GameTests.
 */
public final class BugReportCli {
    private BugReportCli() {}

    public static final String REPOSITORY = "jondreich/CreatePneumatics";
    public static final String GIST_DESCRIPTION = "Create Pneumatics bug report screenshot";

    private static final Pattern GIST_URL = Pattern.compile("https://gist\\.github\\.com/[^\\s/]+/[^\\s/]+");
    private static final Pattern ISSUE_URL = Pattern.compile("https://github\\.com/[^\\s/]+/[^\\s/]+/issues/\\d+");

    public enum AuthState { READY, NOT_LOGGED_IN, MISSING, ERROR }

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

    public record SubmitResult(boolean success, String issueUrl, String error, String gistUrl) {}

    public static AuthResult checkGh(ProcessRunner runner) {
        ProcessResult result = runner.run(List.of("gh", "auth", "status"), 20);
        if (!result.launched()) {
            return new AuthResult(AuthState.MISSING, result.startError());
        }
        if (result.timedOut()) {
            return new AuthResult(AuthState.ERROR, "`gh auth status` timed out");
        }
        if (result.exitCode() == 0) {
            return new AuthResult(AuthState.READY, result.output());
        }
        return new AuthResult(AuthState.NOT_LOGGED_IN, result.output());
    }

    /**
     * Uploads the screenshot as a secret gist (GitHub issue creation has no direct attachment flag in gh),
     * embeds its raw URL in the issue body, and creates the issue with {@code gh issue create}.
     */
    public static SubmitResult submit(Path screenshot, String title, String description, String systemInfo,
                                      ProcessRunner runner) {
        String issueTitle = sanitizeTitle(title);
        String gistUrl = null;
        String screenshotUrl = null;

        if (screenshot != null && Files.isRegularFile(screenshot)) {
            ProcessResult gist = runner.run(List.of("gh", "gist", "create", "--desc", GIST_DESCRIPTION,
                    screenshot.toAbsolutePath().toString()), 60);
            if (!gist.ok()) {
                return new SubmitResult(false, null,
                        "Could not upload the screenshot with `gh gist create`: " + describeFailure(gist), null);
            }
            gistUrl = extractGistUrl(gist.output());
            if (gistUrl == null) {
                return new SubmitResult(false, null,
                        "`gh gist create` did not return a gist URL: " + shorten(gist.output()), null);
            }
            screenshotUrl = gistRawUrl(gistUrl, screenshot.getFileName().toString());
        }

        Path bodyFile = null;
        try {
            bodyFile = Files.createTempFile("create-pneumatics-bug-report-", ".md");
            Files.writeString(bodyFile, buildIssueBody(description, screenshotUrl, gistUrl, systemInfo),
                    StandardCharsets.UTF_8);
            ProcessResult issue = runner.run(List.of("gh", "issue", "create", "--repo", REPOSITORY,
                    "--title", issueTitle, "--body-file", bodyFile.toString()), 60);
            if (!issue.ok()) {
                return new SubmitResult(false, null,
                        "`gh issue create` failed: " + describeFailure(issue), gistUrl);
            }
            String issueUrl = extractIssueUrl(issue.output());
            if (issueUrl == null) issueUrl = issue.output().trim();
            return new SubmitResult(true, issueUrl, null, gistUrl);
        } catch (IOException e) {
            return new SubmitResult(false, null, "Could not prepare the issue body: " + e.getMessage(), gistUrl);
        } finally {
            if (bodyFile != null) {
                try {
                    Files.deleteIfExists(bodyFile);
                } catch (IOException ignored) {}
            }
        }
    }

    public static String buildIssueBody(String description, String screenshotRawUrl, String gistUrl,
                                        String systemInfo) {
        StringBuilder body = new StringBuilder();
        body.append("### Description\n\n");
        String details = description == null ? "" : description.strip();
        body.append(details.isEmpty() ? "_No description provided._" : details).append("\n\n");

        if (screenshotRawUrl != null && !screenshotRawUrl.isBlank()) {
            body.append("### Screenshot\n\n");
            body.append("![Bug report screenshot](").append(screenshotRawUrl).append(")\n\n");
            if (gistUrl != null && !gistUrl.isBlank()) {
                body.append("Screenshot gist: ").append(gistUrl).append("\n\n");
            }
        } else {
            body.append("### Screenshot\n\n_No screenshot was attached._\n\n");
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

    public static String extractGistUrl(String output) {
        return find(GIST_URL, output);
    }

    public static String extractIssueUrl(String output) {
        return find(ISSUE_URL, output);
    }

    public static String gistRawUrl(String gistUrl, String fileName) {
        try {
            URI uri = URI.create(gistUrl.trim());
            String path = uri.getPath() == null ? "" : uri.getPath().replaceAll("^/+|/+$", "");
            String[] parts = path.split("/");
            if (parts.length >= 2 && !parts[0].isEmpty() && !parts[1].isEmpty()) {
                String encodedName = URLEncoder.encode(fileName, StandardCharsets.UTF_8).replace("+", "%20");
                return "https://gist.githubusercontent.com/" + parts[0] + "/" + parts[1] + "/raw/" + encodedName;
            }
        } catch (Exception ignored) {}
        return gistUrl;
    }

    private static String find(Pattern pattern, String output) {
        if (output == null) return null;
        Matcher matcher = pattern.matcher(output);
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
