package com.jondreich.createpneumatics.registry;

import com.jondreich.createpneumatics.CreatePneumatics;
import net.minecraft.world.item.BlockItem;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class ModItems {
    public static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(CreatePneumatics.MODID);

    // The glass variant has no item of its own: like Create's, it is made by wrenching and drops the regular pipe.
    public static final DeferredItem<BlockItem> PRESSURIZED_FLUID_PIPE =
            ITEMS.registerSimpleBlockItem(ModBlocks.PRESSURIZED_FLUID_PIPE);

    private ModItems() {}

    public static void register(IEventBus modEventBus) {
        ITEMS.register(modEventBus);
    }
}
