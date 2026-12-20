package com.jondreich.createpneumatics;

import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.LevelTickEvent;
import net.minecraft.server.level.ServerLevel;
import com.jondreich.createpneumatics.pneumatic.PneumaticNetworkData;
import com.jondreich.createpneumatics.registry.ModBlockEntities;
import com.jondreich.createpneumatics.registry.ModEntities;
import com.jondreich.createpneumatics.registry.ModBlocks;
import com.jondreich.createpneumatics.network.PneumaticTerminalConfigurationPacket;
import com.jondreich.createpneumatics.registry.ModCreativeTabs;
import com.jondreich.createpneumatics.registry.ModMenus;
import com.jondreich.createpneumatics.registry.ModItems;
import com.mojang.logging.LogUtils;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import org.slf4j.Logger;

// The value here should match an entry in the META-INF/neoforge.mods.toml file
@Mod(CreatePneumatics.MODID)
public class CreatePneumatics {
    // Define mod id in a common place for everything to reference
    public static final String MODID = "create_pneumatics";
    // Directly reference a slf4j logger
    public static final Logger LOGGER = LogUtils.getLogger();

    // The constructor for the mod class is the first code that is run when your mod is loaded.
    // FML will recognize some parameter types like IEventBus or ModContainer and pass them in automatically.
    public CreatePneumatics(IEventBus modEventBus, ModContainer modContainer) {
        ModBlocks.register(modEventBus);
        ModBlockEntities.register(modEventBus);
        ModEntities.register(modEventBus);
        ModItems.register(modEventBus);
        ModCreativeTabs.register(modEventBus);
        ModMenus.register(modEventBus);
        modEventBus.addListener(CreatePneumatics::registerPayloads);
        NeoForge.EVENT_BUS.addListener(CreatePneumatics::bleedPressure);
        LOGGER.info("Create Pneumatics initialized");
    }

    /** Once per server level tick, runs bleed air above what their compressors hold them at. */
    private static void bleedPressure(LevelTickEvent.Post event) {
        if (event.getLevel() instanceof ServerLevel level) {
            PneumaticNetworkData.get(level).tick(level.getGameTime());
        }
    }

    private static void registerPayloads(RegisterPayloadHandlersEvent event) {
        event.registrar("1").playToServer(
                PneumaticTerminalConfigurationPacket.TYPE,
                PneumaticTerminalConfigurationPacket.STREAM_CODEC,
                PneumaticTerminalConfigurationPacket::handle);
    }
}
