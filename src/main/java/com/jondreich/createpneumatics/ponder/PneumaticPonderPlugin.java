package com.jondreich.createpneumatics.ponder;

import com.jondreich.createpneumatics.CreatePneumatics;
import net.createmod.ponder.api.registration.PonderPlugin;
import net.createmod.ponder.api.registration.PonderSceneRegistrationHelper;
import net.createmod.ponder.api.registration.PonderTagRegistrationHelper;
import net.minecraft.resources.ResourceLocation;

/** Client-side Ponder plugin registering the pneumatic tutorial scenes and category tag. */
public class PneumaticPonderPlugin implements PonderPlugin {
    @Override
    public String getModId() {
        return CreatePneumatics.MODID;
    }

    @Override
    public void registerScenes(PonderSceneRegistrationHelper<ResourceLocation> helper) {
        PneumaticPonderScenes.register(helper);
    }

    @Override
    public void registerTags(PonderTagRegistrationHelper<ResourceLocation> helper) {
        PneumaticPonderTags.register(helper);
    }
}
