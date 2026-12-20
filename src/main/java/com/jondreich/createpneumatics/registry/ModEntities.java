package com.jondreich.createpneumatics.registry;

import com.jondreich.createpneumatics.CreatePneumatics;
import com.jondreich.createpneumatics.entity.PneumaticPackageEntity;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class ModEntities {
    public static final DeferredRegister<EntityType<?>> ENTITY_TYPES =
            DeferredRegister.create(Registries.ENTITY_TYPE, CreatePneumatics.MODID);

    public static final DeferredHolder<EntityType<?>, EntityType<PneumaticPackageEntity>> PNEUMATIC_PACKAGE =
            ENTITY_TYPES.register("pneumatic_package", () -> EntityType.Builder
                    .<PneumaticPackageEntity>of(PneumaticPackageEntity::new, MobCategory.MISC)
                    .sized(0.5f, 0.5f)
                    .clientTrackingRange(10)
                    .updateInterval(2)
                    .setShouldReceiveVelocityUpdates(true)
                    .build(CreatePneumatics.MODID + ":pneumatic_package"));

    private ModEntities() {}

    public static void register(IEventBus modEventBus) {
        ENTITY_TYPES.register(modEventBus);
    }
}
