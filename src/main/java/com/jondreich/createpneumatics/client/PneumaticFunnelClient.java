package com.jondreich.createpneumatics.client;

import com.jondreich.createpneumatics.block.entity.PneumaticFunnelBlockEntity;
import com.jondreich.createpneumatics.registry.ModBlockEntities;
import com.simibubi.create.foundation.blockEntity.renderer.SmartBlockEntityRenderer;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;

/** Client-side registrations for the Pneumatic Funnel (filter slot rendering). */
public final class PneumaticFunnelClient {
    private PneumaticFunnelClient() {}

    public static void register(IEventBus modEventBus) {
        modEventBus.addListener(PneumaticFunnelClient::registerRenderers);
    }

    private static void registerRenderers(EntityRenderersEvent.RegisterRenderers event) {
        event.registerBlockEntityRenderer(ModBlockEntities.PNEUMATIC_FUNNEL.get(),
                context -> new SmartBlockEntityRenderer<PneumaticFunnelBlockEntity>(context));
    }
}
