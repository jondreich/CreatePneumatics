package com.jondreich.createpneumatics.registry;

import com.jondreich.createpneumatics.CreatePneumatics;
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

    public static final DeferredBlock<PressurizedFluidPipeBlock> PRESSURIZED_FLUID_PIPE =
            BLOCKS.register("pressurized_fluid_pipe", () -> new PressurizedFluidPipeBlock(brassPipe().noOcclusion()));

    private ModBlocks() {}

    public static void register(IEventBus modEventBus) {
        BLOCKS.register(modEventBus);
    }
}
