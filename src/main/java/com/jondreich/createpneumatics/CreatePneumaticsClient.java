package com.jondreich.createpneumatics;

import com.jondreich.createpneumatics.client.BrassPipeAttachmentModel;
import com.jondreich.createpneumatics.client.BugReportClient;
import com.jondreich.createpneumatics.client.PneumaticGaugeRenderer;
import com.jondreich.createpneumatics.client.PneumaticPackageRenderer;
import com.jondreich.createpneumatics.client.PneumaticStationRenderer;
import com.jondreich.createpneumatics.client.PneumaticCompressorClient;
import com.jondreich.createpneumatics.client.PneumaticTerminalClient;
import com.jondreich.createpneumatics.ponder.PneumaticPonderPlugin;
import com.jondreich.createpneumatics.registry.ModBlockEntities;
import com.jondreich.createpneumatics.registry.ModBlocks;
import com.jondreich.createpneumatics.registry.ModEntities;
import com.simibubi.create.content.fluids.pipes.TransparentStraightPipeRenderer;
import net.createmod.ponder.foundation.PonderIndex;
import net.minecraft.client.renderer.block.BlockModelShaper;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.ModelEvent;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;

import java.util.Map;

// This class will not load on dedicated servers. Accessing client side code from here is safe.
@Mod(value = CreatePneumatics.MODID, dist = Dist.CLIENT)
public class CreatePneumaticsClient {
    public CreatePneumaticsClient(IEventBus modEventBus, ModContainer container) {
        BrassPipeAttachmentModel.initPartials();
        PneumaticGaugeRenderer.initPartials();
        PneumaticStationRenderer.initPartials();
        modEventBus.addListener(CreatePneumaticsClient::wrapPipeModels);
        modEventBus.addListener(CreatePneumaticsClient::registerRenderers);
        modEventBus.addListener(CreatePneumaticsClient::clientInit);
        PneumaticCompressorClient.register(modEventBus);
        PneumaticTerminalClient.register(modEventBus);
        BugReportClient.register();
    }

    /** Registers the client-only Ponder plugin before Ponder builds its index. */
    private static void clientInit(FMLClientSetupEvent event) {
        PonderIndex.addPlugin(new PneumaticPonderPlugin());
    }

    /** Draws rims, connectors and brackets on our pipes, as Create does for its own via PipeAttachmentModel. */
    private static void wrapPipeModels(ModelEvent.ModifyBakingResult event) {
        Map<ModelResourceLocation, BakedModel> models = event.getModels();
        wrap(models, ModBlocks.PRESSURIZED_FLUID_PIPE.get(), false);
    }

    private static void wrap(Map<ModelResourceLocation, BakedModel> models, Block block, boolean ao) {
        for (BlockState state : block.getStateDefinition().getPossibleStates())
            models.computeIfPresent(BlockModelShaper.stateToModelLocation(state),
                    (location, model) -> new BrassPipeAttachmentModel(model, ao));
    }

    /** Renders the fluid inside the pipe, the gauge dials, the station doors and filters, and travelling packages. */
    private static void registerRenderers(EntityRenderersEvent.RegisterRenderers event) {
        event.registerBlockEntityRenderer(ModBlockEntities.PRESSURIZED_FLUID_PIPE.get(), TransparentStraightPipeRenderer::new);
        event.registerBlockEntityRenderer(ModBlockEntities.PNEUMATIC_GAUGE.get(), PneumaticGaugeRenderer::new);
        event.registerBlockEntityRenderer(ModBlockEntities.PNEUMATIC_STATION.get(), PneumaticStationRenderer::new);
        event.registerEntityRenderer(ModEntities.PNEUMATIC_PACKAGE.get(), PneumaticPackageRenderer::new);
    }
}
