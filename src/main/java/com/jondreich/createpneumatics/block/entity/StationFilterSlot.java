package com.jondreich.createpneumatics.block.entity;

import com.jondreich.createpneumatics.block.PneumaticStationBlock;
import com.mojang.blaze3d.vertex.PoseStack;
import com.simibubi.create.foundation.blockEntity.behaviour.ValueBoxTransform;
import dev.engine_room.flywheel.lib.transform.TransformStack;
import net.createmod.catnip.math.VecHelper;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/**
 * The station's filter slot, on a small plate tilted 45 degrees across the edge of the body directly above the
 * door, like the smart fluid pipe's. It turns with the door. For a door in a side, "above" is the top edge of
 * that side; a door facing up has the plate on its north edge and one facing down on its south edge, matching
 * how the door itself is drawn.
 */
public class StationFilterSlot extends ValueBoxTransform {
    /** The plate's centre, a quarter pixel out from its face: height above the door's edge, and inset from it. */
    private static final double HEIGHT = 14.68, EDGE = 1.32;

    private static Direction doorOf(BlockState state) {
        return state.hasProperty(PneumaticStationBlock.DOOR)
                ? state.getValue(PneumaticStationBlock.DOOR)
                : Direction.DOWN;
    }

    /** Where the slot sits in a station with this state, in block-local coordinates. */
    public static Vec3 offsetFor(BlockState state) {
        return switch (doorOf(state)) {
            case SOUTH -> VecHelper.voxelSpace(8, HEIGHT, 16 - EDGE);
            case NORTH -> VecHelper.voxelSpace(8, HEIGHT, EDGE);
            case EAST -> VecHelper.voxelSpace(16 - EDGE, HEIGHT, 8);
            case WEST -> VecHelper.voxelSpace(EDGE, HEIGHT, 8);
            case UP -> VecHelper.voxelSpace(8, HEIGHT, EDGE);
            case DOWN -> VecHelper.voxelSpace(8, 16 - HEIGHT, 16 - EDGE);
        };
    }

    @Override
    public Vec3 getLocalOffset(LevelAccessor level, BlockPos pos, BlockState state) {
        return offsetFor(state);
    }

    @Override
    public void rotate(LevelAccessor level, BlockPos pos, BlockState state, PoseStack ms) {
        // Unrotated, the value box faces north: turn it to face out over the plate's edge, then tilt it halfway
        // up (or, under a door facing down, halfway down).
        Direction door = doorOf(state);
        float yRot = switch (door) {
            case NORTH, UP -> 0;
            case SOUTH, DOWN -> 180;
            case EAST -> -90;
            case WEST -> 90;
        };
        TransformStack.of(ms).rotateYDegrees(yRot).rotateXDegrees(door == Direction.DOWN ? -45 : 45);
    }

    @Override
    public float getScale() {
        return 0.4f;
    }
}
