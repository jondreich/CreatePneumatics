package com.jondreich.createpneumatics.client;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;

/** Shows the result of submitting the bug report, with a browser link on success. */
public class BugReportResultScreen extends Screen {
    private final Screen parent;
    private final BugReportCli.SubmitResult result;

    public BugReportResultScreen(Screen parent, BugReportCli.SubmitResult result) {
        super(Component.translatable(result.success()
                ? "create_pneumatics.bug_report.result_success_title"
                : "create_pneumatics.bug_report.result_failure_title"));
        this.parent = parent;
        this.result = result;
    }

    @Override
    protected void init() {
        int y = height - 44;
        boolean hasUrl = result.success() && result.issueUrl() != null && result.issueUrl().startsWith("http");
        if (hasUrl) {
            int widthEach = Math.min(160, (width - 28) / 2);
            int gap = 4;
            int x = (width - (widthEach * 2 + gap)) / 2;
            addRenderableWidget(Button.builder(Component.translatable("create_pneumatics.bug_report.open_issue"),
                    button -> BugReportClient.openUri(result.issueUrl())).bounds(x, y, widthEach, 20).build());
            addRenderableWidget(Button.builder(Component.translatable("create_pneumatics.bug_report.close"),
                    button -> onClose()).bounds(x + widthEach + gap, y, widthEach, 20).build());
        } else {
            addRenderableWidget(Button.builder(Component.translatable("create_pneumatics.bug_report.close"),
                    button -> onClose()).bounds((width - 140) / 2, y, 140, 20).build());
        }
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.render(graphics, mouseX, mouseY, partialTick);
        graphics.drawCenteredString(font, title, width / 2, Math.max(18, height / 2 - 100),
                result.success() ? 0x80FF80 : 0xFF7777);
        int wrapWidth = Math.min(350, width - 40);
        int y = Math.max(44, height / 2 - 78);
        String text;
        if (result.success()) {
            text = Component.translatable("create_pneumatics.bug_report.result_success_message").getString();
            if (result.issueUrl() != null && !result.issueUrl().isBlank()) {
                text += "\n" + result.issueUrl();
            }
        } else {
            String reason = result.error() == null ? "Unknown error" : result.error();
            if (reason.length() > 500) reason = reason.substring(0, 500) + "…";
            text = Component.translatable("create_pneumatics.bug_report.result_failure_message").getString()
                    + "\n" + reason;
        }
        for (FormattedCharSequence line : font.split(Component.literal(text), wrapWidth)) {
            graphics.drawCenteredString(font, line, width / 2, y, 0xE0E0E0);
            y += 10;
        }
    }

    @Override
    public void onClose() {
        minecraft.setScreen(parent);
    }
}
