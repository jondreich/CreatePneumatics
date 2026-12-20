package com.jondreich.createpneumatics.ponder;

import com.jondreich.createpneumatics.block.PneumaticCompressorBlock;
import com.jondreich.createpneumatics.block.PneumaticGaugeBlock;
import com.jondreich.createpneumatics.block.PneumaticStationBlock;
import com.jondreich.createpneumatics.block.PneumaticTerminalBlock;
import com.jondreich.createpneumatics.block.PressurizedFluidPipeBlock;
import com.jondreich.createpneumatics.block.entity.PneumaticGaugeBlockEntity;
import com.jondreich.createpneumatics.block.entity.PneumaticGaugeBlockEntity.Travel;
import com.jondreich.createpneumatics.block.entity.PneumaticStationBlockEntity;
import com.jondreich.createpneumatics.block.entity.StationFilterSlot;
import com.jondreich.createpneumatics.block.entity.PneumaticTerminalBlockEntity;
import com.jondreich.createpneumatics.entity.PneumaticPackageEntity;
import com.jondreich.createpneumatics.registry.ModBlocks;
import com.jondreich.createpneumatics.registry.ModEntities;
import com.simibubi.create.AllBlocks;
import com.simibubi.create.AllItems;
import com.simibubi.create.content.logistics.box.PackageItem;
import com.simibubi.create.content.logistics.box.PackageStyles;
import com.simibubi.create.content.logistics.packager.PackagerBlock;
import com.simibubi.create.foundation.ponder.CreateSceneBuilder;
import net.createmod.catnip.math.Pointing;
import net.createmod.ponder.api.element.ElementLink;
import net.createmod.ponder.api.element.EntityElement;
import net.createmod.ponder.api.registration.PonderSceneRegistrationHelper;
import net.createmod.ponder.api.scene.SceneBuilder;
import net.createmod.ponder.api.scene.SceneBuildingUtil;
import net.createmod.ponder.api.scene.Selection;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.Vec3;

/**
 * Ponder tutorial scenes for the pneumatic blocks. The schematics only provide the checkerboard
 * base plate and scene bounds; every machine is placed in code at tick 0. Ponder levels are
 * client-side, so gauge pointers are driven by setting the shown supply, tube length and travel on the gauge
 * and the displayed package is a {@link PneumaticPackageEntity} animated along the tube.
 */
public final class PneumaticPonderScenes {
    private PneumaticPonderScenes() {}

    public static void register(PonderSceneRegistrationHelper<ResourceLocation> helper) {
        helper.forComponents(ModBlocks.PNEUMATIC_COMPRESSOR.getId())
                .addStoryBoard("pneumatic/compressor", PneumaticPonderScenes::compressor,
                        PneumaticPonderTags.PNEUMATICS);
        helper.forComponents(ModBlocks.PNEUMATIC_GAUGE.getId())
                .addStoryBoard("pneumatic/gauge", PneumaticPonderScenes::gauge,
                        PneumaticPonderTags.PNEUMATICS);
        helper.forComponents(ModBlocks.PRESSURIZED_FLUID_PIPE.getId())
                .addStoryBoard("pneumatic/pipe", PneumaticPonderScenes::pipe,
                        PneumaticPonderTags.PNEUMATICS);
        helper.forComponents(ModBlocks.PNEUMATIC_STATION.getId())
                .addStoryBoard("pneumatic/station", PneumaticPonderScenes::station,
                        PneumaticPonderTags.PNEUMATICS);
        helper.forComponents(ModBlocks.PNEUMATIC_TERMINAL.getId())
                .addStoryBoard("pneumatic/terminal", PneumaticPonderScenes::terminal,
                        PneumaticPonderTags.PNEUMATICS);
    }

    // ---- states -----------------------------------------------------------------------------

    private static BlockState pipe(Direction.Axis axis, boolean negative, boolean positive) {
        return ModBlocks.PRESSURIZED_FLUID_PIPE.get().defaultBlockState()
                .setValue(RotatedPillarBlock.AXIS, axis)
                .setValue(PressurizedFluidPipeBlock.NEGATIVE, negative)
                .setValue(PressurizedFluidPipeBlock.POSITIVE, positive);
    }

    /** A compressor coupled onto the terminal its cylinder points at; {@code shaftX} only matters when vertical. */
    private static BlockState compressor(Direction facing, boolean shaftX) {
        return ModBlocks.PNEUMATIC_COMPRESSOR.get().defaultBlockState()
                .setValue(PneumaticCompressorBlock.FACING, facing)
                .setValue(PneumaticCompressorBlock.SHAFT_X, shaftX)
                .setValue(PneumaticCompressorBlock.CONNECTED, true);
    }

    /** An upright terminal with its pipe on {@code facing} and its door toward the Ponder camera (north). */
    private static BlockState terminal(Direction facing) {
        return ModBlocks.PNEUMATIC_TERMINAL.get().defaultBlockState()
                .setValue(PneumaticTerminalBlock.FACING, facing)
                .setValue(PneumaticTerminalBlock.FRONT, Direction.NORTH)
                .setValue(PneumaticTerminalBlock.CONNECTED, true);
    }

    /** Ponder places blocks without neighbour updates, so open the Packager port by hand. */
    private static BlockState withPort(BlockState terminal, Direction side) {
        return terminal.setValue(PneumaticTerminalBlock.PORTS.get(side), true);
    }

    private static BlockState gauge(Direction.Axis axis) {
        return ModBlocks.PNEUMATIC_GAUGE.get().defaultBlockState()
                .setValue(PneumaticGaugeBlock.AXIS, axis);
    }

    private static BlockState motor(Direction facing) {
        return AllBlocks.CREATIVE_MOTOR.getDefaultState()
                .setValue(BlockStateProperties.FACING, facing);
    }

    private static BlockState packager(Direction facing) {
        return AllBlocks.PACKAGER.getDefaultState()
                .setValue(BlockStateProperties.FACING, facing)
                .setValue(PackagerBlock.POWERED, false);
    }

    // ---- helpers ----------------------------------------------------------------------------

    /** A pipe run along x at z=3 from x=1 to 5, with a gauge in it at x=4. */
    private static void placeRunWithGauge(CreateSceneBuilder scene, SceneBuildingUtil util) {
        for (int x = 1; x <= 5; x++) {
            placeBox(scene, util, x, 1, 3, x == 4 ? gauge(Direction.Axis.X)
                    : pipe(Direction.Axis.X, x > 1 && x != 5, x < 3));
        }
    }

    private static void placeBox(CreateSceneBuilder scene, SceneBuildingUtil util, int x, int y, int z, BlockState state) {
        BlockPos pos = util.grid().at(x, y, z);
        scene.world().setBlocks(util.select().position(pos), state, false);
    }

    private static void show(CreateSceneBuilder scene, SceneBuildingUtil util, int x, int y, int z) {
        show(scene, util, x, y, z, Direction.DOWN);
    }

    private static void show(CreateSceneBuilder scene, SceneBuildingUtil util, int x, int y, int z, Direction direction) {
        scene.world().showSection(util.select().position(x, y, z), direction);
    }

    private static void showRun(CreateSceneBuilder scene, SceneBuildingUtil util, int x1, int y, int z1, int x2, Direction direction) {
        scene.world().showSection(util.select().fromTo(x1, y, z1, x2, y, z1), direction);
    }

    private static void basePlate(CreateSceneBuilder scene, int size) {
        scene.configureBasePlate(0, 0, size);
        scene.showBasePlate();
        scene.idle(5);
    }

    /** Plays the terminal's door swing, as a dispatch or delivery does in the world. */
    private static void openDoor(CreateSceneBuilder scene, BlockPos pos) {
        scene.world().modifyBlockEntity(pos, PneumaticTerminalBlockEntity.class,
                be -> be.triggerEvent(PneumaticTerminalBlockEntity.DOOR_EVENT, 0));
    }

    /** Animates a package box along the tube from block x {@code fromX} to {@code toX} at height y, row z. */
    private static void sendPackage(CreateSceneBuilder scene, String address, double fromX, double toX, int y, int z) {
        ItemStack box = PackageStyles.getDefaultBox();
        PackageItem.addAddress(box, address);
        ElementLink<EntityElement> pkg = scene.world().createEntity(level -> {
            PneumaticPackageEntity entity = new PneumaticPackageEntity(ModEntities.PNEUMATIC_PACKAGE.get(), level);
            entity.setBox(box);
            entity.setPos(fromX, y + 0.5, z + 0.5);
            entity.setNoGravity(true);
            return entity;
        });
        for (int i = 1; i <= 24; i++) {
            final double x = fromX + i * ((toX - fromX) / 24.0);
            scene.world().modifyEntity(pkg, entity -> entity.setPos(x, y + 0.5, z + 0.5));
            scene.idle(2);
        }
        scene.world().modifyEntity(pkg, Entity::discard);
    }

    /** Sets the supply RPM, tube length and travel a gauge shows; its pointer then eases there. */
    private static void setGauge(CreateSceneBuilder scene, BlockPos pos, double supplyRpm, int tubeLength,
                                Travel travel) {
        scene.world().modifyBlockEntity(pos, PneumaticGaugeBlockEntity.class,
                be -> be.setDisplayedRun(supplyRpm, tubeLength, travel));
    }

    // ---- scenes -----------------------------------------------------------------------------

    public static void compressor(SceneBuilder builder, SceneBuildingUtil util) {
        CreateSceneBuilder scene = new CreateSceneBuilder(builder);
        scene.title("pneumatic_compressor", "Compressing Air with Pneumatic Compressors");
        basePlate(scene, 7);

        BlockPos sourcePos = util.grid().at(1, 1, 3);
        BlockPos destPos = util.grid().at(6, 1, 3);
        BlockPos compPos = util.grid().at(1, 2, 3);
        Selection kinetic = util.select().fromTo(0, 2, 3, 1, 2, 3);

        // Two terminals on a run; the compressor stands on the left terminal, cylinder down,
        // with the motor driving its shaft from the west.
        placeBox(scene, util, 1, 1, 3, terminal(Direction.EAST));
        for (int x = 2; x <= 5; x++) {
            placeBox(scene, util, x, 1, 3, pipe(Direction.Axis.X, x > 2, x < 5));
        }
        placeBox(scene, util, 6, 1, 3, terminal(Direction.WEST));
        placeBox(scene, util, 1, 2, 3, compressor(Direction.DOWN, true));
        placeBox(scene, util, 0, 2, 3, motor(Direction.EAST));
        scene.world().setKineticSpeed(kinetic, 0);

        show(scene, util, 1, 1, 3);
        showRun(scene, util, 2, 1, 3, 5, Direction.DOWN);
        show(scene, util, 6, 1, 3);
        scene.idle(10);
        show(scene, util, 1, 2, 3);
        scene.idle(10);

        scene.overlay().showText(80)
                .attachKeyFrame()
                .placeNearTarget()
                .pointAt(util.vector().blockSurface(compPos, Direction.DOWN))
                .text("Place the Pneumatic Compressor against a Pneumatic Terminal: on top, below, or a side free of its door and pipe");
        scene.idle(85);

        show(scene, util, 0, 2, 3, Direction.EAST);
        scene.idle(10);
        scene.world().setKineticSpeed(kinetic, 64);
        scene.effects().indicateSuccess(compPos);
        scene.overlay().showText(75)
                .attachKeyFrame()
                .placeNearTarget()
                .pointAt(util.vector().blockSurface(compPos, Direction.WEST))
                .text("Drive it with a shaft from either side, and leave air beside one of its small intake ports");
        scene.idle(80);

        scene.overlay().showText(70)
                .attachKeyFrame()
                .placeNearTarget()
                .pointAt(util.vector().centerOf(3, 1, 3))
                .text("Turning forwards, it pushes: its terminal sends packages");
        openDoor(scene, sourcePos);
        sendPackage(scene, "Depot", 2.25, 6.25, 1, 3);
        openDoor(scene, destPos);
        scene.idle(15);

        scene.world().setKineticSpeed(kinetic, -64);
        scene.effects().indicateSuccess(compPos);
        scene.idle(5);
        scene.overlay().showText(70)
                .attachKeyFrame()
                .placeNearTarget()
                .pointAt(util.vector().centerOf(3, 1, 3))
                .text("Reversed, it sucks: its terminal receives packages");
        openDoor(scene, destPos);
        sendPackage(scene, "Home", 5.75, 1.75, 1, 3);
        openDoor(scene, sourcePos);
        scene.idle(15);

        scene.world().setKineticSpeed(kinetic, -128);
        scene.idle(5);
        scene.overlay().showText(75)
                .attachKeyFrame()
                .placeNearTarget()
                .pointAt(util.vector().topOf(compPos))
                .text("Each compressor adds up to 256 RPM to the run's supply; more RPM or more compressors mean faster packages");
        scene.idle(75);

        scene.markAsFinished();
    }

    public static void gauge(SceneBuilder builder, SceneBuildingUtil util) {
        CreateSceneBuilder scene = new CreateSceneBuilder(builder);
        scene.title("pneumatic_gauge", "Reading Travel with Pneumatic Gauges");
        basePlate(scene, 7);

        BlockPos compPos = util.grid().at(0, 2, 3);
        BlockPos gaugePos = util.grid().at(4, 1, 3);
        Selection kinetic = util.select().fromTo(0, 2, 3, 0, 2, 4);

        placeBox(scene, util, 0, 1, 3, terminal(Direction.EAST));
        placeBox(scene, util, 0, 2, 3, compressor(Direction.DOWN, false));
        placeBox(scene, util, 0, 2, 4, motor(Direction.NORTH));
        placeBox(scene, util, 6, 1, 3, terminal(Direction.WEST));
        placeRunWithGauge(scene, util);
        scene.world().setKineticSpeed(kinetic, 0);

        show(scene, util, 0, 1, 3);
        showRun(scene, util, 1, 1, 3, 3, Direction.DOWN);
        show(scene, util, 5, 1, 3);
        show(scene, util, 6, 1, 3);
        show(scene, util, 0, 2, 3);
        show(scene, util, 0, 2, 4);
        scene.idle(10);
        show(scene, util, 4, 1, 3);
        scene.idle(10);

        scene.overlay().showText(75)
                .attachKeyFrame()
                .placeNearTarget()
                .pointAt(util.vector().topOf(gaugePos))
                .text("Place a Pneumatic Gauge in a pipe run; packages pass straight through it");
        scene.idle(80);

        scene.overlay().showText(95)
                .attachKeyFrame()
                .placeNearTarget()
                .pointAt(util.vector().blockSurface(gaugePos, Direction.NORTH))
                .text("Its pointer slides towards where packages travel, further the faster they go");
        scene.idle(10);
        scene.effects().indicateSuccess(compPos);
        // This run is 5 tube blocks long: supply / 5 is the air per block that sets speed.
        for (int rpm : new int[] {32, 64, 128}) {
            scene.world().setKineticSpeed(kinetic, rpm);
            setGauge(scene, gaugePos, Math.abs(rpm), 5, Travel.FORWARD);
            scene.idle(25);
        }
        scene.idle(15);

        scene.world().setKineticSpeed(kinetic, -64);
        scene.effects().indicateSuccess(compPos);
        setGauge(scene, gaugePos, 64, 5, Travel.BACK);
        scene.overlay().showText(95)
                .attachKeyFrame()
                .placeNearTarget()
                .pointAt(util.vector().blockSurface(gaugePos, Direction.NORTH))
                .text("Reverse the compressor and it swings the other way; stop it and it returns to the centre");
        scene.idle(45);
        scene.world().setKineticSpeed(kinetic, 0);
        setGauge(scene, gaugePos, 0, 5, Travel.NONE);
        scene.idle(55);

        scene.world().setKineticSpeed(kinetic, -96);
        setGauge(scene, gaugePos, 96, 5, Travel.BACK);
        scene.overlay().showText(75)
                .attachKeyFrame()
                .placeNearTarget()
                .pointAt(util.vector().topOf(gaugePos))
                .text("Look at it with Engineer's Goggles for the exact supply, tube length, air per block and speed");
        scene.idle(75);

        scene.markAsFinished();
    }

    public static void pipe(SceneBuilder builder, SceneBuildingUtil util) {
        CreateSceneBuilder scene = new CreateSceneBuilder(builder);
        scene.title("pressurized_fluid_pipe", "Laying Pressurized Fluid Pipes");
        basePlate(scene, 7);

        for (int x = 2; x <= 5; x++) {
            placeBox(scene, util, x, 1, 3, pipe(Direction.Axis.X, x > 2, x < 5));
        }
        placeBox(scene, util, 1, 1, 3, terminal(Direction.EAST));
        placeBox(scene, util, 6, 1, 3, terminal(Direction.WEST));
        placeBox(scene, util, 6, 2, 3, compressor(Direction.DOWN, false));

        showRun(scene, util, 2, 1, 3, 5, Direction.DOWN);
        scene.idle(10);

        scene.overlay().showText(70)
                .attachKeyFrame()
                .placeNearTarget()
                .pointAt(util.vector().centerOf(3, 1, 3))
                .text("Pressurized Fluid Pipes only run straight; they never turn corners");
        scene.idle(75);

        BlockPos turnPos = util.grid().at(3, 1, 3);
        scene.overlay().showControls(util.vector().topOf(turnPos), Pointing.DOWN, 40)
                .rightClick()
                .withItem(AllItems.WRENCH.asStack());
        scene.idle(7);
        scene.world().modifyBlock(turnPos, state -> pipe(Direction.Axis.Z, false, false), false);
        scene.idle(10);
        scene.overlay().showText(70)
                .attachKeyFrame()
                .placeNearTarget()
                .pointAt(util.vector().centerOf(turnPos))
                .text("Wrench a pipe to turn it; turned crosswise, it leaves the run");
        scene.idle(75);
        scene.world().modifyBlock(turnPos, state -> pipe(Direction.Axis.X, true, true), false);
        scene.idle(10);

        show(scene, util, 1, 1, 3, Direction.EAST);
        show(scene, util, 6, 1, 3, Direction.WEST);
        scene.idle(5);
        show(scene, util, 6, 2, 3);
        scene.idle(10);
        scene.overlay().showText(75)
                .attachKeyFrame()
                .placeNearTarget()
                .pointAt(util.vector().topOf(4, 1, 3))
                .text("Cap each end with a Pneumatic Terminal to send packages along the run");
        scene.idle(75);

        scene.markAsFinished();
    }

    public static void terminal(SceneBuilder builder, SceneBuildingUtil util) {
        CreateSceneBuilder scene = new CreateSceneBuilder(builder);
        scene.title("pneumatic_terminal", "Sending Packages through Pneumatic Terminals");
        basePlate(scene, 9);

        BlockPos sourcePos = util.grid().at(1, 1, 4);
        BlockPos destPos = util.grid().at(7, 1, 4);
        BlockPos packagerPos = util.grid().at(0, 1, 4);
        BlockPos chestPos = util.grid().at(8, 1, 4);
        BlockPos compPos = util.grid().at(1, 2, 4);
        Selection kinetic = util.select().fromTo(1, 2, 4, 1, 2, 5);

        // The Packager sits beside the source terminal with its hatch pointing at it; both
        // doors face the camera, so nothing stands in front of them.
        placeBox(scene, util, 1, 1, 4, withPort(terminal(Direction.EAST), Direction.WEST));
        placeBox(scene, util, 0, 1, 4, packager(Direction.EAST));
        placeBox(scene, util, 7, 1, 4, terminal(Direction.WEST));
        placeBox(scene, util, 8, 1, 4, Blocks.CHEST.defaultBlockState());
        for (int x = 2; x <= 6; x++) {
            placeBox(scene, util, x, 1, 4, pipe(Direction.Axis.X, x > 2, x < 6));
        }
        placeBox(scene, util, 1, 2, 4, compressor(Direction.DOWN, false));
        placeBox(scene, util, 1, 2, 5, motor(Direction.NORTH));
        scene.world().setKineticSpeed(kinetic, 64);

        showRun(scene, util, 2, 1, 4, 6, Direction.DOWN);
        scene.idle(5);
        show(scene, util, 1, 1, 4, Direction.EAST);
        scene.idle(10);

        scene.overlay().showText(80)
                .attachKeyFrame()
                .placeNearTarget()
                .pointAt(util.vector().blockSurface(sourcePos, Direction.EAST))
                .text("A Pneumatic Terminal attaches to the first pipe it touches, on any side but its door");
        scene.idle(85);

        show(scene, util, 0, 1, 4, Direction.EAST);
        scene.idle(10);
        scene.overlay().showText(75)
                .attachKeyFrame()
                .placeNearTarget()
                .pointAt(util.vector().topOf(packagerPos))
                .text("A Packager with its hatch facing the terminal feeds packages into it");
        scene.idle(80);

        show(scene, util, 1, 2, 4);
        show(scene, util, 1, 2, 5);
        show(scene, util, 7, 1, 4);
        show(scene, util, 8, 1, 4);
        scene.idle(10);
        scene.overlay().showText(85)
                .attachKeyFrame()
                .placeNearTarget()
                .pointAt(util.vector().topOf(compPos))
                .text("A compressor sets the direction: pushing, its terminal sends; sucking, it receives");
        scene.idle(90);

        openDoor(scene, sourcePos);
        scene.overlay().showText(100)
                .attachKeyFrame()
                .placeNearTarget()
                .pointAt(util.vector().centerOf(4, 1, 4))
                .text("Packages go to the nearest terminal that can receive them, which unloads them into an adjacent inventory");
        sendPackage(scene, "Depot", 2.25, 6.75, 1, 4);
        openDoor(scene, destPos);
        scene.effects().indicateSuccess(chestPos);
        scene.idle(60);

        scene.markAsFinished();
    }

    public static void station(SceneBuilder builder, SceneBuildingUtil util) {
        CreateSceneBuilder scene = new CreateSceneBuilder(builder);
        scene.title("pneumatic_station", "Dropping Packages with Pneumatic Stations");
        basePlate(scene, 7);

        BlockPos sourcePos = util.grid().at(0, 2, 3);
        BlockPos destPos = util.grid().at(6, 2, 3);
        BlockPos stationPos = util.grid().at(3, 2, 3);
        BlockPos depotPos = util.grid().at(3, 1, 3);
        Selection kinetic = util.select().fromTo(0, 3, 3, 0, 3, 4);

        // A run raised one block, so the station's door can drop onto a depot standing on the floor.
        placeBox(scene, util, 0, 2, 3, terminal(Direction.EAST));
        placeBox(scene, util, 0, 3, 3, compressor(Direction.DOWN, false));
        placeBox(scene, util, 0, 3, 4, motor(Direction.NORTH));
        for (int x = 1; x <= 5; x++) {
            placeBox(scene, util, x, 2, 3, x == 3
                    ? ModBlocks.PNEUMATIC_STATION.get().defaultBlockState()
                            .setValue(PneumaticStationBlock.AXIS, Direction.Axis.X)
                            .setValue(PneumaticStationBlock.DOOR, Direction.DOWN)
                    : pipe(Direction.Axis.X, x != 1 && x != 4, x != 2 && x != 5));
        }
        placeBox(scene, util, 6, 2, 3, terminal(Direction.WEST));
        placeBox(scene, util, 6, 1, 3, Blocks.CHEST.defaultBlockState());
        placeBox(scene, util, 3, 1, 3, AllBlocks.DEPOT.getDefaultState());
        scene.world().setKineticSpeed(kinetic, 64);

        scene.world().showSection(util.select().fromTo(0, 1, 3, 6, 3, 4), Direction.DOWN);
        scene.idle(15);

        scene.overlay().showText(70)
                .attachKeyFrame()
                .placeNearTarget()
                .pointAt(util.vector().centerOf(stationPos))
                .text("A Pneumatic Station sits in a pipe run; packages pass straight through it");
        scene.idle(75);

        Vec3 filterSlot = Vec3.atLowerCornerOf(stationPos)
                .add(StationFilterSlot.offsetFor(ModBlocks.PNEUMATIC_STATION.get().defaultBlockState()
                        .setValue(PneumaticStationBlock.AXIS, Direction.Axis.X)
                        .setValue(PneumaticStationBlock.DOOR, Direction.DOWN)));
        scene.overlay().showFilterSlotInput(filterSlot, Direction.SOUTH, 60);
        scene.idle(10);
        ItemStack filter = new ItemStack(AllItems.PACKAGE_FILTER.get());
        PackageItem.addAddress(filter, "Depot");
        scene.overlay().showControls(filterSlot, Pointing.UP, 40)
                .rightClick()
                .withItem(filter);
        scene.idle(7);
        scene.world().setFilterData(util.select().position(stationPos), PneumaticStationBlockEntity.class, filter);
        scene.overlay().showText(75)
                .attachKeyFrame()
                .placeNearTarget()
                .pointAt(filterSlot)
                .text("Put a Package Filter in its slot to choose which addresses stop here");
        scene.idle(80);

        scene.overlay().showText(80)
                .attachKeyFrame()
                .placeNearTarget()
                .pointAt(util.vector().topOf(depotPos))
                .text("Matching packages drop out of its door, onto a belt or depot, or into an inventory");
        openDoor(scene, sourcePos);
        sendPackage(scene, "Depot", 1.25, 3.5, 2, 3);
        scene.world().modifyBlockEntity(stationPos, PneumaticStationBlockEntity.class,
                be -> be.triggerEvent(PneumaticStationBlockEntity.DOOR_EVENT, 0));
        ItemStack dropped = PackageStyles.getDefaultBox();
        PackageItem.addAddress(dropped, "Depot");
        scene.world().createItemOnBeltLike(depotPos, Direction.UP, dropped);
        scene.idle(30);

        scene.overlay().showText(70)
                .attachKeyFrame()
                .placeNearTarget()
                .pointAt(util.vector().centerOf(4, 2, 3))
                .text("Other packages carry on to the terminal");
        openDoor(scene, sourcePos);
        sendPackage(scene, "Home", 1.25, 5.75, 2, 3);
        openDoor(scene, destPos);
        scene.idle(25);

        scene.overlay().showControls(util.vector().topOf(stationPos), Pointing.DOWN, 40)
                .rightClick()
                .withItem(AllItems.WRENCH.asStack());
        scene.idle(7);
        scene.world().modifyBlock(stationPos, PneumaticStationBlock::turnDoor, false);
        scene.idle(10);
        scene.overlay().showText(85)
                .attachKeyFrame()
                .placeNearTarget()
                .pointAt(util.vector().centerOf(stationPos))
                .text("Wrench it to turn the door; a pipe leading out of the door carries packages on into another run");
        scene.idle(85);

        scene.markAsFinished();
    }
}
