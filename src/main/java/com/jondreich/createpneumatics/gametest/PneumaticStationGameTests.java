package com.jondreich.createpneumatics.gametest;

import com.jondreich.createpneumatics.CreatePneumatics;
import com.jondreich.createpneumatics.block.PneumaticStationBlock;
import com.jondreich.createpneumatics.block.PneumaticTerminalBlock;
import com.jondreich.createpneumatics.block.entity.PneumaticStationBlockEntity;
import com.jondreich.createpneumatics.block.entity.PneumaticTerminalBlockEntity;
import com.jondreich.createpneumatics.pneumatic.PneumaticNetwork;
import com.jondreich.createpneumatics.registry.ModBlocks;
import com.simibubi.create.AllBlocks;
import com.simibubi.create.AllItems;
import com.simibubi.create.content.logistics.box.PackageEntity;
import com.simibubi.create.content.logistics.box.PackageItem;
import com.simibubi.create.content.logistics.depot.DepotBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RedstoneLampBlock;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Pneumatic Station behaviour. Every test builds the same run along x at z=0: terminal A (pushing at 64 RPM)
 * at x=0, pipes, the station at x=3, more pipes, and terminal B at x=6 with a chest behind it.
 */
@GameTestHolder(CreatePneumatics.MODID)
@PrefixGameTestTemplate(false)
public class PneumaticStationGameTests {
    private static final BlockPos TERMINAL_A = new BlockPos(0, 1, 0);
    private static final BlockPos STATION = new BlockPos(3, 1, 0);
    private static final BlockPos TERMINAL_B = new BlockPos(6, 1, 0);
    private static final BlockPos CHEST_B = new BlockPos(6, 1, 1);
    private static final BlockPos UNDER_STATION = new BlockPos(3, 0, 0);

    /** Builds the run with the station's door on {@code door}, and returns the station. */
    private static PneumaticStationBlockEntity buildRun(GameTestHelper helper, Direction door) {
        helper.setBlock(TERMINAL_A, ModBlocks.PNEUMATIC_TERMINAL.get().defaultBlockState()
                .setValue(PneumaticTerminalBlock.FACING, Direction.EAST));
        for (int x = 1; x <= 5; x++) {
            if (x == STATION.getX()) continue;
            helper.setBlock(new BlockPos(x, 1, 0), xPipe());
        }
        helper.setBlock(STATION, ModBlocks.PNEUMATIC_STATION.get().defaultBlockState()
                .setValue(PneumaticStationBlock.AXIS, Direction.Axis.X)
                .setValue(PneumaticStationBlock.DOOR, door));
        helper.setBlock(TERMINAL_B, ModBlocks.PNEUMATIC_TERMINAL.get().defaultBlockState()
                .setValue(PneumaticTerminalBlock.FACING, Direction.WEST));
        helper.setBlock(CHEST_B, Blocks.CHEST);
        CompressorRigs.onTop(helper, TERMINAL_A, 64, false);
        return helper.getBlockEntity(STATION);
    }

    private static BlockState xPipe() {
        return ModBlocks.PRESSURIZED_FLUID_PIPE.get().defaultBlockState()
                .setValue(RotatedPillarBlock.AXIS, Direction.Axis.X);
    }

    private static ItemStack box(String address) {
        ItemStack box = PackageItem.containing(List.of(new ItemStack(Items.IRON_INGOT, 1)));
        PackageItem.addAddress(box, address);
        return box;
    }

    private static void setFilter(PneumaticStationBlockEntity station, String address) {
        ItemStack filter = new ItemStack(AllItems.PACKAGE_FILTER.get());
        PackageItem.addAddress(filter, address);
        if (!station.getFiltering().setFilter(filter))
            throw new IllegalStateException("The station refused a Package Filter");
    }

    private static void send(GameTestHelper helper, ItemStack box) {
        PneumaticTerminalBlockEntity terminal = helper.getBlockEntity(TERMINAL_A);
        terminal.getItemHandler(null).setStackInSlot(0, box);
    }

    @GameTest(template = "empty_7x3x3", timeoutTicks = 300)
    public static void matchingPackageStopsAtStation(GameTestHelper helper) {
        helper.setBlock(UNDER_STATION, Blocks.CHEST);
        PneumaticStationBlockEntity station = buildRun(helper, Direction.DOWN);
        setFilter(station, "Depot");
        send(helper, box("Depot"));

        helper.succeedWhen(() -> {
            if (packagesIn(helper, UNDER_STATION, "Depot") != 1)
                helper.fail("The chest under the station has not received the Depot package", UNDER_STATION);
            if (packagesIn(helper, CHEST_B, "Depot") != 0)
                helper.fail("The Depot package went past the station to terminal B", CHEST_B);
        });
    }

    @GameTest(template = "empty_7x3x3", timeoutTicks = 300)
    public static void nonMatchingPackagePassesStation(GameTestHelper helper) {
        helper.setBlock(UNDER_STATION, Blocks.CHEST);
        PneumaticStationBlockEntity station = buildRun(helper, Direction.DOWN);
        setFilter(station, "Depot");
        send(helper, box("Home"));

        helper.succeedWhen(() -> {
            if (packagesIn(helper, CHEST_B, "Home") != 1)
                helper.fail("Terminal B has not received the Home package", CHEST_B);
            if (packagesIn(helper, UNDER_STATION, "Home") != 0)
                helper.fail("The station took a package its filter does not match", UNDER_STATION);
        });
    }

    @GameTest(template = "empty_7x3x3", timeoutTicks = 300)
    public static void emptyFilterStationTakesNothing(GameTestHelper helper) {
        helper.setBlock(UNDER_STATION, Blocks.CHEST);
        buildRun(helper, Direction.DOWN);
        send(helper, box("Depot"));

        helper.succeedWhen(() -> {
            if (packagesIn(helper, CHEST_B, "Depot") != 1)
                helper.fail("A station with no filter should let the package pass to terminal B", CHEST_B);
            if (packagesIn(helper, UNDER_STATION, "Depot") != 0)
                helper.fail("A station with no filter took a package", UNDER_STATION);
        });
    }

    @GameTest(template = "empty_7x3x3", timeoutTicks = 300)
    public static void stationDropsIntoAirAsPackageEntity(GameTestHelper helper) {
        BlockPos outside = STATION.south();
        helper.setBlock(outside.below(), Blocks.STONE);
        PneumaticStationBlockEntity station = buildRun(helper, Direction.SOUTH);
        setFilter(station, "Depot");
        send(helper, box("Depot"));

        helper.succeedWhen(() -> {
            AABB area = new AABB(helper.absolutePos(outside)).inflate(1.5);
            List<PackageEntity> dropped = helper.getLevel().getEntitiesOfClass(PackageEntity.class, area,
                    entity -> "Depot".equals(PackageItem.getAddress(entity.getBox())));
            if (dropped.size() != 1)
                helper.fail("Expected one Depot package dropped outside the door, found " + dropped.size(), outside);
        });
    }

    @GameTest(template = "empty_7x3x3", timeoutTicks = 300)
    public static void stationDropsOntoDepot(GameTestHelper helper) {
        helper.setBlock(UNDER_STATION, AllBlocks.DEPOT.get());
        PneumaticStationBlockEntity station = buildRun(helper, Direction.DOWN);
        setFilter(station, "Depot");
        send(helper, box("Depot"));

        helper.succeedWhen(() -> {
            DepotBlockEntity depot = helper.getBlockEntity(UNDER_STATION);
            ItemStack held = depot.getHeldItem();
            if (!PackageItem.isPackage(held) || !"Depot".equals(PackageItem.getAddress(held)))
                helper.fail("The depot under the station is not holding the Depot package", UNDER_STATION);
        });
    }

    /** The door opens onto a one-pipe run whose terminal sucks, so the station sends the package on into it. */
    @GameTest(template = "empty_7x3x3", timeoutTicks = 400)
    public static void stationSendsIntoSecondRun(GameTestHelper helper) {
        BlockPos pipe = STATION.south();
        BlockPos terminalC = pipe.south();
        BlockPos chestC = terminalC.west();
        PneumaticStationBlockEntity station = buildRun(helper, Direction.SOUTH);
        helper.setBlock(pipe, ModBlocks.PRESSURIZED_FLUID_PIPE.get().defaultBlockState()
                .setValue(RotatedPillarBlock.AXIS, Direction.Axis.Z));
        helper.setBlock(terminalC, ModBlocks.PNEUMATIC_TERMINAL.get().defaultBlockState()
                .setValue(PneumaticTerminalBlock.FACING, Direction.NORTH));
        helper.setBlock(chestC, Blocks.CHEST);
        CompressorRigs.onTop(helper, terminalC, -64, false);
        setFilter(station, "Depot");
        send(helper, box("Depot"));

        helper.succeedWhen(() -> {
            if (packagesIn(helper, chestC, "Depot") != 1)
                helper.fail("Terminal C has not received the package sent on from the station", chestC);
            if (packagesIn(helper, CHEST_B, "Depot") != 0)
                helper.fail("The package went to terminal B instead", CHEST_B);
        });
    }

    /** A pipe off the door with nowhere to go leaves the package held in the station. */
    @GameTest(template = "empty_7x3x3", timeoutTicks = 200)
    public static void stationHoldsWhenSecondRunHasNoRoute(GameTestHelper helper) {
        BlockPos pipe = STATION.south();
        PneumaticStationBlockEntity station = buildRun(helper, Direction.SOUTH);
        helper.setBlock(pipe, ModBlocks.PRESSURIZED_FLUID_PIPE.get().defaultBlockState()
                .setValue(RotatedPillarBlock.AXIS, Direction.Axis.Z));
        setFilter(station, "Depot");
        send(helper, box("Depot"));

        helper.runAfterDelay(150, () -> {
            ItemStack held = station.getHeld();
            if (!PackageItem.isPackage(held) || !"Depot".equals(PackageItem.getAddress(held)))
                helper.fail("The station should still hold the Depot package", STATION);
            helper.succeed();
        });
    }

    /**
     * A burst of matching packages, fed in as fast as the terminal sends them while the station cannot drop yet,
     * all wait at the station and drop once it can.
     */
    @GameTest(template = "empty_7x3x3", timeoutTicks = 600)
    public static void burstOfMatchingPackagesAllStopAtStation(GameTestHelper helper) {
        helper.setBlock(UNDER_STATION, Blocks.STONE);
        helper.runAfterDelay(60, () -> helper.setBlock(UNDER_STATION, Blocks.CHEST));
        PneumaticStationBlockEntity station = buildRun(helper, Direction.DOWN);
        setFilter(station, "Depot");
        PneumaticTerminalBlockEntity terminal = helper.getBlockEntity(TERMINAL_A);
        int[] sent = {0};
        helper.onEachTick(() -> {
            if (sent[0] < 6 && terminal.getItemHandler(null).getStackInSlot(0).isEmpty()) {
                send(helper, box("Depot"));
                sent[0]++;
            }
        });

        helper.succeedWhen(() -> {
            if (packagesIn(helper, CHEST_B, "Depot") != 0)
                helper.fail("A Depot package went past the station to terminal B", CHEST_B);
            if (packagesIn(helper, UNDER_STATION, "Depot") != 6)
                helper.fail("The chest under the station has " + packagesIn(helper, UNDER_STATION, "Depot")
                        + " of 6 Depot packages", UNDER_STATION);
        });
    }

    /**
     * A station holding a package it cannot drop holds up the run: packages behind it are sent anyway and queue
     * in the pipe, two at a time here, and all go on once it drops.
     */
    @GameTest(template = "empty_7x3x3", timeoutTicks = 400)
    public static void heldPackageQueuesRunInPipe(GameTestHelper helper) {
        helper.setBlock(UNDER_STATION, Blocks.STONE);
        PneumaticStationBlockEntity station = buildRun(helper, Direction.DOWN);
        setFilter(station, "Depot");
        station.setHeld(box("Depot"));
        PneumaticTerminalBlockEntity terminal = helper.getBlockEntity(TERMINAL_A);
        int[] sent = {0};
        helper.onEachTick(() -> {
            if (sent[0] < 3 && terminal.getItemHandler(null).getStackInSlot(0).isEmpty()) {
                send(helper, box("Home"));
                sent[0]++;
            }
        });

        helper.runAfterDelay(120, () -> {
            if (packagesIn(helper, CHEST_B, "Home") != 0)
                helper.fail("A Home package got past a station holding a package", CHEST_B);
            if (terminal.journeysInFlight() != 2)
                helper.fail("Expected 2 Home packages queued in the pipe, got " + terminal.journeysInFlight(),
                        TERMINAL_A);
            if (!PackageItem.isPackage(terminal.getItemHandler(null).getStackInSlot(0)))
                helper.fail("With the pipe full, the third Home package should wait in terminal A", TERMINAL_A);
            helper.setBlock(UNDER_STATION, Blocks.CHEST);
            helper.succeedWhen(() -> {
                if (packagesIn(helper, UNDER_STATION, "Depot") != 1)
                    helper.fail("The station has not dropped its Depot package", UNDER_STATION);
                if (packagesIn(helper, CHEST_B, "Home") != 3)
                    helper.fail("Terminal B has " + packagesIn(helper, CHEST_B, "Home")
                            + " of 3 Home packages after the station cleared", CHEST_B);
            });
        });
    }

    /** A station holding a package powers a lamp beside it, and the lamp goes out once the package drops. */
    @GameTest(template = "empty_7x3x3", timeoutTicks = 300)
    public static void holdingStationGivesRedstoneSignal(GameTestHelper helper) {
        BlockPos lamp = STATION.south();
        helper.setBlock(UNDER_STATION, Blocks.STONE);
        helper.setBlock(lamp, Blocks.REDSTONE_LAMP);
        PneumaticStationBlockEntity station = buildRun(helper, Direction.DOWN);
        setFilter(station, "Depot");
        helper.assertBlockProperty(lamp, RedstoneLampBlock.LIT, false);
        send(helper, box("Depot"));

        helper.succeedWhen(() -> {
            helper.assertBlockProperty(STATION, PneumaticStationBlock.POWER, 15);
            helper.assertBlockProperty(lamp, RedstoneLampBlock.LIT, true);
        });
    }

    /** Once the held package drops, the station stops powering the lamp. */
    @GameTest(template = "empty_7x3x3", timeoutTicks = 300)
    public static void stationSignalStopsWhenPackageDrops(GameTestHelper helper) {
        BlockPos lamp = STATION.south();
        helper.setBlock(UNDER_STATION, Blocks.STONE);
        helper.setBlock(lamp, Blocks.REDSTONE_LAMP);
        PneumaticStationBlockEntity station = buildRun(helper, Direction.DOWN);
        setFilter(station, "Depot");
        station.setHeld(box("Depot"));

        helper.runAfterDelay(20, () -> {
            helper.assertBlockProperty(lamp, RedstoneLampBlock.LIT, true);
            helper.setBlock(UNDER_STATION, Blocks.CHEST);
            helper.succeedWhen(() -> {
                if (packagesIn(helper, UNDER_STATION, "Depot") != 1)
                    helper.fail("The station has not dropped its Depot package", UNDER_STATION);
                helper.assertBlockProperty(STATION, PneumaticStationBlock.POWER, 0);
                helper.assertBlockProperty(lamp, RedstoneLampBlock.LIT, false);
            });
        });
    }

    /** A package dropping out of the door gives a 2 redstone tick pulse of 15. */
    @GameTest(template = "empty_7x3x3", timeoutTicks = 300)
    public static void ejectionPulsesFullSignal(GameTestHelper helper) {
        helper.setBlock(UNDER_STATION, Blocks.CHEST);
        PneumaticStationBlockEntity station = buildRun(helper, Direction.DOWN);
        setFilter(station, "Depot");
        int[] powered = recordPower(helper);
        send(helper, box("Depot"));

        helper.succeedWhen(() -> {
            if (packagesIn(helper, UNDER_STATION, "Depot") != 1)
                helper.fail("The chest under the station has not received the Depot package", UNDER_STATION);
            assertOnePulse(helper, powered, 15);
        });
    }

    /** A package passing through the station gives a 2 redstone tick pulse of 1. */
    @GameTest(template = "empty_7x3x3", timeoutTicks = 300)
    public static void passingPackagePulsesWeakSignal(GameTestHelper helper) {
        PneumaticStationBlockEntity station = buildRun(helper, Direction.DOWN);
        setFilter(station, "Depot");
        int[] powered = recordPower(helper);
        send(helper, box("Home"));

        helper.succeedWhen(() -> {
            if (packagesIn(helper, CHEST_B, "Home") != 1)
                helper.fail("Terminal B has not received the Home package", CHEST_B);
            assertOnePulse(helper, powered, 1);
        });
    }

    /** Counts, each tick, the ticks the station gave each signal strength; index 16 is the strongest seen. */
    private static int[] recordPower(GameTestHelper helper) {
        int[] powered = new int[17];
        helper.onEachTick(() -> {
            int power = helper.getBlockState(STATION).getValue(PneumaticStationBlock.POWER);
            powered[power]++;
            powered[16] = Math.max(powered[16], power);
        });
        return powered;
    }

    /** Checks the station has gone quiet after one pulse of {@code strength} lasting 2 redstone ticks. */
    private static void assertOnePulse(GameTestHelper helper, int[] powered, int strength) {
        if (powered[16] != strength)
            helper.fail("Expected a pulse of " + strength + ", strongest signal was " + powered[16], STATION);
        if (powered[strength] < 3 || powered[strength] > 5)
            helper.fail("Expected a pulse of about 4 game ticks, got " + powered[strength], STATION);
        helper.assertBlockProperty(STATION, PneumaticStationBlock.POWER, 0);
    }

    /**
     * A package waiting in the pipe turns around when terminal A's compressor reverses: A now sucks, so the
     * package goes back to A and into the chest beside it, never reaching B.
     */
    @GameTest(template = "empty_7x3x3", timeoutTicks = 400)
    public static void packageTurnsBackWhenCompressorReverses(GameTestHelper helper) {
        BlockPos chestA = new BlockPos(0, 1, 1);
        helper.setBlock(chestA, Blocks.CHEST);
        helper.setBlock(UNDER_STATION, Blocks.STONE);
        PneumaticStationBlockEntity station = buildRun(helper, Direction.DOWN);
        setFilter(station, "Depot");
        station.setHeld(box("Depot"));
        send(helper, box("Home"));
        PneumaticTerminalBlockEntity terminal = helper.getBlockEntity(TERMINAL_A);

        helper.runAfterDelay(60, () -> {
            if (terminal.journeysInFlight() != 1)
                helper.fail("The Home package should be waiting in the pipe before the reversal", TERMINAL_A);
            CompressorRigs.drive(helper, TERMINAL_A.above().east(), Direction.WEST, -64);
            helper.succeedWhen(() -> {
                if (packagesIn(helper, CHEST_B, "Home") != 0)
                    helper.fail("The Home package kept going to terminal B after the flow reversed", CHEST_B);
                if (packagesIn(helper, chestA, "Home") != 1)
                    helper.fail("The Home package has not come back to terminal A", chestA);
            });
        });
    }

    @GameTest(template = "empty_7x3x3")
    public static void stationCountsAsTwoPipes(GameTestHelper helper) {
        buildRun(helper, Direction.DOWN);
        PneumaticNetwork.Network network = PneumaticNetwork.scan(helper.getLevel(), helper.absolutePos(STATION));
        if (network == null) {
            helper.fail("The station is not part of a run", STATION);
            return;
        }
        if (network.pipes().size() != 5)
            helper.fail("Expected 5 cells in the run, got " + network.pipes().size(), STATION);
        if (network.pipeCount() != 6)
            helper.fail("Expected a tube length of 6 (four pipes and a station counting 2), got "
                    + network.pipeCount(), STATION);
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void wrenchCyclesDoorAroundAxis(GameTestHelper helper) {
        for (Direction.Axis axis : Direction.Axis.values()) {
            BlockState state = ModBlocks.PNEUMATIC_STATION.get().defaultBlockState()
                    .setValue(PneumaticStationBlock.AXIS, axis)
                    .setValue(PneumaticStationBlock.DOOR, PneumaticStationBlock.defaultDoor(axis, Direction.SOUTH));
            Direction start = state.getValue(PneumaticStationBlock.DOOR);
            Set<Direction> seen = new HashSet<>();
            for (int turn = 0; turn < 4; turn++) {
                Direction door = state.getValue(PneumaticStationBlock.DOOR);
                if (door.getAxis() == axis) helper.fail("The door turned onto the pipe axis " + axis);
                seen.add(door);
                state = PneumaticStationBlock.turnDoor(state);
            }
            if (seen.size() != 4) helper.fail("Four turns should visit four sides around " + axis + ", got " + seen);
            if (state.getValue(PneumaticStationBlock.DOOR) != start)
                helper.fail("Four turns should bring the door back to " + start);
        }
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void doorwayJoinsPipeLeadingFromDoor(GameTestHelper helper) {
        BlockPos stationPos = new BlockPos(1, 2, 1);
        BlockPos front = stationPos.south();
        helper.setBlock(stationPos, ModBlocks.PNEUMATIC_STATION.get().defaultBlockState()
                .setValue(PneumaticStationBlock.AXIS, Direction.Axis.X)
                .setValue(PneumaticStationBlock.DOOR, Direction.SOUTH));
        BlockState pipe = ModBlocks.PRESSURIZED_FLUID_PIPE.get().defaultBlockState();

        helper.setBlock(front, pipe.setValue(RotatedPillarBlock.AXIS, Direction.Axis.Z));
        if (!helper.getBlockState(stationPos).getValue(PneumaticStationBlock.DOOR_PIPE))
            helper.fail("A pipe leading away from the door should join the doorway", stationPos);

        helper.setBlock(front, pipe.setValue(RotatedPillarBlock.AXIS, Direction.Axis.X));
        if (helper.getBlockState(stationPos).getValue(PneumaticStationBlock.DOOR_PIPE))
            helper.fail("A pipe lying across the door should not join the doorway", stationPos);

        helper.setBlock(front, Blocks.AIR.defaultBlockState());
        if (helper.getBlockState(stationPos).getValue(PneumaticStationBlock.DOOR_PIPE))
            helper.fail("Removing the pipe should restore the door", stationPos);
        helper.succeed();
    }

    private static int packagesIn(GameTestHelper helper, BlockPos chestPos, String address) {
        if (!(helper.getBlockEntity(chestPos) instanceof ChestBlockEntity chest)) return 0;
        int count = 0;
        for (int slot = 0; slot < chest.getContainerSize(); slot++) {
            ItemStack stack = chest.getItem(slot);
            if (PackageItem.isPackage(stack) && address.equals(PackageItem.getAddress(stack))) count += stack.getCount();
        }
        return count;
    }
}
