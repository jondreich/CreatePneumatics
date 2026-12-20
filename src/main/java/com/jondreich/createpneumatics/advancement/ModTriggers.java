package com.jondreich.createpneumatics.advancement;

import com.jondreich.createpneumatics.CreatePneumatics;
import com.jondreich.createpneumatics.pneumatic.PneumaticConstants;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.advancements.CriterionTrigger;
import net.minecraft.advancements.critereon.ContextAwarePredicate;
import net.minecraft.advancements.critereon.EntityPredicate;
import net.minecraft.advancements.critereon.SimpleCriterionTrigger;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.RegisterEvent;

import java.util.Optional;

/** Advancement triggers for actually operating a pneumatic tube run. */
public final class ModTriggers {
    private ModTriggers() {}

    /** How close a player must be to the source terminal when a package launches. */
    private static final double TRIGGER_RADIUS = 64.0;

    public static final SimpleTrigger PACKAGE_SENT = new SimpleTrigger("package_sent");
    public static final SimpleTrigger MAX_SPEED = new SimpleTrigger("max_speed");

    public static void register(IEventBus modEventBus) {
        modEventBus.addListener(ModTriggers::onRegister);
    }

    private static void onRegister(RegisterEvent event) {
        if (event.getRegistry() == BuiltInRegistries.TRIGGER_TYPES) {
            register(PACKAGE_SENT);
            register(MAX_SPEED);
        }
    }

    private static void register(SimpleTrigger trigger) {
        Registry.register(BuiltInRegistries.TRIGGER_TYPES, trigger.getId(), trigger);
    }

    /**
     * Awards nearby players when a package launches. The parent package-sent trigger fires first so a
     * maximum-speed launch can complete both the parent and the child goal in one event.
     */
    public static void onPackageLaunched(ServerLevel level, BlockPos source, double speedBlocksPerSecond) {
        if (level == null) return;
        Vec3 center = Vec3.atCenterOf(source);
        double radiusSqr = TRIGGER_RADIUS * TRIGGER_RADIUS;
        for (ServerPlayer player : level.players()) {
            if (player.distanceToSqr(center) > radiusSqr) continue;
            PACKAGE_SENT.trigger(player);
            if (speedBlocksPerSecond >= PneumaticConstants.MAX_CARRIER_SPEED - 1.0e-6) {
                MAX_SPEED.trigger(player);
            }
        }
    }

    /** Always-true trigger with an optional player predicate, matching Create's builtin triggers. */
    public static class SimpleTrigger extends SimpleCriterionTrigger<SimpleTrigger.Instance> {
        private final ResourceLocation id;

        public SimpleTrigger(String path) {
            this.id = ResourceLocation.fromNamespaceAndPath(CreatePneumatics.MODID, path);
        }

        public ResourceLocation getId() {
            return id;
        }

        public void trigger(ServerPlayer player) {
            trigger(player, instance -> true);
        }

        @Override
        public Codec<Instance> codec() {
            return Instance.CODEC;
        }

        public record Instance(Optional<ContextAwarePredicate> player)
                implements SimpleCriterionTrigger.SimpleInstance {
            public static final Codec<Instance> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                    EntityPredicate.ADVANCEMENT_CODEC.optionalFieldOf("player").forGetter(Instance::player)
            ).apply(instance, Instance::new));
        }
    }
}
