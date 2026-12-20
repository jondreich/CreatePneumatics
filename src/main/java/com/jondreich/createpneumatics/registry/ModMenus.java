package com.jondreich.createpneumatics.registry;

import com.jondreich.createpneumatics.CreatePneumatics;
import com.jondreich.createpneumatics.menu.PneumaticTerminalMenu;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.inventory.MenuType;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.extensions.IMenuTypeExtension;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class ModMenus {
    public static final DeferredRegister<MenuType<?>> MENUS =
            DeferredRegister.create(Registries.MENU, CreatePneumatics.MODID);

    public static final DeferredHolder<MenuType<?>, MenuType<PneumaticTerminalMenu>> PNEUMATIC_TERMINAL =
            MENUS.register("pneumatic_terminal",
                    () -> IMenuTypeExtension.create(PneumaticTerminalMenu::new));

    private ModMenus() {}

    public static void register(IEventBus modEventBus) {
        MENUS.register(modEventBus);
    }
}
