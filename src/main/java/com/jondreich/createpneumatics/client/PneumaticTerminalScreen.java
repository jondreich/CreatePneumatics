package com.jondreich.createpneumatics.client;

import com.google.common.collect.ImmutableList;
import com.jondreich.createpneumatics.CreatePneumatics;
import com.jondreich.createpneumatics.menu.PneumaticTerminalMenu;
import com.jondreich.createpneumatics.network.PneumaticTerminalConfigurationPacket;
import com.jondreich.createpneumatics.registry.ModBlocks;
import com.simibubi.create.content.trains.station.NoShadowFontWrapper;
import com.simibubi.create.foundation.gui.AllGuiTextures;
import com.simibubi.create.foundation.gui.AllIcons;
import com.simibubi.create.foundation.gui.menu.AbstractSimiContainerScreen;
import com.simibubi.create.foundation.gui.widget.IconButton;
import net.createmod.catnip.gui.element.GuiGameElement;
import net.createmod.catnip.gui.element.ScreenElement;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.renderer.Rect2i;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.Collections;
import java.util.List;
import java.util.function.Consumer;

/**
 * Brass-themed, single-door take on Create's frogport interface: editable delivery address in the
 * header, one package slot representing the teller door, and the player inventory below.
 */
public class PneumaticTerminalScreen extends AbstractSimiContainerScreen<PneumaticTerminalMenu> {
    private static final ResourceLocation SHEET =
            ResourceLocation.fromNamespaceAndPath(CreatePneumatics.MODID, "textures/gui/pneumatic_terminal.png");
    private static final int WIDTH = 220;
    private static final int HEIGHT = 82;
    private static final int HEADER_HEIGHT = 17;
    private static final int HEADER_U = 0;
    private static final int HEADER_V = 90;
    private static final int EDIT_U = 230;
    private static final int EDIT_V = 93;
    private static final int EDIT_SIZE = 13;
    private static final int BUTTON_V = 120;
    private static final int BUTTON_SIZE = 18;

    private EditBox addressBox;
    private IconButton confirmButton;
    private final ItemStack icon;
    private List<Rect2i> extraAreas = Collections.emptyList();

    public PneumaticTerminalScreen(PneumaticTerminalMenu container, Inventory inv, Component title) {
        super(container, inv, title);
        icon = new ItemStack(ModBlocks.PNEUMATIC_TERMINAL.get().asItem());
    }

    @Override
    protected void init() {
        setWindowSize(WIDTH, HEIGHT + AllGuiTextures.PLAYER_INVENTORY.getHeight());
        super.init();
        clearWidgets();

        int x = getGuiLeft();
        int y = getGuiTop();

        String initialAddress = menu.contentHolder != null ? menu.contentHolder.getAddressFilter() : "*";
        Consumer<String> onTextChanged = s -> addressBox.setX(nameBoxX(s, addressBox));
        addressBox = new EditBox(new NoShadowFontWrapper(font), x + 23, y - 11, WIDTH - 20, 10, Component.empty());
        addressBox.setBordered(false);
        addressBox.setMaxLength(25);
        addressBox.setTextColor(0x2E2114);
        addressBox.setValue(initialAddress);
        addressBox.setFocused(false);
        addressBox.mouseClicked(0, 0, 0);
        addressBox.setResponder(onTextChanged);
        addressBox.setX(nameBoxX(addressBox.getValue(), addressBox));
        addRenderableWidget(addressBox);

        confirmButton = new BrassIconButton(x + WIDTH - 33, y + HEIGHT - 24, AllIcons.I_CONFIRM);
        confirmButton.withCallback(() -> minecraft.player.closeContainer());
        confirmButton.setToolTip(Component.translatable("gui.done"));
        addRenderableWidget(confirmButton);

        containerTick();
        extraAreas = ImmutableList.of(new Rect2i(x + WIDTH, y + HEIGHT - 50, 70, 60));
    }

    private int nameBoxX(String s, EditBox box) {
        return getGuiLeft() + WIDTH / 2 - (Math.min(font.width(s), box.getWidth()) + 10) / 2;
    }

    @Override
    protected void renderBg(GuiGraphics graphics, float partialTick, int mouseX, int mouseY) {
        int x = getGuiLeft();
        int y = getGuiTop();

        graphics.blit(SHEET, x, y - HEADER_HEIGHT, HEADER_U, HEADER_V, 214, HEADER_HEIGHT);
        graphics.blit(SHEET, x, y, 0, 0, WIDTH, HEIGHT);

        String text = addressBox.getValue();
        if (!addressBox.isFocused()) {
            if (text.isEmpty()) {
                text = icon.getHoverName().getString();
            }
            graphics.drawString(font, text, nameBoxX(text, addressBox), y - 11, 0x2E2114, false);
            graphics.blit(SHEET, nameBoxX(text, addressBox) + font.width(text) + 5, y - 14,
                    EDIT_U, EDIT_V, EDIT_SIZE, EDIT_SIZE);
        }

        GuiGameElement.of(icon).<GuiGameElement.GuiRenderBuilder>at(x + WIDTH + 6, y + HEIGHT - 56, -200)
                .scale(4)
                .render(graphics);

        int invX = leftPos + 30;
        int invY = topPos + 8 + imageHeight - AllGuiTextures.PLAYER_INVENTORY.getHeight();
        renderPlayerInventory(graphics, invX, invY);

        if (addressBox.isHovered()) {
            graphics.renderComponentTooltip(font, List.of(
                    Component.translatable("create_pneumatics.gui.pneumatic_terminal.address_tooltip")
                            .withStyle(ChatFormatting.GOLD),
                    Component.translatable("create_pneumatics.gui.pneumatic_terminal.address_empty")
                            .withStyle(ChatFormatting.GRAY),
                    Component.translatable("create_pneumatics.gui.pneumatic_terminal.address_wildcard")
                            .withStyle(ChatFormatting.GRAY)
            ), mouseX, mouseY);
        }

        if (isHovering(PneumaticTerminalMenu.SLOT_X, PneumaticTerminalMenu.SLOT_Y, 16, 16, mouseX, mouseY)) {
            graphics.renderComponentTooltip(font, List.of(
                    Component.translatable("create_pneumatics.gui.pneumatic_terminal.door_slot")
                            .withStyle(ChatFormatting.GOLD),
                    Component.translatable("create_pneumatics.gui.pneumatic_terminal.door_slot_hint")
                            .withStyle(ChatFormatting.GRAY)
            ), mouseX, mouseY);
        }
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        boolean hitEnter = getFocused() instanceof EditBox
                && (keyCode == org.lwjgl.glfw.GLFW.GLFW_KEY_ENTER || keyCode == org.lwjgl.glfw.GLFW.GLFW_KEY_KP_ENTER);
        if (hitEnter && addressBox.isFocused()) {
            addressBox.setFocused(false);
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public void removed() {
        if (menu.contentHolder != null) {
            BlockPos pos = menu.contentHolder.getBlockPos();
            String address = addressBox != null ? addressBox.getValue() : menu.contentHolder.getAddressFilter();
            PacketDistributor.sendToServer(new PneumaticTerminalConfigurationPacket(pos, address));
        }
        super.removed();
    }

    @Override
    public List<Rect2i> getExtraAreas() {
        return extraAreas;
    }

    /** Confirm button using the brass button states from our GUI sheet instead of Create's blue-grey. */
    private static class BrassIconButton extends IconButton {
        BrassIconButton(int x, int y, ScreenElement icon) {
            super(x, y, BUTTON_SIZE, BUTTON_SIZE, icon);
        }

        @Override
        protected void drawBg(GuiGraphics graphics, AllGuiTextures button) {
            int v = switch (button) {
                case BUTTON_HOVER -> BUTTON_V + 18;
                case BUTTON_DOWN -> BUTTON_V + 36;
                case BUTTON_GREEN -> BUTTON_V + 54;
                case BUTTON_DISABLED -> BUTTON_V + 72;
                default -> BUTTON_V;
            };
            graphics.blit(SHEET, getX(), getY(), 0, v, BUTTON_SIZE, BUTTON_SIZE);
        }
    }
}
