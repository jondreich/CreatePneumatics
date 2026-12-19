package com.jondreich.createpneumatics.gametest;

import com.jondreich.createpneumatics.CreatePneumatics;
import com.jondreich.createpneumatics.block.PneumaticCompressorBlock;
import com.jondreich.createpneumatics.block.PneumaticFunnelBlock;
import com.jondreich.createpneumatics.block.PneumaticTerminalBlock;
import com.jondreich.createpneumatics.block.entity.PneumaticFunnelBlockEntity;
import com.jondreich.createpneumatics.block.entity.PneumaticTerminalBlockEntity;
import com.jondreich.createpneumatics.pneumatic.PneumaticMath;
import com.jondreich.createpneumatics.pneumatic.PneumaticNetwork;
import com.jondreich.createpneumatics.pneumatic.PneumaticNetworkData;
import com.jondreich.createpneumatics.registry.ModBlocks;
import com.simibubi.create.AllBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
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

@GameTestHolder(CreatePneumatics.MODID)
@PrefixGameTestTemplate(false)
public class PneumaticSystemGameTests {

    /**
     * Chest -> EXTRACT funnel (iron filter) -> brass pipes -> INSERT funnel -> chest.
     * Iron ingots travel; filtered-out gold stays behind; pressure is spent from the run.
     */
    @GameTest(template = "empty_7x3x3", timeoutTicks = 400)
    public static void funnelFiltersAndMovesItemsThroughTubes(GameTestHelper helper) {
        BlockPos sourceChest = new BlockPos(0, 1, 1);
        BlockPos extractFunnel = new BlockPos(1, 1, 1);
        BlockPos pipe1 = new BlockPos(2, 1, 1);
        BlockPos pipe2 = new BlockPos(3, 1, 1);
        BlockPos pipe3 = new BlockPos(4, 1, 1);
        BlockPos insertFunnel = new BlockPos(5, 1, 1);
        BlockPos destChest = new BlockPos(6, 1, 1);

        helper.setBlock(sourceChest, Blocks.CHEST);
        helper.setBlock(extractFunnel, ModBlocks.PNEUMATIC_FUNNEL.get().defaultBlockState()
                .setValue(PneumaticFunnelBlock.FACING, Direction.EAST)
                .setValue(PneumaticFunnelBlock.MODE, PneumaticFunnelBlock.Mode.EXTRACT));
        helper.setBlock(pipe1, ModBlocks.PRESSURIZED_FLUID_PIPE.get().getAxisState(Direction.Axis.X));
        helper.setBlock(pipe2, ModBlocks.PRESSURIZED_FLUID_PIPE.get().getAxisState(Direction.Axis.X));
        helper.setBlock(pipe3, ModBlocks.PRESSURIZED_FLUID_PIPE.get().getAxisState(Direction.Axis.X));
        helper.setBlock(insertFunnel, ModBlocks.PNEUMATIC_FUNNEL.get().defaultBlockState()
                .setValue(PneumaticFunnelBlock.FACING, Direction.WEST)
                .setValue(PneumaticFunnelBlock.MODE, PneumaticFunnelBlock.Mode.INSERT));
        helper.setBlock(destChest, Blocks.CHEST);

        ServerLevel level = helper.getLevel();
        ChestBlockEntity source = helper.getBlockEntity(sourceChest);
        source.setItem(0, new ItemStack(Items.IRON_INGOT, 2));
        source.setItem(1, new ItemStack(Items.GOLD_INGOT, 2));

        PneumaticFunnelBlockEntity extractBe = helper.getBlockEntity(extractFunnel);
        extractBe.getFiltering().setFilter(new ItemStack(Items.IRON_INGOT));

        PneumaticNetwork.Network network = PneumaticNetwork.scan(level, helper.absolutePos(pipe1));
        if (network == null || network.pipeCount() != 3) helper.fail("Expected a 3-pipe run", pipe1);
        PneumaticNetworkData data = PneumaticNetworkData.get(level);
        data.setAir(network, PneumaticMath.capacity(network.pipeCount()));

        helper.succeedWhen(() -> {
            IItemHandler dest = level.getCapability(Capabilities.ItemHandler.BLOCK, helper.absolutePos(destChest), null);
            if (dest == null) helper.fail("Destination chest has no item handler", destChest);
            int iron = countItem(dest, Items.IRON_INGOT);
            if (iron < 2) helper.fail("Expected 2 iron ingots in destination chest, got " + iron, destChest);
            if (countItem(dest, Items.GOLD_INGOT) != 0) helper.fail("Filtered gold ingot reached destination", destChest);
            if (countItem(level, helper.absolutePos(sourceChest), Items.GOLD_INGOT) < 2)
                helper.fail("Gold ingot was incorrectly extracted", sourceChest);
            ChestBlockEntity destBe = helper.getBlockEntity(destChest);
            if (destBe != null && countChest(destBe, Items.IRON_INGOT) < 2)
                helper.fail("Chest contents do not match capability view", destChest);
        });
    }

    /**
     * Terminal A -> pipe run fed by a motor-driven compressor -> Terminal B.
     * End-to-end: kinetic pressure generation, routing, carrier travel, terminal arrival.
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

        helper.setBlock(motor, AllBlocks.CREATIVE_MOTOR.get().defaultBlockState()
                .setValue(BlockStateProperties.FACING, Direction.EAST));
        helper.setBlock(cog, AllBlocks.COGWHEEL.get().defaultBlockState()
                .setValue(RotatedPillarBlock.AXIS, Direction.Axis.X));
        helper.setBlock(compressor, ModBlocks.PNEUMATIC_COMPRESSOR.get().defaultBlockState()
                .setValue(PneumaticCompressorBlock.HORIZONTAL_FACING, Direction.EAST));
        helper.setBlock(pipe1, ModBlocks.PRESSURIZED_FLUID_PIPE.get().getAxisState(Direction.Axis.X));
        helper.setBlock(pipe2, ModBlocks.PRESSURIZED_FLUID_PIPE.get().getAxisState(Direction.Axis.X));
        helper.setBlock(pipe3, ModBlocks.PRESSURIZED_FLUID_PIPE.get().getAxisState(Direction.Axis.X));
        helper.setBlock(terminalA, ModBlocks.PNEUMATIC_TERMINAL.get().defaultBlockState()
                .setValue(PneumaticTerminalBlock.FACING, Direction.SOUTH));
        helper.setBlock(terminalB, ModBlocks.PNEUMATIC_TERMINAL.get().defaultBlockState()
                .setValue(PneumaticTerminalBlock.FACING, Direction.WEST));

        PneumaticTerminalBlockEntity beA = helper.getBlockEntity(terminalA);
        PneumaticTerminalBlockEntity beB = helper.getBlockEntity(terminalB);
        beA.getItemHandler(null).setStackInSlot(0, new ItemStack(Items.IRON_INGOT, 2));

        helper.succeedWhen(() -> {
            if (!beA.getItemHandler(null).getStackInSlot(0).isEmpty())
                helper.fail("Terminal A still holds its items", terminalA);
            int arrived = countHandler(beB.getItemHandler(null), Items.IRON_INGOT);
            if (arrived < 2) helper.fail("Terminal B has only " + arrived + " iron ingots so far", terminalB);
        });
    }

    private static int countItem(IItemHandler handler, net.minecraft.world.item.Item item) {
        int count = 0;
        for (int slot = 0; slot < handler.getSlots(); slot++) {
            ItemStack stack = handler.getStackInSlot(slot);
            if (stack.is(item)) count += stack.getCount();
        }
        return count;
    }

    private static int countChest(ChestBlockEntity chest, net.minecraft.world.item.Item item) {
        int count = 0;
        for (int slot = 0; slot < chest.getContainerSize(); slot++) {
            ItemStack stack = chest.getItem(slot);
            if (stack.is(item)) count += stack.getCount();
        }
        return count;
    }

    private static int countHandler(IItemHandler handler, net.minecraft.world.item.Item item) {
        return countItem(handler, item);
    }

    private static int countItem(ServerLevel level, BlockPos pos, net.minecraft.world.item.Item item) {
        if (!(level.getBlockEntity(pos) instanceof ChestBlockEntity chest)) return 0;
        return countChest(chest, item);
    }
}
