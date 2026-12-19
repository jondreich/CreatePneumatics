package com.jondreich.createpneumatics.gametest;

import com.jondreich.createpneumatics.CreatePneumatics;
import com.jondreich.createpneumatics.block.PneumaticTerminalBlock;
import com.jondreich.createpneumatics.pneumatic.PneumaticConstants;
import com.jondreich.createpneumatics.pneumatic.PneumaticMath;
import com.jondreich.createpneumatics.pneumatic.PneumaticNetwork;
import com.jondreich.createpneumatics.registry.ModBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.block.Block;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.Optional;

@GameTestHolder(CreatePneumatics.MODID)
@PrefixGameTestTemplate(false)
public class PneumaticCoreGameTests {

    /** Balance formulas behave as documented in PneumaticConstants. */
    @GameTest(template = "empty")
    public static void pressureMathFollowsConstants(GameTestHelper helper) {
        int pipes = 10;
        if (PneumaticMath.capacity(pipes) != 10 * PneumaticConstants.MAX_AIR_PER_PIPE)
            helper.fail("Unexpected run capacity: " + PneumaticMath.capacity(pipes));
        if (PneumaticMath.fillPerSecond(pipes, 1.0) != 40.0)
            helper.fail("Unexpected full-RPM fill rate: " + PneumaticMath.fillPerSecond(pipes, 1.0));
        if (PneumaticMath.fillPerSecond(pipes, 0.5) != 20.0)
            helper.fail("Unexpected half-RPM fill rate: " + PneumaticMath.fillPerSecond(pipes, 0.5));
        if (PneumaticMath.carrierSpeed(19.0, pipes) != 0)
            helper.fail("Pressure below minimum should not move carriers");
        if (PneumaticMath.carrierSpeed(20.0, pipes) != PneumaticConstants.MIN_CARRIER_SPEED)
            helper.fail("Minimum density should give minimum speed");
        if (PneumaticMath.carrierSpeed(100.0, pipes) != PneumaticConstants.MAX_CARRIER_SPEED)
            helper.fail("Maximum density should give maximum speed");
        if (PneumaticMath.carrierSpeed(60.0, pipes) != 5.0)
            helper.fail("6 AIR/pipe should give 5 blocks/s, got " + PneumaticMath.carrierSpeed(60.0, pipes));
        if (PneumaticMath.tripCost(10) != PneumaticConstants.AIR_COST_PER_CARRIER + 10)
            helper.fail("Unexpected trip cost: " + PneumaticMath.tripCost(10));
        helper.succeed();
    }

    /** A straight run of brass pipes is discovered as one network and routes to a terminal. */
    @GameTest(template = "empty_7x3x3")
    public static void networkFindsRunAndRouteToTerminal(GameTestHelper helper) {
        BlockPos source = new BlockPos(0, 1, 1);
        BlockPos p1 = new BlockPos(1, 1, 1);
        BlockPos p2 = new BlockPos(2, 1, 1);
        BlockPos p3 = new BlockPos(3, 1, 1);
        BlockPos terminal = new BlockPos(4, 1, 1);

        helper.setBlock(source, ModBlocks.PNEUMATIC_TERMINAL.get().defaultBlockState()
                .setValue(PneumaticTerminalBlock.FACING, Direction.EAST));
        helper.setBlock(p1, ModBlocks.PRESSURIZED_FLUID_PIPE.get().defaultBlockState().setValue(net.minecraft.world.level.block.RotatedPillarBlock.AXIS, Direction.Axis.X));
        helper.setBlock(p2, ModBlocks.PRESSURIZED_FLUID_PIPE.get().defaultBlockState().setValue(net.minecraft.world.level.block.RotatedPillarBlock.AXIS, Direction.Axis.X));
        helper.setBlock(p3, ModBlocks.PRESSURIZED_FLUID_PIPE.get().defaultBlockState()
                .setValue(net.minecraft.world.level.block.RotatedPillarBlock.AXIS, Direction.Axis.X));
        helper.setBlock(terminal, ModBlocks.PNEUMATIC_TERMINAL.get().defaultBlockState()
                .setValue(PneumaticTerminalBlock.FACING, Direction.WEST));

        PneumaticNetwork.Network network = PneumaticNetwork.scan(helper.getLevel(), helper.absolutePos(p1));
        if (network == null || network.pipeCount() != 3)
            helper.fail("Expected a 3-pipe run, got " + (network == null ? "null" : network.pipeCount()));
        if (!network.contains(helper.absolutePos(p2)) || !network.contains(helper.absolutePos(p3)))
            helper.fail("Run is missing pipe cells: " + network.pipes());

        Optional<PneumaticNetwork.Route> route = PneumaticNetwork.findRoute(
                helper.getLevel(), helper.absolutePos(source),
                pos -> helper.getLevel().getBlockState(pos).is(ModBlocks.PNEUMATIC_TERMINAL.get()));
        if (route.isEmpty())
            helper.fail("Expected a route to the terminal");
        if (route.get().blocks() != 3)
            helper.fail("Expected a 3-block route, got " + route.get().blocks());
        if (!route.get().destination().equals(helper.absolutePos(terminal)))
            helper.fail("Route ended at wrong block: " + route.get().destination());

        helper.succeed();
    }
}
