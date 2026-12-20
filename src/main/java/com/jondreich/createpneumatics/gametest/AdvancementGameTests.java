package com.jondreich.createpneumatics.gametest;

import com.jondreich.createpneumatics.CreatePneumatics;
import com.jondreich.createpneumatics.advancement.ModTriggers;
import net.minecraft.advancements.Advancement;
import net.minecraft.advancements.AdvancementHolder;
import net.minecraft.advancements.AdvancementType;
import net.minecraft.advancements.Criterion;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.ServerAdvancementManager;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.Map;
import java.util.Optional;

/** The advancement tree loads with the expected parent chain, icons, frames and custom triggers. */
@GameTestHolder(CreatePneumatics.MODID)
@PrefixGameTestTemplate(false)
public class AdvancementGameTests {

    @GameTest(template = "empty")
    public static void advancementTreeLoadsWithCustomTriggers(GameTestHelper helper) {
        ServerAdvancementManager manager = helper.getLevel().getServer().getAdvancements();
        Map<String, String> parents = Map.of(
                "root", "",
                "terminal", "root",
                "compressor", "terminal",
                "gauge", "compressor",
                "return_to_sender", "compressor",
                "full_speed", "return_to_sender"
        );

        for (Map.Entry<String, String> entry : parents.entrySet()) {
            String name = entry.getKey();
            ResourceLocation id = ResourceLocation.fromNamespaceAndPath(CreatePneumatics.MODID, name);
            AdvancementHolder holder = manager.get(id);
            if (holder == null) {
                helper.fail("Missing advancement: " + id);
                continue;
            }
            Advancement advancement = holder.value();

            Optional<ResourceLocation> expectedParent = entry.getValue().isEmpty()
                    ? Optional.empty()
                    : Optional.of(ResourceLocation.fromNamespaceAndPath(CreatePneumatics.MODID, entry.getValue()));
            if (!advancement.parent().equals(expectedParent))
                helper.fail("Advancement " + id + " has parent " + advancement.parent() + ", expected " + expectedParent);

            var display = advancement.display();
            if (display.isEmpty()) {
                helper.fail("Advancement " + id + " has no display");
                continue;
            }
            var info = display.get();
            if (info.getIcon().isEmpty()) helper.fail("Advancement " + id + " has an empty icon");
            if (info.getTitle().getString().isBlank() || info.getDescription().getString().isBlank())
                helper.fail("Advancement " + id + " has blank title/description");
            if (name.equals("root")) {
                if (info.getBackground().isEmpty())
                    helper.fail("Root advancement needs a background");
                if (info.shouldShowToast())
                    helper.fail("Root advancement should not show a toast");
            }
            if (name.equals("full_speed") && info.getType() != AdvancementType.GOAL)
                helper.fail("full_speed should use the goal frame, got " + info.getType());

            Criterion<?> criterion = advancement.criteria().get("0");
            if (criterion == null) {
                helper.fail("Advancement " + id + " has no criterion '0'");
                continue;
            }
            ResourceLocation triggerId = BuiltInRegistries.TRIGGER_TYPES.getKey(criterion.trigger());
            String expectedTrigger = switch (name) {
                case "return_to_sender" -> "create_pneumatics:package_sent";
                case "full_speed" -> "create_pneumatics:max_speed";
                default -> "minecraft:inventory_changed";
            };
            if (triggerId == null || !triggerId.toString().equals(expectedTrigger))
                helper.fail("Advancement " + id + " uses trigger " + triggerId + ", expected " + expectedTrigger);
        }

        for (String trigger : new String[] {"package_sent", "max_speed"}) {
            ResourceLocation id = ResourceLocation.fromNamespaceAndPath(CreatePneumatics.MODID, trigger);
            if (!BuiltInRegistries.TRIGGER_TYPES.containsKey(id))
                helper.fail("Custom advancement trigger not registered: " + id);
        }

        // Safe no-op when no player is nearby (also exercised by every direct transport launch test).
        ModTriggers.onPackageLaunched(helper.getLevel(), helper.absolutePos(new BlockPos(1, 1, 1)), 16.0);
        helper.succeed();
    }
}
