package com.jondreich.createpneumatics.gametest;

import com.jondreich.createpneumatics.CreatePneumatics;
import com.jondreich.createpneumatics.block.PneumaticTerminalBlock;
import com.jondreich.createpneumatics.block.entity.PneumaticTerminalBlockEntity;
import com.jondreich.createpneumatics.pneumatic.PneumaticMath;
import com.jondreich.createpneumatics.pneumatic.PneumaticNetwork;
import com.jondreich.createpneumatics.pneumatic.PneumaticTransport;
import com.jondreich.createpneumatics.registry.ModBlocks;
import com.simibubi.create.AllBlocks;
import com.jondreich.createpneumatics.entity.PneumaticPackageEntity;
import com.simibubi.create.content.logistics.box.PackageItem;
import com.simibubi.create.content.logistics.packager.PackagerBlock;
import com.simibubi.create.content.logistics.packager.PackagerBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import java.util.Optional;

@GameTestHolder(CreatePneumatics.MODID)
@PrefixGameTestTemplate(false)
public class PneumaticPackageGameTests {

    /**
     * Full Create logistics integration:
     * source chest -> Packager (creates a blank-address package) -> Terminal A pulls it ->
     * pressurized brass pipes -> Terminal B -> destination Packager unwraps into destination chest.
     */
    @GameTest(template = "empty_7x3x3", timeoutTicks = 800)
    public static void packagerCreatesPackageAndDestinationUnpacksIt(GameTestHelper helper) {
        BlockPos sourceChest = new BlockPos(0, 1, 0);
        BlockPos sourcePackager = new BlockPos(1, 1, 0);
        BlockPos terminalA = new BlockPos(2, 1, 0);
        BlockPos pipe1 = new BlockPos(2, 1, 1);
        BlockPos pipe2 = new BlockPos(3, 1, 1);
        BlockPos pipe3 = new BlockPos(4, 1, 1);
        BlockPos terminalB = new BlockPos(4, 1, 2);
        BlockPos destPackager = new BlockPos(5, 1, 2);
        BlockPos destChest = new BlockPos(6, 1, 2);

        helper.setBlock(sourceChest, Blocks.CHEST);
        helper.setBlock(sourcePackager, AllBlocks.PACKAGER.get().defaultBlockState()
                .setValue(PackagerBlock.FACING, Direction.EAST)
                .setValue(PackagerBlock.POWERED, false));
        helper.setBlock(terminalA, ModBlocks.PNEUMATIC_TERMINAL.get().defaultBlockState()
                .setValue(PneumaticTerminalBlock.FACING, Direction.SOUTH));
        helper.setBlock(pipe1, ModBlocks.PRESSURIZED_FLUID_PIPE.get().defaultBlockState().setValue(net.minecraft.world.level.block.RotatedPillarBlock.AXIS, Direction.Axis.X));
        helper.setBlock(pipe2, ModBlocks.PRESSURIZED_FLUID_PIPE.get().defaultBlockState().setValue(net.minecraft.world.level.block.RotatedPillarBlock.AXIS, Direction.Axis.X));
        helper.setBlock(pipe3, ModBlocks.PRESSURIZED_FLUID_PIPE.get().defaultBlockState().setValue(net.minecraft.world.level.block.RotatedPillarBlock.AXIS, Direction.Axis.X));
        helper.setBlock(terminalB, ModBlocks.PNEUMATIC_TERMINAL.get().defaultBlockState()
                .setValue(PneumaticTerminalBlock.FACING, Direction.NORTH));
        helper.setBlock(destPackager, AllBlocks.PACKAGER.get().defaultBlockState()
                .setValue(PackagerBlock.FACING, Direction.WEST)
                .setValue(PackagerBlock.POWERED, false));
        helper.setBlock(destChest, Blocks.CHEST);

        ServerLevel level = helper.getLevel();
        ChestBlockEntity sourceChestBe = helper.getBlockEntity(sourceChest);
        sourceChestBe.setItem(0, new ItemStack(Items.IRON_INGOT, 2));
        sourceChestBe.setItem(1, new ItemStack(Items.GOLD_INGOT, 1));

        PneumaticNetwork.Network network = PneumaticNetwork.scan(level, helper.absolutePos(pipe1));
        if (network == null || network.pipeCount() != 3)
            helper.fail("Expected a 3-pipe run, got " + (network == null ? "null" : network.pipeCount()), pipe1);
        CompressorRigs.onTop(helper, terminalA, 64, false);

        PackagerBlockEntity sourcePackagerBe = helper.getBlockEntity(sourcePackager);
        // Give the packager a couple of ticks to initialize its inventory capability, then mimic
        // the redstone activation that triggers package creation.
        helper.runAfterDelay(5, () -> {
            sourcePackagerBe.activate();
            if (sourcePackagerBe.heldBox.isEmpty() || !PackageItem.isPackage(sourcePackagerBe.heldBox))
                helper.fail("Source packager did not create a Create package from the chest contents",
                        sourcePackager);
        });

        helper.succeedWhen(() -> {
            ChestBlockEntity dest = helper.getBlockEntity(destChest);
            if (dest == null) helper.fail("Destination chest missing", destChest);
            if (countChestItem(dest, Items.IRON_INGOT) < 2)
                helper.fail("Destination chest has not received the iron ingots yet", destChest);
            if (countChestItem(dest, Items.GOLD_INGOT) < 1)
                helper.fail("Destination chest has not received the gold ingot yet", destChest);
            if (countChestPackages(dest) != 0)
                helper.fail("Destination packager should unwrap the package rather than insert it", destChest);

            ChestBlockEntity source = helper.getBlockEntity(sourceChest);
            if (source == null) helper.fail("Source chest missing", sourceChest);
            if (countChestItem(source, Items.IRON_INGOT) != 0 || countChestItem(source, Items.GOLD_INGOT) != 0)
                helper.fail("Source chest still holds items that should have been packed", sourceChest);
        });
    }

    /**
     * Terminals have no address filter: packages addressed "b" and "c" both go to the nearer
     * terminal C, and the farther terminal B receives neither.
     */
    @GameTest(template = "empty_7x3x3", timeoutTicks = 400)
    public static void packagesGoToNearestTerminalWhateverTheirAddress(GameTestHelper helper) {
        BlockPos terminalA = new BlockPos(0, 1, 1);
        BlockPos pipe1 = new BlockPos(1, 1, 1);
        BlockPos pipe2 = new BlockPos(2, 1, 1);
        BlockPos pipe3 = new BlockPos(3, 1, 1);
        BlockPos pipe4 = new BlockPos(4, 1, 1);
        BlockPos pipe5 = new BlockPos(5, 1, 1);
        BlockPos terminalC = new BlockPos(2, 1, 0);
        BlockPos chestC = new BlockPos(3, 1, 0);
        BlockPos terminalB = new BlockPos(5, 1, 2);
        BlockPos chestB = new BlockPos(6, 1, 2);

        helper.setBlock(terminalA, ModBlocks.PNEUMATIC_TERMINAL.get().defaultBlockState()
                .setValue(PneumaticTerminalBlock.FACING, Direction.EAST));
        helper.setBlock(pipe1, ModBlocks.PRESSURIZED_FLUID_PIPE.get().defaultBlockState().setValue(net.minecraft.world.level.block.RotatedPillarBlock.AXIS, Direction.Axis.X));
        helper.setBlock(pipe2, ModBlocks.PRESSURIZED_FLUID_PIPE.get().defaultBlockState().setValue(net.minecraft.world.level.block.RotatedPillarBlock.AXIS, Direction.Axis.X));
        helper.setBlock(pipe3, ModBlocks.PRESSURIZED_FLUID_PIPE.get().defaultBlockState().setValue(net.minecraft.world.level.block.RotatedPillarBlock.AXIS, Direction.Axis.X));
        helper.setBlock(pipe4, ModBlocks.PRESSURIZED_FLUID_PIPE.get().defaultBlockState().setValue(net.minecraft.world.level.block.RotatedPillarBlock.AXIS, Direction.Axis.X));
        helper.setBlock(pipe5, ModBlocks.PRESSURIZED_FLUID_PIPE.get().defaultBlockState().setValue(net.minecraft.world.level.block.RotatedPillarBlock.AXIS, Direction.Axis.X));
        helper.setBlock(terminalC, ModBlocks.PNEUMATIC_TERMINAL.get().defaultBlockState()
                .setValue(PneumaticTerminalBlock.FACING, Direction.SOUTH));
        helper.setBlock(chestC, Blocks.CHEST);
        helper.setBlock(terminalB, ModBlocks.PNEUMATIC_TERMINAL.get().defaultBlockState()
                .setValue(PneumaticTerminalBlock.FACING, Direction.NORTH));
        helper.setBlock(chestB, Blocks.CHEST);

        ServerLevel level = helper.getLevel();
        PneumaticNetwork.Network network = PneumaticNetwork.scan(level, helper.absolutePos(pipe1));
        if (network == null || network.pipeCount() != 5)
            helper.fail("Expected a 5-pipe run, got " + (network == null ? "null" : network.pipeCount()), pipe1);
        CompressorRigs.onTop(helper, terminalA, 64, false);

        PneumaticTerminalBlockEntity beA = helper.getBlockEntity(terminalA);

        ItemStack bPackage = PackageItem.containing(List.of(new ItemStack(Items.IRON_INGOT, 1)));
        PackageItem.addAddress(bPackage, "b");
        ItemStack cPackage = PackageItem.containing(List.of(new ItemStack(Items.GOLD_INGOT, 1)));
        PackageItem.addAddress(cPackage, "c");
        // The terminal now has a single door slot, so queue the c-addressed package after the
        // b-addressed one has left the slot.
        beA.getItemHandler(null).setStackInSlot(0, bPackage);
        boolean[] cQueued = {false};

        helper.succeedWhen(() -> {
            if (!cQueued[0]) {
                if (!beA.getItemHandler(null).getStackInSlot(0).isEmpty()) return;
                beA.getItemHandler(null).setStackInSlot(0, cPackage);
                cQueued[0] = true;
                return;
            }
            if (!beA.getItemHandler(null).getStackInSlot(0).isEmpty())
                helper.fail("Source terminal still holds its package", terminalA);

            ChestBlockEntity chestBBe = helper.getBlockEntity(chestB);
            ChestBlockEntity chestCBe = helper.getBlockEntity(chestC);
            if (chestBBe == null || chestCBe == null) helper.fail("Destination chest missing");

            if (countChestPackageAddress(chestCBe, "b") != 1 || countChestPackageAddress(chestCBe, "c") != 1)
                helper.fail("Nearer terminal C should receive both packages", chestC);
            if (countChestPackages(chestBBe) != 0)
                helper.fail("Farther terminal B should receive nothing", chestB);
        });
    }

    /**
     * PneumaticTransport.launch rejects non-package payloads, launches at the live run speed, and spawns a
     * single PneumaticPackageEntity visual that is removed on discard. Launching consumes no stored air.
     */
    @GameTest(template = "empty_7x3x3", timeoutTicks = 100)
    public static void transportLaunchRejectsNonPackagesAndSpawnsSinglePackageVisual(GameTestHelper helper) {
        BlockPos source = new BlockPos(1, 1, 1);
        BlockPos pipe1 = new BlockPos(2, 1, 1);
        BlockPos pipe2 = new BlockPos(3, 1, 1);
        BlockPos pipe3 = new BlockPos(4, 1, 1);
        BlockPos dest = new BlockPos(5, 1, 1);

        helper.setBlock(source, ModBlocks.PNEUMATIC_TERMINAL.get().defaultBlockState()
                .setValue(PneumaticTerminalBlock.FACING, Direction.EAST));
        helper.setBlock(pipe1, ModBlocks.PRESSURIZED_FLUID_PIPE.get().defaultBlockState().setValue(net.minecraft.world.level.block.RotatedPillarBlock.AXIS, Direction.Axis.X));
        helper.setBlock(pipe2, ModBlocks.PRESSURIZED_FLUID_PIPE.get().defaultBlockState().setValue(net.minecraft.world.level.block.RotatedPillarBlock.AXIS, Direction.Axis.X));
        helper.setBlock(pipe3, ModBlocks.PRESSURIZED_FLUID_PIPE.get().defaultBlockState().setValue(net.minecraft.world.level.block.RotatedPillarBlock.AXIS, Direction.Axis.X));
        helper.setBlock(dest, ModBlocks.PNEUMATIC_TERMINAL.get().defaultBlockState()
                .setValue(PneumaticTerminalBlock.FACING, Direction.WEST));
        CompressorRigs.onTop(helper, source, 64, false);

        ServerLevel level = helper.getLevel();
        BlockPos absSource = helper.absolutePos(source);
        BlockPos absDest = helper.absolutePos(dest);
        PneumaticNetwork.Network network = PneumaticNetwork.scan(level, helper.absolutePos(pipe1));
        if (network == null || network.pipeCount() != 3)
            helper.fail("Expected a 3-pipe run, got " + (network == null ? "null" : network.pipeCount()), pipe1);

        Optional<PneumaticNetwork.Route> routeOpt = PneumaticNetwork.findRoute(
                level, absSource, pos -> pos.equals(absDest));
        if (routeOpt.isEmpty() || routeOpt.get().blocks() != 3)
            helper.fail("Expected a 3-block route to the destination terminal");
        PneumaticNetwork.Route route = routeOpt.get();
        double expectedSpeed = PneumaticMath.carrierSpeed(64, 3);

        helper.runAfterDelay(5, () -> {
            Optional<PneumaticTransport.Journey> nonPackage = PneumaticTransport.launch(
                    level, absSource, route, new ItemStack(Items.IRON_INGOT, 2));
            if (nonPackage.isPresent())
                helper.fail("PneumaticTransport.launch should reject a non-package payload");

            Optional<PneumaticTransport.Journey> empty = PneumaticTransport.launch(
                    level, absSource, route, ItemStack.EMPTY);
            if (empty.isPresent())
                helper.fail("PneumaticTransport.launch should reject an empty payload");

            if (countPackageEntitiesNear(level, absSource, "visual") != 0)
                helper.fail("Rejected launches must not spawn a visual");

            ItemStack box = PackageItem.containing(List.of(new ItemStack(Items.DIAMOND, 1)));
            PackageItem.addAddress(box, "visual");
            Optional<PneumaticTransport.Journey> launched = PneumaticTransport.launch(level, absSource, route, box);
            if (launched.isEmpty()) {
                helper.fail("PneumaticTransport.launch should accept a package payload with 64 RPM over 3 blocks");
                return;
            }
            PneumaticTransport.Journey journey = launched.get();
            if (Math.abs(journey.speedBlocksPerSecond() - expectedSpeed) > 1.0e-6)
                helper.fail("Journey speed " + journey.speedBlocksPerSecond()
                        + " should match live run speed " + expectedSpeed);
            if (!PackageItem.isPackage(journey.payload()) || !"visual".equals(PackageItem.getAddress(journey.payload())))
                helper.fail("Journey payload should be the launched package");

            int entityId = journey.carrierEntityId();
            if (entityId < 0) helper.fail("Journey did not spawn a carrier visual");
            Entity visual = level.getEntity(entityId);
            if (!(visual instanceof PneumaticPackageEntity packageEntity)) {
                helper.fail("Journey visual should be a PneumaticPackageEntity");
            } else if (!"visual".equals(PackageItem.getAddress(packageEntity.getBox()))) {
                helper.fail("PneumaticPackageEntity visual should carry the launched package");
            }
            if (countPackageEntitiesNear(level, absSource, "visual") != 1)
                helper.fail("Expected exactly one visual package entity for the journey");

            if (journey.hasClearedFirstSegment())
                helper.fail("A newly launched journey should still occupy the first segment");
            // At 2*sqrt(64/3) ~= 9.24 blocks/s each tick advances ~0.46 blocks: two ticks still in block 1.
            if (journey.tick(level) || journey.tick(level))
                helper.fail("Journey should not finish within two ticks on a 3-block route");
            if (journey.hasClearedFirstSegment())
                helper.fail("After ~0.92 blocks the journey should still occupy the first segment");
            if (journey.tick(level))
                helper.fail("Journey should not finish after ~1.39 blocks on a 3-block route");
            if (!journey.hasClearedFirstSegment())
                helper.fail("After more than one block the journey should have cleared the first segment");

            journey.discard(level);
            Entity remaining = level.getEntity(entityId);
            if (remaining != null && !remaining.isRemoved())
                helper.fail("Discarding a journey should remove its visual carrier");

            helper.succeed();
        });
    }

    /**
     * Live congestion: with a slow 5-block run (5 RPM supply -> 2 blocks/s base), two packages in the tube
     * slow both to 2/sqrt(2) blocks/s, and packagesInTube reports both.
     */
    @GameTest(template = "empty_7x3x3", timeoutTicks = 200)
    public static void liveSpeedSlowsWithPackagesInTube(GameTestHelper helper) {
        BlockPos source = new BlockPos(0, 1, 1);
        BlockPos dest = new BlockPos(6, 1, 1);
        for (int x = 1; x <= 5; x++) {
            helper.setBlock(new BlockPos(x, 1, 1), ModBlocks.PRESSURIZED_FLUID_PIPE.get().defaultBlockState()
                    .setValue(net.minecraft.world.level.block.RotatedPillarBlock.AXIS, Direction.Axis.X));
        }
        helper.setBlock(source, ModBlocks.PNEUMATIC_TERMINAL.get().defaultBlockState()
                .setValue(PneumaticTerminalBlock.FACING, Direction.EAST)
                .setValue(PneumaticTerminalBlock.FRONT, Direction.NORTH));
        helper.setBlock(dest, ModBlocks.PNEUMATIC_TERMINAL.get().defaultBlockState()
                .setValue(PneumaticTerminalBlock.FACING, Direction.WEST)
                .setValue(PneumaticTerminalBlock.FRONT, Direction.NORTH));
        CompressorRigs.onTop(helper, source, 5, false);

        PneumaticTerminalBlockEntity sourceBe = helper.getBlockEntity(source);
        ServerLevel level = helper.getLevel();
        PneumaticNetwork.Network network = PneumaticNetwork.scan(level, helper.absolutePos(new BlockPos(1, 1, 1)));
        if (network == null || network.pipeCount() != 5)
            helper.fail("Expected a 5-pipe run, got " + (network == null ? "null" : network.pipeCount()));

        sourceBe.getItemHandler(null).setStackInSlot(0, box("first"));
        boolean[] secondQueued = {false};
        boolean[] sawSecondTick = {false};
        double expectedCongested = PneumaticMath.carrierSpeed(5, 5, 2);
        double expectedSingle = PneumaticMath.carrierSpeed(5, 5, 1);

        helper.succeedWhen(() -> {
            if (!secondQueued[0]) {
                if (!sourceBe.getItemHandler(null).getStackInSlot(0).isEmpty())
                    helper.fail("Waiting for the first package to dispatch");
                sourceBe.getItemHandler(null).setStackInSlot(0, box("second"));
                secondQueued[0] = true;
                // Wait: succeedWhen repeats while an assertion is thrown.
                helper.fail("Second package queued");
            }
            java.util.List<PneumaticTransport.Journey> active = sourceBe.getActiveJourneys();
            if (active.size() < 2)
                helper.fail("Waiting for the second package to enter the tube");
            if (!sawSecondTick[0]) {
                // Wait one more terminal tick so both journeys recompute their live congested speed.
                sawSecondTick[0] = true;
                helper.fail("Waiting one tick for live speed update");
            }
            if (PneumaticNetwork.packagesInTube(level, network) != 2)
                helper.fail("packagesInTube should report 2 packages, got "
                        + PneumaticNetwork.packagesInTube(level, network));
            for (PneumaticTransport.Journey journey : active) {
                if (Math.abs(journey.speedBlocksPerSecond() - expectedCongested) > 0.05)
                    helper.fail("Expected congested speed " + expectedCongested + " for 2 packages, got "
                            + journey.speedBlocksPerSecond());
            }
            if (Math.abs(expectedCongested - expectedSingle / Math.sqrt(2)) > 1.0e-9)
                helper.fail("Expected two packages to move at base/sqrt(2)");
        });
    }

    private static ItemStack box(String address) {
        ItemStack box = PackageItem.containing(List.of(new ItemStack(Items.IRON_INGOT, 1)));
        PackageItem.addAddress(box, address);
        return box;
    }

    private static int countChestPackages(ChestBlockEntity chest) {
        int count = 0;
        for (int slot = 0; slot < chest.getContainerSize(); slot++) {
            ItemStack stack = chest.getItem(slot);
            if (PackageItem.isPackage(stack)) count += stack.getCount();
        }
        return count;
    }

    private static int countChestPackageAddress(ChestBlockEntity chest, String address) {
        int count = 0;
        for (int slot = 0; slot < chest.getContainerSize(); slot++) {
            ItemStack stack = chest.getItem(slot);
            if (PackageItem.isPackage(stack) && address.equals(PackageItem.getAddress(stack)))
                count += stack.getCount();
        }
        return count;
    }

    private static int countChestItem(ChestBlockEntity chest, Item item) {
        int count = 0;
        for (int slot = 0; slot < chest.getContainerSize(); slot++) {
            ItemStack stack = chest.getItem(slot);
            if (stack.is(item)) count += stack.getCount();
        }
        return count;
    }

    private static int countPackageEntitiesNear(ServerLevel level, BlockPos absPos, String address) {
        AABB area = new AABB(absPos).inflate(2);
        int count = 0;
        for (PneumaticPackageEntity entity : level.getEntitiesOfClass(PneumaticPackageEntity.class, area)) {
            if (address.equals(PackageItem.getAddress(entity.getBox()))) count++;
        }
        return count;
    }
}
