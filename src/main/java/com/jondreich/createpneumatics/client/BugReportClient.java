package com.jondreich.createpneumatics.client;

import com.jondreich.createpneumatics.CreatePneumatics;
import net.minecraft.SharedConstants;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.ScreenEvent;
import net.neoforged.neoforge.common.NeoForge;
import org.lwjgl.opengl.GL11;

import java.io.File;
import java.util.List;
import java.util.concurrent.CompletableFuture;

/** Client controller for the pause-menu Report a Bug flow. */
public final class BugReportClient {
    private BugReportClient() {}

    private static final String LOGIN_GUIDE = "https://cli.github.com/manual/gh_auth_login";
    private static final String INSTALL_GUIDE = "https://cli.github.com/";
    private static final String RELEASES_GUIDE = "https://github.com/cli/cli/releases/latest";

    private static int captureTicks;
    private static Screen captureParent;
    private static boolean capturePreviousHideGui;

    public static void register() {
        NeoForge.EVENT_BUS.addListener(BugReportClient::onScreenInit);
        NeoForge.EVENT_BUS.addListener(BugReportClient::onClientTick);
    }

    /** Adds the Report a Bug button below the vanilla pause-menu column. */
    private static void onScreenInit(ScreenEvent.Init.Post event) {
        if (!(event.getScreen() instanceof PauseScreen pause)) return;
        if (!pause.showsPauseMenu()) return;

        int maxBottom = 0;
        for (var listener : event.getListenersList()) {
            if (listener instanceof AbstractWidget widget && widget.visible) {
                maxBottom = Math.max(maxBottom, widget.getY() + widget.getHeight());
            }
        }
        int buttonWidth = Math.min(204, Math.max(120, pause.width - 20));
        int x = (pause.width - buttonWidth) / 2;
        int y = Math.min(maxBottom + 6, Math.max(8, pause.height - 24));
        Button button = Button.builder(
                        Component.translatable("create_pneumatics.button.report_bug"),
                        b -> startCheck(pause))
                .bounds(x, y, buttonWidth, 20)
                .tooltip(Tooltip.create(Component.translatable("create_pneumatics.button.report_bug.tooltip")))
                .build();
        event.addListener(button);
    }

    public static void startCheck(Screen parent) {
        Minecraft mc = Minecraft.getInstance();
        BugReportCheckScreen checkScreen = new BugReportCheckScreen(parent);
        mc.setScreen(checkScreen);
        CompletableFuture.supplyAsync(() -> BugReportCli.checkGh(BugReportCli::runSystem), Util.ioPool())
                .exceptionally(error -> new BugReportCli.AuthResult(BugReportCli.AuthState.ERROR,
                        error.getMessage() == null ? error.toString() : error.getMessage()))
                .thenAccept(auth -> mc.execute(() -> {
                    if (mc.screen != checkScreen) return;
                    if (auth.ready()) {
                        beginCapture(parent);
                    } else {
                        String uri = switch (auth.state()) {
                            case MISSING -> INSTALL_GUIDE;
                            case OUTDATED -> RELEASES_GUIDE;
                            default -> LOGIN_GUIDE;
                        };
                        openUri(uri);
                        mc.setScreen(new BugReportInstructionsScreen(parent, auth, uri));
                    }
                }));
    }

    private static void beginCapture(Screen parent) {
        Minecraft mc = Minecraft.getInstance();
        captureParent = parent;
        capturePreviousHideGui = mc.options.hideGui;
        mc.options.hideGui = true;
        mc.setScreen(null);
        captureTicks = 3;
    }

    private static void onClientTick(ClientTickEvent.Post event) {
        if (captureTicks <= 0) return;
        if (--captureTicks > 0) return;

        Minecraft mc = Minecraft.getInstance();
        Screen parent = captureParent;
        boolean previousHideGui = capturePreviousHideGui;
        captureParent = null;
        if (mc.level == null || mc.screen != null) {
            mc.options.hideGui = previousHideGui;
            return;
        }

        String fileName = "bug-report-" + Util.getFilenameFormattedDateTime() + ".png";
        File screenshot = new File(new File(mc.gameDirectory, "screenshots"), fileName);
        Screenshot.grab(mc.gameDirectory, fileName, mc.getMainRenderTarget(), message -> mc.execute(() -> {
            if (mc.screen != null) return;
            mc.setScreen(new BugReportFormScreen(parent, screenshot, collectSystemInfo()));
        }));
        // The framebuffer read is synchronous on the render thread; restore HUD immediately.
        mc.options.hideGui = previousHideGui;
    }

    public static void submitAsync(Screen formScreen, Screen parent, File screenshot, String title,
                                   String details, String systemInfo) {
        Minecraft mc = Minecraft.getInstance();
        CompletableFuture.supplyAsync(() -> BugReportCli.submit(
                        screenshot != null && screenshot.isFile() ? screenshot.toPath() : null,
                        title, details, systemInfo, BugReportCli::runSystem), Util.ioPool())
                .exceptionally(error -> new BugReportCli.SubmitResult(false, null,
                        error.getMessage() == null ? error.toString() : error.getMessage()))
                .thenAccept(result -> mc.execute(() -> {
                    if (mc.screen != formScreen) return;
                    mc.setScreen(new BugReportResultScreen(parent, result));
                }));
    }

    public static void openUri(String uri) {
        try {
            Util.getPlatform().openUri(uri);
        } catch (Exception e) {
            CreatePneumatics.LOGGER.warn("Could not open {}", uri, e);
        }
    }

    private static String collectSystemInfo() {
        Minecraft mc = Minecraft.getInstance();
        StringBuilder info = new StringBuilder();
        info.append("- Mod: Create Pneumatics ").append(modVersion(CreatePneumatics.MODID)).append('\n');
        info.append("- Minecraft: ").append(SharedConstants.getCurrentVersion().getName()).append('\n');
        info.append("- NeoForge: ").append(modVersion("neoforge")).append('\n');
        info.append("- Create: ").append(modVersion("create")).append('\n');
        info.append("- Java: ").append(System.getProperty("java.version"))
                .append(" (").append(System.getProperty("java.vendor")).append(")\n");
        info.append("- OS: ").append(System.getProperty("os.name")).append(' ')
                .append(System.getProperty("os.version")).append(" (")
                .append(System.getProperty("os.arch")).append(")\n");
        if (mc != null) {
            info.append("- Window: ").append(mc.getWindow().getWidth()).append('x')
                    .append(mc.getWindow().getHeight()).append('\n');
        }
        try {
            String renderer = GL11.glGetString(GL11.GL_RENDERER);
            String version = GL11.glGetString(GL11.GL_VERSION);
            if (renderer != null) {
                info.append("- GPU: ").append(renderer)
                        .append(" (OpenGL ").append(version == null ? "?" : version).append(")\n");
            }
        } catch (Throwable ignored) {}
        return info.toString().strip();
    }

    private static String modVersion(String modId) {
        return ModList.get().getModContainerById(modId)
                .map(container -> container.getModInfo().getVersion().toString())
                .orElse("not installed");
    }
}
