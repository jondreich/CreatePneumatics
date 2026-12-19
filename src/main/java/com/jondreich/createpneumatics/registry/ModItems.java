package com.jondreich.createpneumatics.registry;

import com.jondreich.createpneumatics.CreatePneumatics;
import com.jondreich.createpneumatics.item.PneumaticCarrierItem;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class ModItems {
    public static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(CreatePneumatics.MODID);

    // The glass variant has no item of its own: like Create's, it is made by wrenching and drops the regular pipe.
    public static final DeferredItem<BlockItem> PRESSURIZED_FLUID_PIPE =
            ITEMS.registerSimpleBlockItem(ModBlocks.PRESSURIZED_FLUID_PIPE);

    public static final DeferredItem<BlockItem> PNEUMATIC_COMPRESSOR =
            ITEMS.registerSimpleBlockItem(ModBlocks.PNEUMATIC_COMPRESSOR);

    public static final DeferredItem<BlockItem> PNEUMATIC_FUNNEL =
            ITEMS.registerSimpleBlockItem(ModBlocks.PNEUMATIC_FUNNEL);

    public static final DeferredItem<BlockItem> PNEUMATIC_TERMINAL =
            ITEMS.registerSimpleBlockItem(ModBlocks.PNEUMATIC_TERMINAL);

    public static final DeferredItem<BlockItem> PNEUMATIC_GAUGE =
            ITEMS.registerSimpleBlockItem(ModBlocks.PNEUMATIC_GAUGE);

    public static final DeferredItem<Item> PNEUMATIC_CARRIER =
            ITEMS.register("pneumatic_carrier", () -> new PneumaticCarrierItem(new Item.Properties()));

    private ModItems() {}

    public static void register(IEventBus modEventBus) {
        ITEMS.register(modEventBus);
    }
}
