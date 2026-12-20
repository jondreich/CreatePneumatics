package com.jondreich.createpneumatics.client;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.MultiLineEditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;

import java.io.File;
import java.util.List;

/** Report form shown after the screenshot is captured: title, description and submit/cancel. */
public class BugReportFormScreen extends Screen {
    private final Screen parent;
    private final File screenshot;
    private final String systemInfo;
    private EditBox titleBox;
    private MultiLineEditBox detailsBox;
    private Button submitButton;
    private Button cancelButton;
    private boolean submitting;
    private String status = "";
    private boolean statusError;
    private int top;

    public BugReportFormScreen(Screen parent, File screenshot, String systemInfo) {
        super(Component.translatable("create_pneumatics.bug_report.title"));
        this.parent = parent;
        this.screenshot = screenshot;
        this.systemInfo = systemInfo;
    }

    @Override
    protected void init() {
        int formWidth = Math.min(360, width - 30);
        int x = (width - formWidth) / 2;
        top = Math.max(30, (height - 190) / 2);

        titleBox = new EditBox(font, x, top + 12, formWidth, 20,
                Component.translatable("create_pneumatics.bug_report.field_title"));
        titleBox.setMaxLength(120);
        titleBox.setHint(Component.translatable("create_pneumatics.bug_report.title_hint"));
        addRenderableWidget(titleBox);

        detailsBox = new MultiLineEditBox(font, x, top + 54, formWidth, 64,
                Component.translatable("create_pneumatics.bug_report.details_hint"),
                Component.translatable("create_pneumatics.bug_report.field_details"));
        detailsBox.setCharacterLimit(2000);
        addRenderableWidget(detailsBox);

        int half = (formWidth - 4) / 2;
        submitButton = Button.builder(Component.translatable("create_pneumatics.bug_report.submit"), button -> trySubmit())
                .bounds(x, top + 164, half, 20).build();
        cancelButton = Button.builder(Component.translatable("create_pneumatics.bug_report.cancel"), button -> onClose())
                .bounds(x + half + 4, top + 164, half, 20).build();
        addRenderableWidget(submitButton);
        addRenderableWidget(cancelButton);
        setInitialFocus(titleBox);
    }

    private void trySubmit() {
        if (submitting) return;
        String title = titleBox.getValue().trim();
        String details = detailsBox.getValue().trim();
        if (title.isEmpty()) {
            status = Component.translatable("create_pneumatics.bug_report.need_title").getString();
            statusError = true;
            setInitialFocus(titleBox);
            return;
        }
        if (details.isEmpty()) {
            status = Component.translatable("create_pneumatics.bug_report.need_details").getString();
            statusError = true;
            setInitialFocus(detailsBox);
            return;
        }
        submitting = true;
        status = Component.translatable("create_pneumatics.bug_report.submitting").getString();
        statusError = false;
        submitButton.active = false;
        cancelButton.active = false;
        BugReportClient.submitAsync(this, parent, screenshot, title, details, systemInfo);
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.render(graphics, mouseX, mouseY, partialTick);
        int formWidth = Math.min(360, width - 30);
        int x = (width - formWidth) / 2;
        graphics.drawCenteredString(font, title, width / 2, 12, 0xFFFFFF);
        graphics.drawString(font, Component.translatable("create_pneumatics.bug_report.field_title"), x, top, 0xA0A0A0);
        graphics.drawString(font, Component.translatable("create_pneumatics.bug_report.field_details"), x, top + 42, 0xA0A0A0);

        boolean attached = screenshot != null && screenshot.isFile();
        Component shotLine = Component.translatable(attached
                ? "create_pneumatics.bug_report.screenshot_attached"
                : "create_pneumatics.bug_report.screenshot_missing",
                attached ? screenshot.getName() : "");
        graphics.drawString(font, shotLine, x, top + 126, attached ? 0xA0A0A0 : 0xFFB060);

        if (!status.isEmpty()) {
            int color = statusError ? 0xFF5555 : 0xA0A0A0;
            int y = top + 140;
            for (FormattedCharSequence line : font.split(Component.literal(status), formWidth)) {
                graphics.drawString(font, line, x, y, color);
                y += 10;
            }
        }
    }

    @Override
    public void onClose() {
        if (submitting) return;
        minecraft.setScreen(parent);
    }
}
