package com.jondreich.createpneumatics.gametest;

import com.jondreich.createpneumatics.CreatePneumatics;
import com.jondreich.createpneumatics.block.PneumaticGaugeBlock;
import com.jondreich.createpneumatics.block.PneumaticTerminalBlock;
import com.jondreich.createpneumatics.block.entity.PneumaticCompressorBlockEntity.Flow;
import com.jondreich.createpneumatics.block.entity.PneumaticGaugeBlockEntity;
import com.jondreich.createpneumatics.block.entity.PneumaticGaugeBlockEntity.Endpoint;
import com.jondreich.createpneumatics.block.entity.PneumaticGaugeBlockEntity.Travel;
import com.jondreich.createpneumatics.pneumatic.PneumaticConstants;
import com.jondreich.createpneumatics.registry.ModBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;

/** The gauge's pointer: which way packages could travel through it, and how far it slides for their speed. */
@GameTestHolder(CreatePneumatics.MODID)
@PrefixGameTestTemplate(false)
public class PneumaticGaugeGameTests {
    private static final BlockPos TERMINAL_A = new BlockPos(1, 1, 1);
    private static final BlockPos GAUGE = new BlockPos(3, 1, 1);
    private static final BlockPos TERMINAL_B = new BlockPos(5, 1, 1);

    private static final Flow PUSH = new Flow(true, false);
    private static final Flow SUCK = new Flow(false, true);
    private static final Flow BOTH = new Flow(true, true);

    @GameTest(template = "empty")
    public static void travelRules(GameTestHelper helper) {
        expect(helper, List.of(), Travel.NONE, "an empty run");
        expect(helper, List.of(end(0, PUSH), end(10, Flow.PASSIVE)), Travel.FORWARD, "pusher below, passive above");
        expect(helper, List.of(end(0, Flow.PASSIVE), end(10, PUSH)), Travel.BACK, "passive below, pusher above");
        expect(helper, List.of(end(0, SUCK), end(10, Flow.PASSIVE)), Travel.BACK, "sucker below pulls from above");
        expect(helper, List.of(end(0, Flow.PASSIVE), end(10, Flow.PASSIVE)), Travel.NONE, "two passive terminals");
        expect(helper, List.of(end(0, PUSH), end(10, PUSH)), Travel.NONE, "two pushers");
        expect(helper, List.of(end(0, BOTH), end(10, BOTH)), Travel.BOTH, "two two-way terminals");
        expect(helper, List.of(end(0, PUSH), end(2, Flow.PASSIVE), end(10, Flow.PASSIVE), end(12, PUSH)), Travel.BOTH,
                "pushers on both sides");
        expect(helper, List.of(end(0, PUSH), end(3, Flow.PASSIVE)), Travel.NONE,
                "both ends on the same side of the gauge");
        expect(helper, List.of(end(5, PUSH), end(10, Flow.PASSIVE)), Travel.NONE,
                "a terminal level with the gauge");

        float full = PneumaticGaugeBlockEntity.dialTargetFor(Travel.FORWARD, PneumaticConstants.MAX_AIR_PER_BLOCK);
        float slow = PneumaticGaugeBlockEntity.dialTargetFor(Travel.FORWARD, PneumaticConstants.MIN_AIR_PER_BLOCK);
        float back = PneumaticGaugeBlockEntity.dialTargetFor(Travel.BACK, PneumaticConstants.MAX_AIR_PER_BLOCK);
        check(helper, Math.abs(full - 1) < 1e-4, "Max speed forward should slide fully forward, got " + full);
        check(helper, slow > 0 && slow < full, "Minimum air/block should slide a little, got " + slow);
        check(helper, Math.abs(back + 1) < 1e-4, "Max speed back should slide fully back, got " + back);
        check(helper, PneumaticGaugeBlockEntity.dialTargetFor(Travel.FORWARD, 0.5) == 0,
                "Below minimum air/block the pointer should stay centred");
        check(helper, PneumaticGaugeBlockEntity.dialTargetFor(Travel.BOTH, PneumaticConstants.MAX_AIR_PER_BLOCK) == 0,
                "Two-way travel should keep the pointer centred");
        check(helper, PneumaticGaugeBlockEntity.dialTargetFor(Travel.NONE, PneumaticConstants.MAX_AIR_PER_BLOCK) == 0,
                "No travel should keep the pointer centred");
        helper.succeed();
    }

    /** A pushing terminal at low x sends east through the gauge; reversed, it sucks from the east. */
    @GameTest(template = "empty_7x3x3", timeoutTicks = 100)
    public static void gaugeReadsTravelThroughIt(GameTestHelper helper) {
        run(helper);
        PneumaticGaugeBlockEntity gauge = helper.getBlockEntity(GAUGE);
        helper.runAfterDelay(10, () -> {
            check(helper, gauge.getTravel() == Travel.NONE,
                    "Passive terminals should read no travel, got " + gauge.getTravel());
            check(helper, gauge.getTubeLength() == 3,
                    "Gauge should measure a 3-tube run, got " + gauge.getTubeLength());
            check(helper, gauge.getCarrierSpeed() == 0,
                    "Passive run should have zero speed, got " + gauge.getCarrierSpeed());
            CompressorRigs.onTop(helper, TERMINAL_A, 64, false);
            helper.runAfterDelay(10, () -> {
                check(helper, gauge.getTravel() == Travel.FORWARD,
                        "A pusher to the west should read forward (east), got " + gauge.getTravel());
                check(helper, Math.abs(gauge.getSupplyRpm() - 64) < 0.1,
                        "Gauge should read 64 RPM supply, got " + gauge.getSupplyRpm());
                double expectedSpeed = 2 * Math.sqrt(64.0 / 3.0);
                check(helper, Math.abs(gauge.getCarrierSpeed() - expectedSpeed) < 0.05,
                        "Gauge should read " + expectedSpeed + " blocks/s, got " + gauge.getCarrierSpeed());
                CompressorRigs.drive(helper, TERMINAL_A.above().east(), Direction.WEST, -64);
                helper.runAfterDelay(10, () -> {
                    check(helper, gauge.getTravel() == Travel.BACK,
                            "A sucker to the west should read back (west), got " + gauge.getTravel());
                    check(helper, Math.abs(gauge.getSupplyRpm() - 64) < 0.1,
                            "Reversed compressor should still supply 64 RPM, got " + gauge.getSupplyRpm());
                    helper.succeed();
                });
            });
        });
    }

    /** Terminal A (pipe east) and B (pipe west) on a run of pipe, gauge, pipe. */
    private static void run(GameTestHelper helper) {
        helper.setBlock(TERMINAL_A, ModBlocks.PNEUMATIC_TERMINAL.get().defaultBlockState()
                .setValue(PneumaticTerminalBlock.FACING, Direction.EAST)
                .setValue(PneumaticTerminalBlock.FRONT, Direction.NORTH));
        helper.setBlock(new BlockPos(2, 1, 1), PneumaticCompressorGameTests.xPipe());
        helper.setBlock(GAUGE, ModBlocks.PNEUMATIC_GAUGE.get().defaultBlockState()
                .setValue(PneumaticGaugeBlock.AXIS, Direction.Axis.X));
        helper.setBlock(new BlockPos(4, 1, 1), PneumaticCompressorGameTests.xPipe());
        helper.setBlock(TERMINAL_B, ModBlocks.PNEUMATIC_TERMINAL.get().defaultBlockState()
                .setValue(PneumaticTerminalBlock.FACING, Direction.WEST)
                .setValue(PneumaticTerminalBlock.FRONT, Direction.NORTH));
    }

    private static Endpoint end(int coordinate, Flow flow) {
        return new Endpoint(coordinate, flow);
    }

    private static void expect(GameTestHelper helper, List<Endpoint> endpoints, Travel expected, String what) {
        Travel actual = PneumaticGaugeBlockEntity.travelThrough(endpoints, 5);
        check(helper, actual == expected, "Expected " + expected + " for " + what + ", got " + actual);
    }

    private static void check(GameTestHelper helper, boolean condition, String message) {
        if (!condition) helper.fail(message);
    }
}
