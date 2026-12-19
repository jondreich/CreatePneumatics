package com.jondreich.createpneumatics.client;

import com.jondreich.createpneumatics.CreatePneumatics;
import com.jondreich.createpneumatics.registry.ModBlockEntities;
import dev.engine_room.flywheel.lib.model.baked.PartialModel;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;

/** Client-side registrations for the Pneumatic Terminal: the animated door. */
public final class PneumaticTerminalClient {
    /** The terminal's door, drawn by {@link PneumaticTerminalRenderer} so it can swing open. */
    public static final PartialModel DOOR = PartialModel.of(
            ResourceLocation.fromNamespaceAndPath(CreatePneumatics.MODID, "block/pneumatic_terminal/door"));

    private PneumaticTerminalClient() {}

    /** Call from the client mod constructor, so the door partial exists before models load. */
    public static void register(IEventBus modEventBus) {
        modEventBus.addListener((EntityRenderersEvent.RegisterRenderers event) ->
                event.registerBlockEntityRenderer(ModBlockEntities.PNEUMATIC_TERMINAL.get(),
                        PneumaticTerminalRenderer::new));
    }
}
