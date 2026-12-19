package com.jondreich.createpneumatics.registry;

import com.jondreich.createpneumatics.CreatePneumatics;
import com.simibubi.create.content.fluids.pipes.StraightPipeBlockEntity;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

/**
 * Our pipe reuses Create's straight pipe block entity class, but needs its own type: Create's types only
 * accept Create's own blocks as valid.
 */
public final class ModBlockEntities {
    public static final DeferredRegister<BlockEntityType<?>> BLOCK_ENTITY_TYPES =
            DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, CreatePneumatics.MODID);

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<StraightPipeBlockEntity>> PRESSURIZED_FLUID_PIPE =
            BLOCK_ENTITY_TYPES.register("pressurized_fluid_pipe", () -> BlockEntityType.Builder.of(
                    (pos, state) -> new StraightPipeBlockEntity(ModBlockEntities.PRESSURIZED_FLUID_PIPE.get(), pos, state),
                    ModBlocks.PRESSURIZED_FLUID_PIPE.get()).build(null));

    private ModBlockEntities() {}

    public static void register(IEventBus modEventBus) {
        BLOCK_ENTITY_TYPES.register(modEventBus);
    }
}
