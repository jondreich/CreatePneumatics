package com.jondreich.createpneumatics.gametest;

import com.jondreich.createpneumatics.CreatePneumatics;
import com.jondreich.createpneumatics.block.PneumaticCompressorBlock;
import com.jondreich.createpneumatics.block.PneumaticTerminalBlock;
import com.jondreich.createpneumatics.block.entity.PneumaticTerminalBlockEntity;
import com.jondreich.createpneumatics.pneumatic.PneumaticMath;
import com.jondreich.createpneumatics.pneumatic.PneumaticNetwork;
import com.jondreich.createpneumatics.pneumatic.PneumaticNetworkData;
import com.jondreich.createpneumatics.registry.ModBlocks;
import com.simibubi.create.AllBlocks;
import com.simibubi.create.AllItems;
import com.simibubi.create.content.logistics.box.PackageItem;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.items.IItemHandler;

import java.util.List;

@GameTestHolder(CreatePneumatics.MODID)
@PrefixGameTestTemplate(false)
public class PneumaticSystemGameTests {

    /**
     * Terminal A -> pipe run fed by a motor-driven compressor -> Terminal B -> adjacent chest.
     * End-to-end: kinetic pressure generation, routing, package travel, terminal delivery.
     */
    @GameTest(template = "empty_7x3x3", timeoutTicks = 400)
    public static void terminalsExchangeItemsUsingCompressorPressure(GameTestHelper helper) {
        BlockPos motor = new BlockPos(0, 1, 1);
        BlockPos cog = new BlockPos(1, 1, 1);
        BlockPos compressor = new BlockPos(2, 1, 1);
        BlockPos pipe1 = new BlockPos(3, 1, 1);
        BlockPos pipe2 = new BlockPos(4, 1, 1);
        BlockPos pipe3 = new BlockPos(5, 1, 1);
        BlockPos terminalA = new BlockPos(4, 1, 0);
        BlockPos terminalB = new BlockPos(6, 1, 1);
        BlockPos destChest = new BlockPos(6, 1, 2);

        helper.setBlock(motor, AllBlocks.CREATIVE_MOTOR.get().defaultBlockState()
                .setValue(BlockStateProperties.FACING, Direction.EAST));
        helper.setBlock(cog, AllBlocks.COGWHEEL.get().defaultBlockState()
                .setValue(RotatedPillarBlock.AXIS, Direction.Axis.X));
        helper.setBlock(compressor, ModBlocks.PNEUMATIC_COMPRESSOR.get().defaultBlockState()
                .setValue(PneumaticCompressorBlock.HORIZONTAL_FACING, Direction.EAST));
        helper.setBlock(pipe1, ModBlocks.PRESSURIZED_FLUID_PIPE.get().defaultBlockState().setValue(net.minecraft.world.level.block.RotatedPillarBlock.AXIS, Direction.Axis.X));
        helper.setBlock(pipe2, ModBlocks.PRESSURIZED_FLUID_PIPE.get().defaultBlockState().setValue(net.minecraft.world.level.block.RotatedPillarBlock.AXIS, Direction.Axis.X));
        helper.setBlock(pipe3, ModBlocks.PRESSURIZED_FLUID_PIPE.get().defaultBlockState().setValue(net.minecraft.world.level.block.RotatedPillarBlock.AXIS, Direction.Axis.X));
        helper.setBlock(terminalA, ModBlocks.PNEUMATIC_TERMINAL.get().defaultBlockState()
                .setValue(PneumaticTerminalBlock.FACING, Direction.SOUTH));
        helper.setBlock(terminalB, ModBlocks.PNEUMATIC_TERMINAL.get().defaultBlockState()
                .setValue(PneumaticTerminalBlock.FACING, Direction.WEST));
        helper.setBlock(destChest, Blocks.CHEST);

        PneumaticTerminalBlockEntity beA = helper.getBlockEntity(terminalA);
        PneumaticTerminalBlockEntity beB = helper.getBlockEntity(terminalB);
        ItemStack box = PackageItem.containing(List.of(new ItemStack(Items.IRON_INGOT, 2)));
        PackageItem.addAddress(box, "iron");
        beA.getItemHandler(null).setStackInSlot(0, box);

        helper.succeedWhen(() -> {
            if (!beA.getItemHandler(null).getStackInSlot(0).isEmpty())
                helper.fail("Terminal A still holds its package", terminalA);
            ChestBlockEntity destBe = helper.getBlockEntity(destChest);
            if (destBe == null) helper.fail("Destination chest missing", destChest);
            if (countPackageAddress(destBe, "iron") < 1)
                helper.fail("Destination chest has not received the iron-addressed package yet", destChest);
            ItemStack delivered = findPackage(destBe, "iron");
            if (countPackageContents(delivered, Items.IRON_INGOT) != 2)
                helper.fail("Delivered package does not contain the 2 iron ingots", destChest);
            if (countPackages(beB.getItemHandler(null)) != 0)
                helper.fail("Terminal B should deliver packages to its adjacent chest instead of buffering them", terminalB);
        });
    }

    private static ItemStack findPackage(ChestBlockEntity chest, String address) {
        for (int slot = 0; slot < chest.getContainerSize(); slot++) {
            ItemStack stack = chest.getItem(slot);
            if (PackageItem.isPackage(stack) && address.equals(PackageItem.getAddress(stack))) return stack;
        }
        return ItemStack.EMPTY;
    }

    private static int countPackages(ChestBlockEntity chest) {
        int count = 0;
        for (int slot = 0; slot < chest.getContainerSize(); slot++) {
            ItemStack stack = chest.getItem(slot);
            if (PackageItem.isPackage(stack)) count += stack.getCount();
        }
        return count;
    }

    private static int countPackages(IItemHandler handler) {
        int count = 0;
        for (int slot = 0; slot < handler.getSlots(); slot++) {
            ItemStack stack = handler.getStackInSlot(slot);
            if (PackageItem.isPackage(stack)) count += stack.getCount();
        }
        return count;
    }

    private static int countPackageAddress(ChestBlockEntity chest, String address) {
        int count = 0;
        for (int slot = 0; slot < chest.getContainerSize(); slot++) {
            ItemStack stack = chest.getItem(slot);
            if (PackageItem.isPackage(stack) && address.equals(PackageItem.getAddress(stack)))
                count += stack.getCount();
        }
        return count;
    }

    private static int countPackageContents(ItemStack box, Item item) {
        if (!PackageItem.isPackage(box)) return 0;
        return countItem(PackageItem.getContents(box), item);
    }

    private static int countItem(IItemHandler handler, Item item) {
        int count = 0;
        for (int slot = 0; slot < handler.getSlots(); slot++) {
            ItemStack stack = handler.getStackInSlot(slot);
            if (stack.is(item)) count += stack.getCount();
        }
        return count;
    }
}
