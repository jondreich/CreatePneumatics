package com.jondreich.createpneumatics.registry;

import com.jondreich.createpneumatics.CreatePneumatics;
import com.jondreich.createpneumatics.block.entity.PneumaticCompressorBlockEntity;
import com.jondreich.createpneumatics.block.entity.PneumaticFunnelBlockEntity;
import com.jondreich.createpneumatics.block.entity.PneumaticGaugeBlockEntity;
import com.jondreich.createpneumatics.block.entity.PneumaticTerminalBlockEntity;
import com.jondreich.createpneumatics.pneumatic.PneumaticConstants;
import com.simibubi.create.api.stress.BlockStressValues;
import com.simibubi.create.content.fluids.pipes.FluidPipeBlockEntity;
import com.simibubi.create.content.fluids.pipes.StraightPipeBlockEntity;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;
import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent;

/**
 * Our pipes reuse Create's block entity classes, but need their own types: Create's types only accept
 * Create's own blocks as valid.
 */
public final class ModBlockEntities {
    public static final DeferredRegister<BlockEntityType<?>> BLOCK_ENTITY_TYPES =
            DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, CreatePneumatics.MODID);

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<FluidPipeBlockEntity>> PRESSURIZED_FLUID_PIPE =
            BLOCK_ENTITY_TYPES.register("pressurized_fluid_pipe", () -> BlockEntityType.Builder.of(
                    (pos, state) -> new FluidPipeBlockEntity(ModBlockEntities.PRESSURIZED_FLUID_PIPE.get(), pos, state),
                    ModBlocks.PRESSURIZED_FLUID_PIPE.get()).build(null));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<StraightPipeBlockEntity>> PRESSURIZED_GLASS_FLUID_PIPE =
            BLOCK_ENTITY_TYPES.register("pressurized_glass_fluid_pipe", () -> BlockEntityType.Builder.of(
                    (pos, state) -> new StraightPipeBlockEntity(ModBlockEntities.PRESSURIZED_GLASS_FLUID_PIPE.get(), pos, state),
                    ModBlocks.PRESSURIZED_GLASS_FLUID_PIPE.get()).build(null));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<PneumaticCompressorBlockEntity>> PNEUMATIC_COMPRESSOR =
            BLOCK_ENTITY_TYPES.register("pneumatic_compressor", () -> BlockEntityType.Builder.of(
                    (pos, state) -> new PneumaticCompressorBlockEntity(ModBlockEntities.PNEUMATIC_COMPRESSOR.get(), pos, state),
                    ModBlocks.PNEUMATIC_COMPRESSOR.get()).build(null));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<PneumaticFunnelBlockEntity>> PNEUMATIC_FUNNEL =
            BLOCK_ENTITY_TYPES.register("pneumatic_funnel", () -> BlockEntityType.Builder.of(
                    (pos, state) -> new PneumaticFunnelBlockEntity(ModBlockEntities.PNEUMATIC_FUNNEL.get(), pos, state),
                    ModBlocks.PNEUMATIC_FUNNEL.get()).build(null));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<PneumaticTerminalBlockEntity>> PNEUMATIC_TERMINAL =
            BLOCK_ENTITY_TYPES.register("pneumatic_terminal", () -> BlockEntityType.Builder.of(
                    (pos, state) -> new PneumaticTerminalBlockEntity(ModBlockEntities.PNEUMATIC_TERMINAL.get(), pos, state),
                    ModBlocks.PNEUMATIC_TERMINAL.get()).build(null));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<PneumaticGaugeBlockEntity>> PNEUMATIC_GAUGE =
            BLOCK_ENTITY_TYPES.register("pneumatic_gauge", () -> BlockEntityType.Builder.of(
                    (pos, state) -> new PneumaticGaugeBlockEntity(ModBlockEntities.PNEUMATIC_GAUGE.get(), pos, state),
                    ModBlocks.PNEUMATIC_GAUGE.get()).build(null));

    private ModBlockEntities() {}

    public static void register(IEventBus modEventBus) {
        BLOCK_ENTITY_TYPES.register(modEventBus);
        modEventBus.addListener(ModBlockEntities::registerCapabilities);
        modEventBus.addListener(ModBlockEntities::commonSetup);
    }

    public static void registerCapabilities(RegisterCapabilitiesEvent event) {
        event.registerBlockEntity(Capabilities.ItemHandler.BLOCK, PNEUMATIC_TERMINAL.get(),
                (be, side) -> be.getItemHandler(side));
    }

    public static void commonSetup(FMLCommonSetupEvent event) {
        event.enqueueWork(() -> BlockStressValues.IMPACTS.register(
                ModBlocks.PNEUMATIC_COMPRESSOR.get(),
                () -> (double) PneumaticConstants.COMPRESSOR_STRESS_IMPACT));
    }
}
