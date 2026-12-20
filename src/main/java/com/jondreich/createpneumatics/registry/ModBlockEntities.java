package com.jondreich.createpneumatics.registry;

import com.jondreich.createpneumatics.CreatePneumatics;
import com.jondreich.createpneumatics.block.entity.PneumaticCompressorBlockEntity;
import com.jondreich.createpneumatics.block.entity.PneumaticGaugeBlockEntity;
import com.jondreich.createpneumatics.block.entity.PneumaticStationBlockEntity;
import com.jondreich.createpneumatics.block.entity.PneumaticTerminalBlockEntity;
import com.jondreich.createpneumatics.pneumatic.PneumaticConstants;
import com.simibubi.create.api.stress.BlockStressValues;
import com.simibubi.create.content.fluids.pipes.StraightPipeBlockEntity;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;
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

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<PneumaticCompressorBlockEntity>> PNEUMATIC_COMPRESSOR =
            BLOCK_ENTITY_TYPES.register("pneumatic_compressor", () -> BlockEntityType.Builder.of(
                    (pos, state) -> new PneumaticCompressorBlockEntity(ModBlockEntities.PNEUMATIC_COMPRESSOR.get(), pos, state),
                    ModBlocks.PNEUMATIC_COMPRESSOR.get()).build(null));


    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<PneumaticTerminalBlockEntity>> PNEUMATIC_TERMINAL =
            BLOCK_ENTITY_TYPES.register("pneumatic_terminal", () -> BlockEntityType.Builder.of(
                    (pos, state) -> new PneumaticTerminalBlockEntity(ModBlockEntities.PNEUMATIC_TERMINAL.get(), pos, state),
                    ModBlocks.PNEUMATIC_TERMINAL.get()).build(null));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<PneumaticGaugeBlockEntity>> PNEUMATIC_GAUGE =
            BLOCK_ENTITY_TYPES.register("pneumatic_gauge", () -> BlockEntityType.Builder.of(
                    (pos, state) -> new PneumaticGaugeBlockEntity(ModBlockEntities.PNEUMATIC_GAUGE.get(), pos, state),
                    ModBlocks.PNEUMATIC_GAUGE.get()).build(null));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<PneumaticStationBlockEntity>> PNEUMATIC_STATION =
            BLOCK_ENTITY_TYPES.register("pneumatic_station", () -> BlockEntityType.Builder.of(
                    (pos, state) -> new PneumaticStationBlockEntity(ModBlockEntities.PNEUMATIC_STATION.get(), pos, state),
                    ModBlocks.PNEUMATIC_STATION.get()).build(null));

    private ModBlockEntities() {}

    public static void register(IEventBus modEventBus) {
        BLOCK_ENTITY_TYPES.register(modEventBus);
        modEventBus.addListener(ModBlockEntities::registerCapabilities);
        modEventBus.addListener(ModBlockEntities::commonSetup);
    }

    public static void registerCapabilities(RegisterCapabilitiesEvent event) {
        // Sideless lookups get nothing: Create's Packager picks its inventory with one when placed, and must
        // not mistake the terminal for it. Funnels, chutes and the terminals themselves always ask with a side.
        event.registerBlockEntity(Capabilities.ItemHandler.BLOCK, PNEUMATIC_TERMINAL.get(),
                (be, side) -> side == null ? null : be.getItemHandler(side));
    }

    public static void commonSetup(FMLCommonSetupEvent event) {
        event.enqueueWork(() -> BlockStressValues.IMPACTS.register(
                ModBlocks.PNEUMATIC_COMPRESSOR.get(),
                () -> (double) PneumaticConstants.COMPRESSOR_STRESS_IMPACT));
    }
}
