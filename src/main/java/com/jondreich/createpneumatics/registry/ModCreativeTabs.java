package com.jondreich.createpneumatics.registry;

import com.jondreich.createpneumatics.CreatePneumatics;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.CreativeModeTab;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class ModCreativeTabs {
    public static final DeferredRegister<CreativeModeTab> TABS =
            DeferredRegister.create(Registries.CREATIVE_MODE_TAB, CreatePneumatics.MODID);

    public static final DeferredHolder<CreativeModeTab, CreativeModeTab> MAIN = TABS.register("main", () ->
            CreativeModeTab.builder()
                    .title(Component.translatable("itemGroup." + CreatePneumatics.MODID))
                    .icon(() -> ModItems.PRESSURIZED_FLUID_PIPE.get().getDefaultInstance())
                    .displayItems((params, output) -> {
                        output.accept(ModItems.PRESSURIZED_FLUID_PIPE.get());
                        output.accept(ModItems.PNEUMATIC_COMPRESSOR.get());
                        output.accept(ModItems.PNEUMATIC_FUNNEL.get());
                        output.accept(ModItems.PNEUMATIC_TERMINAL.get());
                        output.accept(ModItems.PNEUMATIC_GAUGE.get());
                        output.accept(ModItems.PNEUMATIC_CARRIER.get());
                    })
                    .build());

    private ModCreativeTabs() {}

    public static void register(IEventBus modEventBus) {
        TABS.register(modEventBus);
    }
}
