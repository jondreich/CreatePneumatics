package com.robstolarz.createpneumatics;

import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;

// This class will not load on dedicated servers. Accessing client side code from here is safe.
@Mod(value = CreatePneumatics.MODID, dist = Dist.CLIENT)
public class CreatePneumaticsClient {
    public CreatePneumaticsClient(ModContainer container) {
        // Client-only setup goes here. Register a config screen with:
        // container.registerExtensionPoint(IConfigScreenFactory.class, ConfigurationScreen::new);
    }
}
