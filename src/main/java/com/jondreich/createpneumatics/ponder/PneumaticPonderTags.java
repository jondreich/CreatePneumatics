package com.jondreich.createpneumatics.ponder;

import com.jondreich.createpneumatics.CreatePneumatics;
import com.jondreich.createpneumatics.registry.ModBlocks;
import net.createmod.ponder.api.registration.PonderTagRegistrationHelper;
import net.minecraft.resources.ResourceLocation;

/** Ponder index category listing every pneumatic block together. */
public final class PneumaticPonderTags {
    private PneumaticPonderTags() {}

    public static final ResourceLocation PNEUMATICS =
            ResourceLocation.fromNamespaceAndPath(CreatePneumatics.MODID, "pneumatics");

    public static void register(PonderTagRegistrationHelper<ResourceLocation> helper) {
        helper.registerTag("pneumatics")
                .addToIndex()
                .item(ModBlocks.PNEUMATIC_COMPRESSOR.get())
                .title("Pneumatics")
                .description("Compressing air and sending packages through pressurized pipes")
                .register();

        helper.addToTag(PNEUMATICS)
                .add(ModBlocks.PNEUMATIC_COMPRESSOR.getId())
                .add(ModBlocks.PRESSURIZED_FLUID_PIPE.getId())
                .add(ModBlocks.PNEUMATIC_TERMINAL.getId())
                .add(ModBlocks.PNEUMATIC_GAUGE.getId())
                .add(ModBlocks.PNEUMATIC_STATION.getId());
    }
}
