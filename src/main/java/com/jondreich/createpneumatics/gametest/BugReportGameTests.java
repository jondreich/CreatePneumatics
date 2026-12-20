package com.jondreich.createpneumatics.gametest;

import com.jondreich.createpneumatics.CreatePneumatics;
import com.jondreich.createpneumatics.client.BugReportCli;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/** Tests the pure GitHub CLI command construction/parsing behind the Report a Bug button. */
@GameTestHolder(CreatePneumatics.MODID)
@PrefixGameTestTemplate(false)
public class BugReportGameTests {

    @GameTest(template = "empty")
    public static void checkGhClassifiesAuthStates(GameTestHelper helper) {
        BugReportCli.AuthResult ready = BugReportCli.checkGh((cmd, timeout) -> {
            if (!cmd.equals(List.of("gh", "auth", "status")))
                helper.fail("Unexpected auth command: " + cmd);
            return new BugReportCli.ProcessResult(0, "Logged in to github.com account test", false, null);
        });
        if (ready.state() != BugReportCli.AuthState.READY) helper.fail("Exit 0 should be READY, got " + ready);

        BugReportCli.AuthResult loggedOut = BugReportCli.checkGh((cmd, timeout) ->
                new BugReportCli.ProcessResult(1, "You are not logged into any GitHub hosts.", false, null));
        if (loggedOut.state() != BugReportCli.AuthState.NOT_LOGGED_IN)
            helper.fail("Exit 1 should be NOT_LOGGED_IN, got " + loggedOut);

        BugReportCli.AuthResult missing = BugReportCli.checkGh((cmd, timeout) ->
                new BugReportCli.ProcessResult(-1, "", false, "Cannot run program \"gh\": error=2, No such file"));
        if (missing.state() != BugReportCli.AuthState.MISSING)
            helper.fail("Start failure should be MISSING, got " + missing);

        BugReportCli.AuthResult timedOut = BugReportCli.checkGh((cmd, seconds) ->
                new BugReportCli.ProcessResult(-1, "", true, null));
        if (timedOut.state() != BugReportCli.AuthState.ERROR)
            helper.fail("Timeout should be ERROR, got " + timedOut);
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void submitUploadsScreenshotThenCreatesIssue(GameTestHelper helper) {
        Path screenshot = null;
        try {
            screenshot = Files.createTempFile("create-pneumatics-test-shot-", ".png");
            Files.writeString(screenshot, "fake-png-data", StandardCharsets.UTF_8);
            Path shot = screenshot;
            List<List<String>> calls = new ArrayList<>();
            List<String> bodies = new ArrayList<>();
            BugReportCli.ProcessRunner runner = (command, timeout) -> {
                calls.add(List.copyOf(command));
                if (command.size() >= 3 && command.get(0).equals("gh") && command.get(1).equals("gist")) {
                    if (!command.contains("--desc") || !command.contains(BugReportCli.GIST_DESCRIPTION)
                            || !command.get(command.size() - 1).equals(shot.toAbsolutePath().toString()))
                        helper.fail("Unexpected gist command: " + command);
                    return new BugReportCli.ProcessResult(0,
                            "Creating gist...\nhttps://gist.github.com/testuser/abc123def456\n", false, null);
                }
                if (command.size() >= 2 && command.get(0).equals("gh") && command.get(1).equals("issue")) {
                    int bodyIndex = command.indexOf("--body-file");
                    if (bodyIndex < 0 || bodyIndex + 1 >= command.size())
                        helper.fail("Issue command missing --body-file: " + command);
                    try {
                        bodies.add(Files.readString(Path.of(command.get(bodyIndex + 1)), StandardCharsets.UTF_8));
                    } catch (IOException e) {
                        helper.fail("Could not read issue body file: " + e);
                    }
                    return new BugReportCli.ProcessResult(0,
                            "https://github.com/jondreich/CreatePneumatics/issues/42\n", false, null);
                }
                return new BugReportCli.ProcessResult(1, "unexpected command " + command, false, null);
            };

            BugReportCli.SubmitResult result = BugReportCli.submit(shot, "Crash\nwhen placing",
                    "It crashed\nDetails here", "- Mod: Create Pneumatics 0.1.0", runner);
            if (!result.success()) helper.fail("Submission should succeed, got " + result);
            if (!"https://github.com/jondreich/CreatePneumatics/issues/42".equals(result.issueUrl()))
                helper.fail("Unexpected issue URL: " + result.issueUrl());
            if (!"https://gist.github.com/testuser/abc123def456".equals(result.gistUrl()))
                helper.fail("Unexpected gist URL: " + result.gistUrl());
            if (calls.size() != 2) helper.fail("Expected gist then issue command, got " + calls);
            if (!calls.get(0).subList(0, 4).equals(List.of("gh", "gist", "create", "--desc")))
                helper.fail("First command should create the screenshot gist: " + calls.get(0));
            List<String> issue = calls.get(1);
            if (!issue.subList(0, 5).equals(List.of("gh", "issue", "create", "--repo", BugReportCli.REPOSITORY))
                    || !issue.contains("--title") || !issue.get(issue.indexOf("--title") + 1).equals("Crash when placing"))
                helper.fail("Unexpected issue command: " + issue);
            if (bodies.size() != 1) helper.fail("Expected one issue body file, got " + bodies);
            String body = bodies.get(0);
            String expectedRawUrl = "https://gist.githubusercontent.com/testuser/abc123def456/raw/"
                    + shot.getFileName();
            if (!body.contains("It crashed") || !body.contains("Details here"))
                helper.fail("Body missing description:\n" + body);
            if (!body.contains("![Bug report screenshot](" + expectedRawUrl + ")"))
                helper.fail("Body missing screenshot markdown " + expectedRawUrl + ":\n" + body);
            if (!body.contains("Screenshot gist: https://gist.github.com/testuser/abc123def456"))
                helper.fail("Body missing gist link:\n" + body);
            if (!body.contains("### System Information") || !body.contains("- Mod: Create Pneumatics 0.1.0"))
                helper.fail("Body missing system info:\n" + body);
            helper.succeed();
        } catch (IOException e) {
            helper.fail("Test IO failure: " + e);
        } finally {
            if (screenshot != null) {
                try {
                    Files.deleteIfExists(screenshot);
                } catch (IOException ignored) {}
            }
        }
    }

    @GameTest(template = "empty")
    public static void submissionHandlesMissingScreenshotAndFailures(GameTestHelper helper) {
        List<List<String>> calls = new ArrayList<>();
        List<String> bodies = new ArrayList<>();
        BugReportCli.ProcessRunner okRunner = (command, timeout) -> {
            calls.add(List.copyOf(command));
            if (command.size() >= 2 && command.get(1).equals("issue")) {
                int idx = command.indexOf("--body-file");
                try {
                    bodies.add(Files.readString(Path.of(command.get(idx + 1)), StandardCharsets.UTF_8));
                } catch (IOException e) {
                    helper.fail("Could not read body: " + e);
                }
                return new BugReportCli.ProcessResult(0,
                        "https://github.com/jondreich/CreatePneumatics/issues/7", false, null);
            }
            return new BugReportCli.ProcessResult(1, "gist should not run", false, null);
        };
        BugReportCli.SubmitResult noShot = BugReportCli.submit(null, "No shot", "Description", "- OS: test", okRunner);
        if (!noShot.success()) helper.fail("No-screenshot report should still submit, got " + noShot);
        if (calls.size() != 1 || !calls.get(0).get(1).equals("issue"))
            helper.fail("No-screenshot report should skip gist and only create the issue: " + calls);
        if (bodies.size() != 1 || !bodies.get(0).contains("_No screenshot was attached._"))
            helper.fail("Body should note the missing screenshot: " + bodies);

        List<List<String>> failureCalls = new ArrayList<>();
        BugReportCli.ProcessRunner gistFail = (command, timeout) -> {
            failureCalls.add(List.copyOf(command));
            return new BugReportCli.ProcessResult(1, "HTTP 403: missing gist scope", false, null);
        };
        Path shot = null;
        try {
            shot = Files.createTempFile("create-pneumatics-test-fail-", ".png");
            BugReportCli.SubmitResult failed = BugReportCli.submit(shot, "Title", "Desc", "Info", gistFail);
            if (failed.success()) helper.fail("Gist failure should fail the submission");
            if (failed.error() == null || !failed.error().contains("gist"))
                helper.fail("Failure should mention gist: " + failed.error());
            if (failureCalls.size() != 1)
                helper.fail("Issue creation must not run after gist failure: " + failureCalls);
        } catch (IOException e) {
            helper.fail("Test IO failure: " + e);
        } finally {
            if (shot != null) {
                try {
                    Files.deleteIfExists(shot);
                } catch (IOException ignored) {}
            }
        }
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void parsingAndTextHelpersHandleEdgeCases(GameTestHelper helper) {
        if (!BugReportCli.sanitizeTitle("  hello\nworld  ").equals("hello world"))
            helper.fail("Newlines should collapse in title");
        if (!BugReportCli.sanitizeTitle(" \n ").equals("Bug report"))
            helper.fail("Blank title should fall back to 'Bug report'");
        if (BugReportCli.sanitizeTitle("x".repeat(200)).length() != 120)
            helper.fail("Title should cap at 120 characters");

        String gistOutput = "some warning\nhttps://gist.github.com/rob/abc123\nmore text";
        if (!"https://gist.github.com/rob/abc123".equals(BugReportCli.extractGistUrl(gistOutput)))
            helper.fail("Failed to parse gist URL from output");
        if (!"https://gist.githubusercontent.com/rob/abc123/raw/My%20Shot.png"
                .equals(BugReportCli.gistRawUrl("https://gist.github.com/rob/abc123/", "My Shot.png")))
            helper.fail("Failed to build encoded gist raw URL: "
                    + BugReportCli.gistRawUrl("https://gist.github.com/rob/abc123/", "My Shot.png"));
        String issueOutput = "Creating issue\nhttps://github.com/jondreich/CreatePneumatics/issues/99\nDone";
        if (!"https://github.com/jondreich/CreatePneumatics/issues/99"
                .equals(BugReportCli.extractIssueUrl(issueOutput)))
            helper.fail("Failed to parse issue URL from output");

        String body = BugReportCli.buildIssueBody("", "https://example.invalid/shot.png", null, "");
        if (!body.contains("_No description provided._") || !body.contains("https://example.invalid/shot.png")
                || !body.contains("- System information unavailable") || body.contains("Screenshot gist:"))
            helper.fail("Unexpected minimal issue body:\n" + body);
        helper.succeed();
    }
}
