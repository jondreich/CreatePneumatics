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
    public static void checkGhClassifiesAuthAndAttachSupport(GameTestHelper helper) {
        List<List<String>> calls = new ArrayList<>();
        BugReportCli.AuthResult ready = BugReportCli.checkGh((cmd, timeout) -> {
            calls.add(List.copyOf(cmd));
            if (cmd.equals(List.of("gh", "auth", "status")))
                return new BugReportCli.ProcessResult(0, "Logged in to github.com account test", false, null);
            if (cmd.equals(List.of("gh", "issue", "create", "--help")))
                return new BugReportCli.ProcessResult(0, "FLAGS\n      --attach file   Attach an image", false, null);
            return new BugReportCli.ProcessResult(1, "unexpected " + cmd, false, null);
        });
        if (ready.state() != BugReportCli.AuthState.READY) helper.fail("Expected READY, got " + ready);
        if (calls.size() != 2) helper.fail("Expected auth + help checks, got " + calls);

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

        BugReportCli.AuthResult outdated = BugReportCli.checkGh((cmd, timeout) -> {
            if (cmd.get(1).equals("auth"))
                return new BugReportCli.ProcessResult(0, "Logged in", false, null);
            return new BugReportCli.ProcessResult(0, "FLAGS\n      --title string   Title", false, null);
        });
        if (outdated.state() != BugReportCli.AuthState.OUTDATED)
            helper.fail("Logged-in gh without --attach should be OUTDATED, got " + outdated);
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void submitAttachesScreenshotThenCreatesIssue(GameTestHelper helper) {
        Path dir = null;
        Path screenshot = null;
        try {
            dir = Files.createTempDirectory("create-pneumatics-test-");
            screenshot = dir.resolve("bug-report-test.png");
            Files.writeString(screenshot, "fake-png-data", StandardCharsets.UTF_8);
            Path shot = screenshot;
            List<List<String>> calls = new ArrayList<>();
            List<String> bodies = new ArrayList<>();
            List<String> bodyPaths = new ArrayList<>();
            BugReportCli.ProcessRunner runner = (command, timeout) -> {
                calls.add(List.copyOf(command));
                if (command.size() >= 2 && command.get(0).equals("gh") && command.get(1).equals("issue")) {
                    int bodyIndex = command.indexOf("--body-file");
                    int attachIndex = command.indexOf("--attach");
                    if (bodyIndex < 0 || bodyIndex + 1 >= command.size())
                        helper.fail("Issue command missing --body-file: " + command);
                    if (attachIndex < 0 || attachIndex + 1 >= command.size())
                        helper.fail("Issue command missing --attach: " + command);
                    String expectedAttach = shot.toAbsolutePath() + "#Bug report screenshot";
                    if (!command.get(attachIndex + 1).equals(expectedAttach))
                        helper.fail("Attach arg " + command.get(attachIndex + 1) + " != " + expectedAttach);
                    Path bodyPath = Path.of(command.get(bodyIndex + 1));
                    bodyPaths.add(bodyPath.toString());
                    try {
                        bodies.add(Files.readString(bodyPath, StandardCharsets.UTF_8));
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
            if (calls.size() != 1) helper.fail("Expected a single gh issue create call, got " + calls);
            List<String> issue = calls.get(0);
            if (!issue.subList(0, 5).equals(List.of("gh", "issue", "create", "--repo", BugReportCli.REPOSITORY))
                    || !issue.contains("--title") || !issue.get(issue.indexOf("--title") + 1).equals("Crash when placing"))
                helper.fail("Unexpected issue command: " + issue);
            if (bodies.size() != 1) helper.fail("Expected one issue body file, got " + bodies);
            String body = bodies.get(0);
            if (!body.contains("It crashed") || !body.contains("Details here"))
                helper.fail("Body missing description:\n" + body);
            if (!body.contains("![Bug report screenshot](./bug-report-test.png)"))
                helper.fail("Body missing relative screenshot reference:\n" + body);
            if (!body.contains("### System Information") || !body.contains("- Mod: Create Pneumatics 0.1.0"))
                helper.fail("Body missing system info:\n" + body);
            if (bodyPaths.size() != 1 || !Path.of(bodyPaths.get(0)).getParent().equals(dir))
                helper.fail("Body file should be written beside the screenshot so --attach rewrites the relative reference");
            if (Files.exists(Path.of(bodyPaths.get(0))))
                helper.fail("Temporary body file should be deleted after submission");
            helper.succeed();
        } catch (IOException e) {
            helper.fail("Test IO failure: " + e);
        } finally {
            if (screenshot != null) {
                try {
                    Files.deleteIfExists(screenshot);
                } catch (IOException ignored) {}
            }
            if (dir != null) {
                try {
                    Files.deleteIfExists(dir);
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
            return new BugReportCli.ProcessResult(1, "unexpected " + command, false, null);
        };
        BugReportCli.SubmitResult noShot = BugReportCli.submit(null, "No shot", "Description", "- OS: test", okRunner);
        if (!noShot.success()) helper.fail("No-screenshot report should still submit, got " + noShot);
        if (calls.size() != 1 || calls.get(0).contains("--attach"))
            helper.fail("No-screenshot report should not pass --attach: " + calls);
        if (bodies.size() != 1 || !bodies.get(0).contains("_No screenshot was attached._"))
            helper.fail("Body should note the missing screenshot: " + bodies);

        Path shot = null;
        try {
            shot = Files.createTempFile("create-pneumatics-test-fail-", ".png");
            List<List<String>> failureCalls = new ArrayList<>();
            BugReportCli.ProcessRunner issueFail = (command, timeout) -> {
                failureCalls.add(List.copyOf(command));
                return new BugReportCli.ProcessResult(1, "HTTP 403: Resource not accessible by integration", false, null);
            };
            BugReportCli.SubmitResult failed = BugReportCli.submit(shot, "Title", "Desc", "Info", issueFail);
            if (failed.success()) helper.fail("Issue creation failure should fail the submission");
            if (failed.error() == null || !failed.error().contains("gh issue create"))
                helper.fail("Failure should mention gh issue create: " + failed.error());
            if (failureCalls.size() != 1)
                helper.fail("Expected one failed issue command, got " + failureCalls);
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

        String issueOutput = "Creating issue\nhttps://github.com/jondreich/CreatePneumatics/issues/99\nDone";
        if (!"https://github.com/jondreich/CreatePneumatics/issues/99"
                .equals(BugReportCli.extractIssueUrl(issueOutput)))
            helper.fail("Failed to parse issue URL from output");
        if (BugReportCli.extractIssueUrl("no url here") != null)
            helper.fail("Non-matching output should yield null issue URL");

        String body = BugReportCli.buildIssueBody("", "./shot.png", "");
        if (!body.contains("_No description provided._") || !body.contains("![Bug report screenshot](./shot.png)")
                || !body.contains("- System information unavailable"))
            helper.fail("Unexpected minimal issue body:\n" + body);
        String noShotBody = BugReportCli.buildIssueBody("Details", null, "- OS: test");
        if (!noShotBody.contains("_No screenshot was attached._") || !noShotBody.contains("- OS: test"))
            helper.fail("Unexpected no-screenshot body:\n" + noShotBody);
        helper.succeed();
    }
}
