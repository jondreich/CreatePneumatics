package com.jondreich.createpneumatics.client;

import com.jondreich.createpneumatics.registry.ModBlockEntities;
import com.simibubi.create.content.kinetics.base.ShaftRenderer;
import com.simibubi.create.content.kinetics.base.ShaftVisual;
import dev.engine_room.flywheel.api.visualization.VisualizerRegistry;
import dev.engine_room.flywheel.lib.visualization.SimpleBlockEntityVisualizer;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;

/** Client-side registrations for the Pneumatic Compressor (renderer/model hooks). */
public final class PneumaticCompressorClient {
    private PneumaticCompressorClient() {}

    public static void register(IEventBus modEventBus) {
        modEventBus.addListener((EntityRenderersEvent.RegisterRenderers event) ->
                event.registerBlockEntityRenderer(ModBlockEntities.PNEUMATIC_COMPRESSOR.get(),
                        ShaftRenderer::new));

        // When Flywheel visualization is active the Renderer above is skipped, so mirror Create's
        // own kinetic block entity setup and render the rotating shaft as a Flywheel visual.
        modEventBus.addListener((FMLClientSetupEvent event) -> event.enqueueWork(() ->
                VisualizerRegistry.setVisualizer(ModBlockEntities.PNEUMATIC_COMPRESSOR.get(),
                        SimpleBlockEntityVisualizer.builder(ModBlockEntities.PNEUMATIC_COMPRESSOR.get())
                                .factory(ShaftVisual::new)
                                .skipVanillaRender(be -> true)
                                .apply())));
    }
}
