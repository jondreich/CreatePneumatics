package com.jondreich.createpneumatics.client;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;

/** Brief modal shown while {@code gh auth status} runs asynchronously. */
public class BugReportCheckScreen extends Screen {
    private final Screen parent;

    public BugReportCheckScreen(Screen parent) {
        super(Component.translatable("create_pneumatics.bug_report.title"));
        this.parent = parent;
    }

    @Override
    protected void init() {
        addRenderableWidget(Button.builder(CommonComponents.GUI_CANCEL, button -> onClose())
                .bounds((width - 120) / 2, height / 2 + 32, 120, 20)
                .build());
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.render(graphics, mouseX, mouseY, partialTick);
        graphics.drawCenteredString(font, title, width / 2, height / 2 - 34, 0xFFFFFF);
        graphics.drawCenteredString(font, Component.translatable("create_pneumatics.bug_report.checking"),
                width / 2, height / 2 - 14, 0xA0A0A0);
    }

    @Override
    public void onClose() {
        minecraft.setScreen(parent);
    }
}
