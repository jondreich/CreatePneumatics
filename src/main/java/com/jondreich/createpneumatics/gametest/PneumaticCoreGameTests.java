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
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.Optional;

@GameTestHolder(CreatePneumatics.MODID)
@PrefixGameTestTemplate(false)
public class PneumaticCoreGameTests {
    private static final double EPS = 1.0e-9;

    /** Balance formulas behave as documented in PneumaticConstants, including the 16-block reference case. */
    @GameTest(template = "empty")
    public static void pressureMathFollowsConstants(GameTestHelper helper) {
        // Compressor supply: absolute RPM capped at MAX_COMPRESSOR_RPM.
        if (PneumaticMath.compressorSupplyRpm(0) != 0) helper.fail("Stopped compressor should supply 0");
        if (PneumaticMath.compressorSupplyRpm(128) != 128) helper.fail("128 RPM compressor should supply 128");
        if (PneumaticMath.compressorSupplyRpm(-256) != 256) helper.fail("Reverse RPM should supply its magnitude");
        if (PneumaticMath.compressorSupplyRpm(512) != PneumaticConstants.MAX_COMPRESSOR_RPM)
            helper.fail("Over-speed compressor should cap at MAX_COMPRESSOR_RPM");
        if (PneumaticMath.compressorSupplyRpm(Double.NaN) != 0) helper.fail("NaN RPM should supply 0");

        // airPerBlock = supply / exact tube length (no rounding).
        if (Math.abs(PneumaticMath.airPerBlock(16, 16) - 1.0) > EPS)
            helper.fail("16 RPM over 16 blocks should be 1 air/block");
        if (Math.abs(PneumaticMath.airPerBlock(16, 24) - (16.0 / 24.0)) > EPS)
            helper.fail("Odd lengths must use exact division, got " + PneumaticMath.airPerBlock(16, 24));
        if (PneumaticMath.airPerBlock(64, 0) != 0) helper.fail("Empty run should have 0 air/block");

        // Reference 16-block tube: 16 -> 2 b/s, 256 -> 8 b/s, 4x256 -> 16 b/s.
        checkSpeed(helper, 16, 16, 2.0, "16 RPM over 16 blocks");
        checkSpeed(helper, 256, 16, 8.0, "256 RPM over 16 blocks");
        checkSpeed(helper, 1024, 16, 16.0, "4 x 256 RPM over 16 blocks");
        checkSpeed(helper, 64, 16, 4.0, "64 RPM over 16 blocks");
        checkSpeed(helper, 15, 16, 0.0, "below 1 air/block");
        checkSpeed(helper, 0, 16, 0.0, "no supply");
        checkSpeed(helper, 4096, 16, 16.0, "far above max density");
        if (PneumaticMath.carrierSpeedForDensity(PneumaticConstants.MAX_AIR_PER_BLOCK)
                != PneumaticConstants.MAX_CARRIER_SPEED)
            helper.fail("MAX_AIR_PER_BLOCK should give exactly MAX_CARRIER_SPEED");

        // 4x air doubles speed; 4x tube length halves it.
        double base = PneumaticMath.carrierSpeed(64, 16);
        if (Math.abs(PneumaticMath.carrierSpeed(256, 16) - 2 * base) > EPS)
            helper.fail("4x supply should double speed");
        if (Math.abs(PneumaticMath.carrierSpeed(64, 64) - base / 2) > EPS)
            helper.fail("4x tube length should halve speed");
        if (Math.abs(PneumaticMath.ticksPerBlock(2) - 10.0) > EPS
                || Math.abs(PneumaticMath.ticksPerBlock(16) - 1.25) > EPS)
            helper.fail("Unexpected ticksPerBlock values");

        // Congestion: speed = 2*sqrt(air/block)/sqrt(packages in tube), cap applied after division.
        double single = PneumaticMath.carrierSpeed(64, 16, 1);
        if (Math.abs(single - 4.0) > EPS) helper.fail("One package should move at base speed 4, got " + single);
        if (Math.abs(PneumaticMath.carrierSpeed(64, 16, 4) - single / 2) > EPS)
            helper.fail("4x packages in tube should halve speed");
        if (Math.abs(PneumaticMath.carrierSpeed(64, 16, 0) - single) > EPS)
            helper.fail("A package count of 0 should be treated as 1");
        if (Math.abs(PneumaticMath.carrierSpeed(256, 16, 4) - 2 * PneumaticMath.carrierSpeed(64, 16, 4)) > EPS)
            helper.fail("4x air should double congested speed");
        if (Math.abs(PneumaticMath.carrierSpeed(64, 16, 4) - 2 * PneumaticMath.carrierSpeed(64, 64, 4)) > EPS)
            helper.fail("4x length should halve congested speed");
        // Density 256 is 32 blocks/s raw, so 4 packages give 16 after division and cap; base-first cap would give 8.
        if (Math.abs(PneumaticMath.carrierSpeedForDensity(256, 4) - 16.0) > EPS)
            helper.fail("The 16 blocks/s cap applies after the congestion divisor");
        if (Math.abs(PneumaticMath.carrierSpeedForDensity(256, 16) - 8.0) > EPS)
            helper.fail("16 packages at density 256 should give 8 blocks/s");

        // Busy-line equilibrium: N = sendRate * length / speed and moment speed agree at 4*RPM/(L^2*sendRate).
        checkBusyLine(helper, 256, 16, 2, 2.0, 16);
        checkBusyLine(helper, 256, 16, 4, 1.0, 64);   // 2x send rate -> half speed
        checkBusyLine(helper, 512, 16, 2, 4.0, 8);    // 2x air -> 2x speed
        checkBusyLine(helper, 256, 32, 2, 0.5, 128);  // 2x length -> quarter speed

        helper.succeed();
    }

    private static void checkBusyLine(GameTestHelper helper, double rpm, int length, double sendRate,
                                      double expectedBusySpeed, int expectedPackages) {
        double busySpeed = 4 * rpm / (length * length * sendRate);
        if (Math.abs(busySpeed - expectedBusySpeed) > EPS)
            helper.fail("Expected busy-line speed " + expectedBusySpeed + ", got " + busySpeed);
        double packages = sendRate * length / busySpeed;
        if (Math.abs(packages - expectedPackages) > 1.0e-6)
            helper.fail("Expected " + expectedPackages + " packages in tube at equilibrium, got " + packages);
        double moment = PneumaticMath.carrierSpeed(rpm, length, expectedPackages);
        if (Math.abs(moment - expectedBusySpeed) > EPS)
            helper.fail("Moment speed " + moment + " should agree with busy-line speed " + expectedBusySpeed);
    }

    private static void checkSpeed(GameTestHelper helper, double supply, int length, double expected, String what) {
        double actual = PneumaticMath.carrierSpeed(supply, length);
        if (Math.abs(actual - expected) > EPS)
            helper.fail("Expected " + expected + " blocks/s for " + what + ", got " + actual);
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
