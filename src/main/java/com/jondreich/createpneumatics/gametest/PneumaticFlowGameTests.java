package com.jondreich.createpneumatics.gametest;

import com.jondreich.createpneumatics.CreatePneumatics;
import com.jondreich.createpneumatics.block.PneumaticTerminalBlock;
import com.jondreich.createpneumatics.block.entity.PneumaticCompressorBlockEntity.Flow;
import com.jondreich.createpneumatics.block.entity.PneumaticTerminalBlockEntity;
import com.jondreich.createpneumatics.pneumatic.PneumaticMath;
import com.jondreich.createpneumatics.pneumatic.PneumaticNetwork;
import com.jondreich.createpneumatics.pneumatic.PneumaticNetworkData;
import com.jondreich.createpneumatics.registry.ModBlocks;
import com.simibubi.create.content.logistics.box.PackageItem;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;

/**
 * One-way travel: a terminal whose compressor turns at positive RPM pushes (sends, never receives), one at
 * negative RPM sucks (receives, never sends), and one without a compressor only takes part as the other end.
 */
@GameTestHolder(CreatePneumatics.MODID)
@PrefixGameTestTemplate(false)
public class PneumaticFlowGameTests {
    private static final BlockPos TERMINAL_A = new BlockPos(1, 1, 1);
    private static final BlockPos TERMINAL_B = new BlockPos(5, 1, 1);
    private static final BlockPos CHEST_A = new BlockPos(1, 1, 2);
    private static final BlockPos CHEST_B = new BlockPos(5, 1, 2);

    @GameTest(template = "empty")
    public static void flowRules(GameTestHelper helper) {
        Flow push = new Flow(true, false);
        Flow suck = new Flow(false, true);
        Flow both = new Flow(true, true);
        Flow passive = Flow.PASSIVE;
        check(helper, Flow.allows(push, passive), "pusher -> passive should be allowed");
        check(helper, Flow.allows(push, suck), "pusher -> sucker should be allowed");
        check(helper, Flow.allows(passive, suck), "passive -> sucker should be allowed");
        check(helper, !Flow.allows(passive, push), "passive -> pusher should be refused");
        check(helper, !Flow.allows(suck, passive), "sucker -> passive should be refused");
        check(helper, !Flow.allows(passive, passive), "passive -> passive should be refused");
        check(helper, !Flow.allows(push, push), "pusher -> pusher should be refused");
        check(helper, Flow.allows(both, both), "two-way terminals should exchange both ways");
        helper.succeed();
    }

    /** A pushing terminal sends to a passive one; the passive one cannot send back. */
    @GameTest(template = "empty_7x3x3", timeoutTicks = 200)
    public static void pushingTerminalSendsOnly(GameTestHelper helper) {
        PneumaticTerminalBlockEntity[] terminals = run(helper);
        CompressorRigs.onTop(helper, TERMINAL_A, 64, false);
        terminals[0].getItemHandler(null).setStackInSlot(0, box("toB"));
        terminals[1].getItemHandler(null).setStackInSlot(0, box("toA"));

        helper.runAfterDelay(120, () -> {
            if (count(helper, CHEST_B, "toB") != 1)
                helper.fail("The pushed package did not reach the passive terminal's chest", CHEST_B);
            if (terminals[1].getItemHandler(null).getStackInSlot(0).isEmpty())
                helper.fail("The passive terminal sent a package against the flow", TERMINAL_B);
            if (count(helper, CHEST_A, "toA") != 0)
                helper.fail("A package reached the pushing terminal", CHEST_A);
            helper.succeed();
        });
    }

    /** A sucking terminal pulls from a passive one and does not send its own packages. */
    @GameTest(template = "empty_7x3x3", timeoutTicks = 200)
    public static void suckingTerminalReceivesOnly(GameTestHelper helper) {
        PneumaticTerminalBlockEntity[] terminals = run(helper);
        CompressorRigs.onTop(helper, TERMINAL_A, -64, false);
        terminals[0].getItemHandler(null).setStackInSlot(0, box("toB"));
        terminals[1].getItemHandler(null).setStackInSlot(0, box("toA"));

        helper.runAfterDelay(120, () -> {
            if (count(helper, CHEST_A, "toA") != 1)
                helper.fail("The sucking terminal did not receive the passive terminal's package", CHEST_A);
            if (terminals[0].getItemHandler(null).getStackInSlot(0).isEmpty())
                helper.fail("The sucking terminal sent a package", TERMINAL_A);
            if (count(helper, CHEST_B, "toB") != 0)
                helper.fail("A package left the sucking terminal", CHEST_B);
            helper.succeed();
        });
    }

    /** Without a compressor neither terminal has a flow, so nothing moves even with a full run. */
    @GameTest(template = "empty_7x3x3", timeoutTicks = 120)
    public static void passiveTerminalsDoNotExchange(GameTestHelper helper) {
        PneumaticTerminalBlockEntity[] terminals = run(helper);
        terminals[0].getItemHandler(null).setStackInSlot(0, box("toB"));

        helper.runAfterDelay(60, () -> {
            if (terminals[0].getItemHandler(null).getStackInSlot(0).isEmpty())
                helper.fail("A passive terminal sent to another passive terminal", TERMINAL_A);
            helper.succeed();
        });
    }

    /** Terminal A (pipe east) and B (pipe west) on a full 3-pipe run, each with a chest to the south. */
    private static PneumaticTerminalBlockEntity[] run(GameTestHelper helper) {
        helper.setBlock(TERMINAL_A, ModBlocks.PNEUMATIC_TERMINAL.get().defaultBlockState()
                .setValue(PneumaticTerminalBlock.FACING, Direction.EAST)
                .setValue(PneumaticTerminalBlock.FRONT, Direction.NORTH));
        for (int x = 2; x <= 4; x++) helper.setBlock(new BlockPos(x, 1, 1), PneumaticCompressorGameTests.xPipe());
        helper.setBlock(TERMINAL_B, ModBlocks.PNEUMATIC_TERMINAL.get().defaultBlockState()
                .setValue(PneumaticTerminalBlock.FACING, Direction.WEST)
                .setValue(PneumaticTerminalBlock.FRONT, Direction.NORTH));
        helper.setBlock(CHEST_A, Blocks.CHEST);
        helper.setBlock(CHEST_B, Blocks.CHEST);

        ServerLevel level = helper.getLevel();
        PneumaticNetwork.Network network = PneumaticNetwork.scan(level, helper.absolutePos(new BlockPos(2, 1, 1)));
        if (network == null) helper.fail("Run was not found");
        PneumaticNetworkData.get(level).setAir(network, PneumaticMath.capacity(network.pipeCount()));
        return new PneumaticTerminalBlockEntity[] {helper.getBlockEntity(TERMINAL_A), helper.getBlockEntity(TERMINAL_B)};
    }

    private static ItemStack box(String address) {
        ItemStack box = PackageItem.containing(List.of(new ItemStack(Items.IRON_INGOT, 1)));
        PackageItem.addAddress(box, address);
        return box;
    }

    private static int count(GameTestHelper helper, BlockPos chestPos, String address) {
        ChestBlockEntity chest = helper.getBlockEntity(chestPos);
        int count = 0;
        for (int slot = 0; slot < chest.getContainerSize(); slot++) {
            ItemStack stack = chest.getItem(slot);
            if (PackageItem.isPackage(stack) && address.equals(PackageItem.getAddress(stack))) count += stack.getCount();
        }
        return count;
    }

    private static void check(GameTestHelper helper, boolean condition, String message) {
        if (!condition) helper.fail(message);
    }
}
