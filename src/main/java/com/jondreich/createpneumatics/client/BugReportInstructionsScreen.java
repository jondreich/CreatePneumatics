package com.jondreich.createpneumatics.client;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;

import java.util.List;

/** Explains how to install or log in to the GitHub CLI ({@code gh}), with Retry and guide buttons. */
public class BugReportInstructionsScreen extends Screen {
    private final Screen parent;
    private final BugReportCli.AuthResult auth;
    private final String guideUri;

    public BugReportInstructionsScreen(Screen parent, BugReportCli.AuthResult auth, String guideUri) {
        super(Component.translatable(titleKey(auth.state())));
        this.parent = parent;
        this.auth = auth;
        this.guideUri = guideUri;
    }

    private static String titleKey(BugReportCli.AuthState state) {
        return switch (state) {
            case MISSING -> "create_pneumatics.bug_report.missing_title";
            case OUTDATED -> "create_pneumatics.bug_report.outdated_title";
            case ERROR -> "create_pneumatics.bug_report.error_title";
            default -> "create_pneumatics.bug_report.not_logged_in_title";
        };
    }

    private static String messageKey(BugReportCli.AuthState state) {
        return switch (state) {
            case MISSING -> "create_pneumatics.bug_report.missing_message";
            case OUTDATED -> "create_pneumatics.bug_report.outdated_message";
            case ERROR -> "create_pneumatics.bug_report.error_message";
            default -> "create_pneumatics.bug_report.not_logged_in_message";
        };
    }

    @Override
    protected void init() {
        int buttonWidth = Math.min(132, Math.max(80, (width - 28) / 3));
        int gap = 4;
        int total = buttonWidth * 3 + gap * 2;
        int x = (width - total) / 2;
        int y = height - 44;
        addRenderableWidget(Button.builder(Component.translatable("create_pneumatics.bug_report.retry"),
                button -> BugReportClient.startCheck(parent)).bounds(x, y, buttonWidth, 20).build());
        String openKey = switch (auth.state()) {
            case MISSING -> "create_pneumatics.bug_report.open_install";
            case OUTDATED -> "create_pneumatics.bug_report.open_releases";
            default -> "create_pneumatics.bug_report.open_guide";
        };
        addRenderableWidget(Button.builder(Component.translatable(openKey),
                button -> BugReportClient.openUri(guideUri)).bounds(x + buttonWidth + gap, y, buttonWidth, 20).build());
        addRenderableWidget(Button.builder(Component.translatable("create_pneumatics.bug_report.back"),
                button -> onClose()).bounds(x + (buttonWidth + gap) * 2, y, buttonWidth, 20).build());
    }

    private Component message() {
        if (auth.state() == BugReportCli.AuthState.ERROR) {
            String detail = auth.detail() == null ? "" : auth.detail().strip();
            if (detail.length() > 240) detail = detail.substring(0, 240) + "…";
            return Component.translatable(messageKey(auth.state()), detail);
        }
        return Component.translatable(messageKey(auth.state()));
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.render(graphics, mouseX, mouseY, partialTick);
        graphics.drawCenteredString(font, title, width / 2, Math.max(18, height / 2 - 100), 0xFFFFFF);
        int wrapWidth = Math.min(350, width - 40);
        int y = Math.max(42, height / 2 - 80);
        List<FormattedCharSequence> lines = font.split(message(), wrapWidth);
        for (FormattedCharSequence line : lines) {
            graphics.drawCenteredString(font, line, width / 2, y, 0xE0E0E0);
            y += 10;
        }
    }

    @Override
    public void onClose() {
        minecraft.setScreen(parent);
    }
}
