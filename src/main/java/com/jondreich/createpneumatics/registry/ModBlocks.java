package com.jondreich.createpneumatics.registry;

import com.jondreich.createpneumatics.CreatePneumatics;
import com.jondreich.createpneumatics.block.PneumaticCompressorBlock;
import com.jondreich.createpneumatics.block.PneumaticGaugeBlock;
import com.jondreich.createpneumatics.block.PneumaticStationBlock;
import com.jondreich.createpneumatics.block.PneumaticTerminalBlock;
import com.jondreich.createpneumatics.block.PressurizedFluidPipeBlock;
import com.simibubi.create.foundation.data.SharedProperties;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class ModBlocks {
    public static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(CreatePneumatics.MODID);

    // Same base properties as Create's copper pipes, recoloured for brass on maps.
    private static BlockBehaviour.Properties brassPipe() {
        return BlockBehaviour.Properties.ofFullCopy(SharedProperties.copperMetal())
                .mapColor(MapColor.TERRACOTTA_YELLOW);
    }

    private static BlockBehaviour.Properties brassMachine() {
        // noOcclusion keeps neighbouring floor faces rendered under inset machine models, avoiding
        // sky-coloured holes in the ground around them.
        return BlockBehaviour.Properties.ofFullCopy(SharedProperties.copperMetal())
                .mapColor(MapColor.TERRACOTTA_YELLOW)
                .noOcclusion()
                .forceSolidOn();
    }

    public static final DeferredBlock<PressurizedFluidPipeBlock> PRESSURIZED_FLUID_PIPE =
            BLOCKS.register("pressurized_fluid_pipe", () -> new PressurizedFluidPipeBlock(brassPipe().noOcclusion()));

    public static final DeferredBlock<PneumaticCompressorBlock> PNEUMATIC_COMPRESSOR =
            BLOCKS.register("pneumatic_compressor", () -> new PneumaticCompressorBlock(brassMachine()));


    public static final DeferredBlock<PneumaticTerminalBlock> PNEUMATIC_TERMINAL =
            BLOCKS.register("pneumatic_terminal", () -> new PneumaticTerminalBlock(brassMachine()));

    public static final DeferredBlock<PneumaticGaugeBlock> PNEUMATIC_GAUGE =
            BLOCKS.register("pneumatic_gauge", () -> new PneumaticGaugeBlock(brassMachine()));

    public static final DeferredBlock<PneumaticStationBlock> PNEUMATIC_STATION =
            BLOCKS.register("pneumatic_station", () -> new PneumaticStationBlock(brassMachine()));

    private ModBlocks() {}

    public static void register(IEventBus modEventBus) {
        BLOCKS.register(modEventBus);
    }
}
