package com.jondreich.createpneumatics.gametest;

import com.jondreich.createpneumatics.CreatePneumatics;
import com.simibubi.create.AllBlocks;
import com.simibubi.create.AllItems;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * Server-side smoke tests proving that Create is loaded and its blocks/items are registered.
 * Templates live at data/create_pneumatics/structure/&lt;name&gt;.nbt.
 */
@GameTestHolder(CreatePneumatics.MODID)
@PrefixGameTestTemplate(false)
public class CreatePneumaticsGameTests {
    private static final ResourceLocation CREATE_SHAFT = ResourceLocation.fromNamespaceAndPath("create", "shaft");
    private static final ResourceLocation CREATE_ANDESITE_ALLOY = ResourceLocation.fromNamespaceAndPath("create", "andesite_alloy");

    @GameTest(template = "empty")
    public static void createCogwheelCanBePlaced(GameTestHelper helper) {
        Block cogwheel = AllBlocks.COGWHEEL.get();
        BlockPos target = new BlockPos(1, 1, 1);

        helper.setBlock(target, cogwheel);
        helper.assertBlockPresent(cogwheel, target);
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void createRegistryEntriesArePresent(GameTestHelper helper) {
        Block shaft = AllBlocks.SHAFT.get();
        Item andesiteAlloy = AllItems.ANDESITE_ALLOY.get();

        ResourceLocation shaftId = BuiltInRegistries.BLOCK.getKey(shaft);
        if (!CREATE_SHAFT.equals(shaftId)) {
            helper.fail("Expected Create shaft block at " + CREATE_SHAFT + ", got " + shaftId);
            return;
        }

        ResourceLocation alloyId = BuiltInRegistries.ITEM.getKey(andesiteAlloy);
        if (!CREATE_ANDESITE_ALLOY.equals(alloyId)) {
            helper.fail("Expected Create andesite alloy item at " + CREATE_ANDESITE_ALLOY + ", got " + alloyId);
            return;
        }

        helper.succeed();
    }
}
