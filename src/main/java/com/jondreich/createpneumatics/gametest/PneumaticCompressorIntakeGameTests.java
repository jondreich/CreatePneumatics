package com.jondreich.createpneumatics.gametest;

import com.jondreich.createpneumatics.CreatePneumatics;
import com.jondreich.createpneumatics.block.PneumaticCompressorBlock;
import com.jondreich.createpneumatics.block.PneumaticGaugeBlock;
import com.jondreich.createpneumatics.block.PneumaticTerminalBlock;
import com.jondreich.createpneumatics.block.entity.PneumaticCompressorBlockEntity;
import com.jondreich.createpneumatics.block.entity.PneumaticGaugeBlockEntity;
import com.jondreich.createpneumatics.block.entity.PneumaticTerminalBlockEntity;
import com.jondreich.createpneumatics.pneumatic.PneumaticNetwork;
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
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Compressor air-intake tests across four bug classes:
 * <ol>
 *   <li>Orientation/face mapping: the three intake faces exclude facing and both shaft faces for every
 *       facing and shaft_x combination.</li>
 *   <li>Slot validity: each intake face works on its own; air on a shaft face does not count.</li>
 *   <li>Aggregation/live updates: compressors around the same terminal add once, and sealing one drops only
 *       that compressor's supply.</li>
 *   <li>Full contraption: four compressors on every mounting face drive a gauge + pipe run and deliver a
 *       package to a terminal's adjacent chest.</li>
 * </ol>
 */
@GameTestHolder(CreatePneumatics.MODID)
@PrefixGameTestTemplate(false)
public class PneumaticCompressorIntakeGameTests {

    /** Bug class 1: intake faces rotate with facing and shaft_x, and never include facing or shaft faces. */
    @GameTest(template = "empty")
    public static void intakeFaceMappingFollowsOrientationAndShaft(GameTestHelper helper) {
        for (Direction facing : Direction.values()) {
            for (boolean shaftX : new boolean[] {false, true}) {
                BlockState state = ModBlocks.PNEUMATIC_COMPRESSOR.get().defaultBlockState()
                        .setValue(PneumaticCompressorBlock.FACING, facing)
                        .setValue(PneumaticCompressorBlock.SHAFT_X, shaftX);
                Direction.Axis shaft = PneumaticCompressorBlock.shaftAxis(state);
                Set<Direction> expected = EnumSet.allOf(Direction.class);
                expected.remove(facing);
                expected.removeIf(direction -> direction.getAxis() == shaft);

                List<Direction> actual = PneumaticCompressorBlock.intakeFaces(state);
                if (actual.size() != 3)
                    helper.fail("Expected 3 intake faces for facing=" + facing + " shaftX=" + shaftX + ", got " + actual);
                if (!new HashSet<>(actual).equals(expected))
                    helper.fail("Expected intake faces " + expected + " for facing=" + facing + " shaftX=" + shaftX
                            + ", got " + actual);
                for (Direction direction : Direction.values()) {
                    boolean shouldBeIntake = expected.contains(direction);
                    if (PneumaticCompressorBlock.isIntakeFace(state, direction) != shouldBeIntake)
                        helper.fail("isIntakeFace wrong for " + direction + " facing=" + facing
                                + " shaftX=" + shaftX + " (shaft axis " + shaft + ")");
                }
            }
        }
        helper.succeed();
    }

    /**
     * Bug class 2 (horizontal): each of the back/top/bottom intake slots supplies the run when it is the
     * only open face; air on the opposite shaft face is rejected.
     */
    @GameTest(template = "empty_7x3x3", timeoutTicks = 100)
    public static void horizontalEachIntakeSlotSupplies(GameTestHelper helper) {
        BlockPos terminal = new BlockPos(3, 1, 1);
        BlockPos pipe = new BlockPos(4, 1, 1);
        BlockPos compressor = new BlockPos(2, 1, 1);
        BlockPos motor = new BlockPos(2, 1, 0);

        placeTerminal(helper, terminal, Direction.EAST);
        helper.setBlock(pipe, xPipe());
        CompressorRigs.place(helper, compressor, Direction.EAST, true);
        CompressorRigs.drive(helper, motor, Direction.SOUTH, 64);

        // Facing east, shaft along Z: intake faces are west, up, down. Seal all of them plus the free shaft face.
        BlockPos west = compressor.west();
        BlockPos up = compressor.above();
        BlockPos down = compressor.below();
        BlockPos freeShaft = compressor.south();
        seal(helper, west, up, down, freeShaft);

        ServerLevel level = helper.getLevel();
        BlockPos absPipe = helper.absolutePos(pipe);
        PneumaticCompressorBlockEntity be = helper.getBlockEntity(compressor);
        List<BlockPos> intakePositions = List.of(west, up, down);

        helper.runAfterDelay(10, () -> {
            if (be.getSpeed() == 0) helper.fail("Compressor is not spinning, so the test proves nothing");
            if (be.openIntakeFaceCount(level) != 0)
                helper.fail("All intake faces are sealed, open count should be 0");
            if (PneumaticNetwork.supplyRpm(level, PneumaticNetwork.scan(level, absPipe)) > 1.0e-6)
                helper.fail("Fully sealed horizontal compressor should supply 0");

            for (BlockPos intake : intakePositions) {
                helper.setBlock(intake, Blocks.AIR);
                if (be.openIntakeFaceCount(level) != 1)
                    helper.fail("Expected exactly 1 open intake at " + intake + ", got "
                            + be.openIntakeFaceCount(level));
                double supply = PneumaticNetwork.supplyRpm(level, PneumaticNetwork.scan(level, absPipe));
                if (Math.abs(supply - 64) > 0.1)
                    helper.fail("Intake slot " + intake + " should supply 64 RPM, got " + supply);
                helper.setBlock(intake, Blocks.STONE);
            }

            // The free shaft face is not an intake slot: opening it must not restore supply.
            helper.setBlock(freeShaft, Blocks.AIR);
            if (be.openIntakeFaceCount(level) != 0)
                helper.fail("Shaft face air should not count as an open intake");
            double shaftSupply = PneumaticNetwork.supplyRpm(level, PneumaticNetwork.scan(level, absPipe));
            if (shaftSupply > 1.0e-6)
                helper.fail("Air on a shaft face should not supply the run, got " + shaftSupply);
            helper.succeed();
        });
    }

    /**
     * Bug class 2 (vertical): each of the two side ports and the top port supplies; air on the opposite
     * shaft face is rejected.
     */
    @GameTest(template = "empty_7x3x3", timeoutTicks = 100)
    public static void verticalEachIntakeSlotSupplies(GameTestHelper helper) {
        BlockPos terminal = new BlockPos(3, 0, 1);
        BlockPos pipe = new BlockPos(4, 0, 1);
        BlockPos compressor = new BlockPos(3, 1, 1);
        BlockPos motor = new BlockPos(2, 1, 1);

        placeTerminal(helper, terminal, Direction.EAST);
        helper.setBlock(pipe, xPipe());
        CompressorRigs.place(helper, compressor, Direction.DOWN, true);
        CompressorRigs.drive(helper, motor, Direction.EAST, 64);

        // Facing down, shaft along X: intake faces are up, north, south.
        BlockPos up = compressor.above();
        BlockPos north = compressor.north();
        BlockPos south = compressor.south();
        BlockPos freeShaft = compressor.east();
        seal(helper, up, north, south, freeShaft);

        ServerLevel level = helper.getLevel();
        BlockPos absPipe = helper.absolutePos(pipe);
        PneumaticCompressorBlockEntity be = helper.getBlockEntity(compressor);
        List<BlockPos> intakePositions = List.of(up, north, south);

        helper.runAfterDelay(10, () -> {
            if (be.getSpeed() == 0) helper.fail("Compressor is not spinning, so the test proves nothing");
            if (be.openIntakeFaceCount(level) != 0)
                helper.fail("All vertical intake faces are sealed, open count should be 0");
            if (PneumaticNetwork.supplyRpm(level, PneumaticNetwork.scan(level, absPipe)) > 1.0e-6)
                helper.fail("Fully sealed vertical compressor should supply 0");

            for (BlockPos intake : intakePositions) {
                helper.setBlock(intake, Blocks.AIR);
                if (be.openIntakeFaceCount(level) != 1)
                    helper.fail("Expected exactly 1 open vertical intake at " + intake + ", got "
                            + be.openIntakeFaceCount(level));
                double supply = PneumaticNetwork.supplyRpm(level, PneumaticNetwork.scan(level, absPipe));
                if (Math.abs(supply - 64) > 0.1)
                    helper.fail("Vertical intake slot " + intake + " should supply 64 RPM, got " + supply);
                helper.setBlock(intake, Blocks.STONE);
            }

            helper.setBlock(freeShaft, Blocks.AIR);
            if (be.openIntakeFaceCount(level) != 0)
                helper.fail("Vertical shaft face air should not count as an open intake");
            double shaftSupply = PneumaticNetwork.supplyRpm(level, PneumaticNetwork.scan(level, absPipe));
            if (shaftSupply > 1.0e-6)
                helper.fail("Air on the vertical shaft face should not supply the run, got " + shaftSupply);
            helper.succeed();
        });
    }

    /**
     * Bug class 3: two compressors on one terminal sum to 128 RPM exactly once, and sealing one
     * compressor's intake drops only its 64 RPM while the other keeps supplying.
     */
    @GameTest(template = "empty_7x3x3", timeoutTicks = 100)
    public static void multipleCompressorsAddOnceAndSealingDropsOnlyOne(GameTestHelper helper) {
        BlockPos terminal = new BlockPos(3, 1, 1);
        BlockPos pipe = new BlockPos(4, 1, 1);
        BlockPos westCompressor = new BlockPos(2, 1, 1);
        BlockPos topCompressor = new BlockPos(3, 2, 1);

        placeTerminal(helper, terminal, Direction.EAST);
        helper.setBlock(pipe, xPipe());
        CompressorRigs.place(helper, westCompressor, Direction.EAST, true);
        CompressorRigs.drive(helper, new BlockPos(2, 1, 0), Direction.SOUTH, 64);
        CompressorRigs.place(helper, topCompressor, Direction.DOWN, true);
        CompressorRigs.drive(helper, new BlockPos(4, 2, 1), Direction.WEST, 64);

        ServerLevel level = helper.getLevel();
        BlockPos absPipe = helper.absolutePos(pipe);
        BlockPos westIntakeA = new BlockPos(1, 1, 1);
        BlockPos westIntakeB = new BlockPos(2, 2, 1);
        BlockPos westIntakeC = new BlockPos(2, 0, 1);

        helper.runAfterDelay(10, () -> {
            double both = PneumaticNetwork.supplyRpm(level, PneumaticNetwork.scan(level, absPipe));
            if (Math.abs(both - 128) > 0.2)
                helper.fail("Two compressors on one terminal should supply 128 RPM exactly once, got " + both);

            seal(helper, westIntakeA, westIntakeB, westIntakeC);
            double oneSealed = PneumaticNetwork.supplyRpm(level, PneumaticNetwork.scan(level, absPipe));
            if (Math.abs(oneSealed - 64) > 0.2)
                helper.fail("Sealing the west compressor should leave 64 RPM from the top compressor, got " + oneSealed);

            helper.setBlock(westIntakeA, Blocks.AIR);
            helper.setBlock(westIntakeB, Blocks.AIR);
            helper.setBlock(westIntakeC, Blocks.AIR);
            double restored = PneumaticNetwork.supplyRpm(level, PneumaticNetwork.scan(level, absPipe));
            if (Math.abs(restored - 128) > 0.2)
                helper.fail("Opening the west compressor's intakes should restore 128 RPM, got " + restored);
            helper.succeed();
        });
    }

    /**
     * Bug class 4: full contraption using every mounting face around one terminal (west, top, bottom,
     * south) in different orientations, a pipe/gauge/pipe run, and delivery into the destination
     * terminal's adjacent chest.
     */
    @GameTest(template = "empty_7x3x3", timeoutTicks = 300)
    public static void fullContraptionUsesAllCompressorMountsAndIntakeSlots(GameTestHelper helper) {
        BlockPos sourceTerminal = new BlockPos(2, 1, 1);
        BlockPos pipe1 = new BlockPos(3, 1, 1);
        BlockPos gauge = new BlockPos(4, 1, 1);
        BlockPos pipe2 = new BlockPos(5, 1, 1);
        BlockPos destTerminal = new BlockPos(6, 1, 1);
        BlockPos destChest = new BlockPos(6, 1, 2);

        placeTerminal(helper, sourceTerminal, Direction.EAST);
        helper.setBlock(pipe1, xPipe());
        helper.setBlock(gauge, ModBlocks.PNEUMATIC_GAUGE.get().defaultBlockState()
                .setValue(PneumaticGaugeBlock.AXIS, Direction.Axis.X));
        helper.setBlock(pipe2, xPipe());
        placeTerminal(helper, destTerminal, Direction.WEST);
        helper.setBlock(destChest, Blocks.CHEST);

        // All four free faces of the source terminal: west, top, bottom, south.
        BlockPos westCompressor = new BlockPos(1, 1, 1);
        CompressorRigs.place(helper, westCompressor, Direction.EAST, true);
        CompressorRigs.drive(helper, new BlockPos(1, 1, 0), Direction.SOUTH, 64);

        BlockPos topCompressor = new BlockPos(2, 2, 1);
        CompressorRigs.place(helper, topCompressor, Direction.DOWN, true);
        CompressorRigs.drive(helper, new BlockPos(3, 2, 1), Direction.WEST, 64);

        BlockPos bottomCompressor = new BlockPos(2, 0, 1);
        CompressorRigs.place(helper, bottomCompressor, Direction.UP, true);
        CompressorRigs.drive(helper, new BlockPos(3, 0, 1), Direction.WEST, 64);

        BlockPos southCompressor = new BlockPos(2, 1, 2);
        CompressorRigs.place(helper, southCompressor, Direction.NORTH, true);
        CompressorRigs.drive(helper, new BlockPos(3, 1, 2), Direction.WEST, 64);

        ServerLevel level = helper.getLevel();
        PneumaticNetwork.Network network = PneumaticNetwork.scan(level, helper.absolutePos(pipe1));
        if (network == null || network.pipeCount() != 3)
            helper.fail("Expected a 3-tube run (pipe, gauge, pipe), got "
                    + (network == null ? "null" : network.pipeCount()));
        PneumaticTerminalBlockEntity sourceBe = helper.getBlockEntity(sourceTerminal);
        sourceBe.getItemHandler(null).setStackInSlot(0, box("contraption"));

        PneumaticGaugeBlockEntity gaugeBe = helper.getBlockEntity(gauge);
        BlockPos[] compressors = {westCompressor, topCompressor, bottomCompressor, southCompressor};

        helper.succeedWhen(() -> {
            ChestBlockEntity chest = helper.getBlockEntity(destChest);
            if (chest == null) helper.fail("Destination chest missing");
            if (countChestAddress(chest, "contraption") < 1)
                helper.fail("Waiting for the package to reach the destination chest");
            if (countChestPackages(chest) != 1)
                helper.fail("Expected exactly one delivered package, got " + countChestPackages(chest));
            if (!sourceBe.getActiveJourneys().isEmpty()
                    || !sourceBe.getItemHandler(null).getStackInSlot(0).isEmpty())
                helper.fail("Source terminal should be empty after delivery");

            for (BlockPos compressor : compressors) {
                PneumaticCompressorBlockEntity be = helper.getBlockEntity(compressor);
                if (be.getSpeed() == 0) helper.fail("Compressor is not spinning at " + compressor);
                if (!be.isConnected()) helper.fail("Compressor is not coupled at " + compressor);
                if (be.openIntakeFaceCount(level) == 0) helper.fail("Compressor has no open intake at " + compressor);
            }
            double supply = PneumaticNetwork.supplyRpm(level, network);
            if (Math.abs(supply - 256) > 0.5)
                helper.fail("Four 64 RPM compressors should supply 256 RPM, got " + supply);
            if (Math.abs(gaugeBe.getSupplyRpm() - 256) > 0.5 || gaugeBe.getTubeLength() != 3)
                helper.fail("Gauge should read 256 RPM over 3 tubes, reads " + gaugeBe.getSupplyRpm()
                        + " RPM over " + gaugeBe.getTubeLength());
        });
    }

    private static void placeTerminal(GameTestHelper helper, BlockPos pos, Direction pipeSide) {
        helper.setBlock(pos, ModBlocks.PNEUMATIC_TERMINAL.get().defaultBlockState()
                .setValue(PneumaticTerminalBlock.FACING, pipeSide)
                .setValue(PneumaticTerminalBlock.FRONT, Direction.NORTH)
                .setValue(PneumaticTerminalBlock.CONNECTED, true));
    }

    private static BlockState xPipe() {
        return ModBlocks.PRESSURIZED_FLUID_PIPE.get().defaultBlockState()
                .setValue(RotatedPillarBlock.AXIS, Direction.Axis.X);
    }

    private static void seal(GameTestHelper helper, BlockPos... positions) {
        for (BlockPos pos : positions) helper.setBlock(pos, Blocks.STONE);
    }

    private static ItemStack box(String address) {
        ItemStack box = PackageItem.containing(List.of(new ItemStack(Items.IRON_INGOT, 1)));
        PackageItem.addAddress(box, address);
        return box;
    }

    private static int countChestAddress(ChestBlockEntity chest, String address) {
        int count = 0;
        for (int slot = 0; slot < chest.getContainerSize(); slot++) {
            ItemStack stack = chest.getItem(slot);
            if (PackageItem.isPackage(stack) && address.equals(PackageItem.getAddress(stack)))
                count += stack.getCount();
        }
        return count;
    }

    private static int countChestPackages(ChestBlockEntity chest) {
        int count = 0;
        for (int slot = 0; slot < chest.getContainerSize(); slot++) {
            ItemStack stack = chest.getItem(slot);
            if (PackageItem.isPackage(stack)) count += stack.getCount();
        }
        return count;
    }
}
