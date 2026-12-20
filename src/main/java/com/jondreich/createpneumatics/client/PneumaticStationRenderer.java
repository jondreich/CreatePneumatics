package com.jondreich.createpneumatics.client;

import com.jondreich.createpneumatics.CreatePneumatics;
import com.jondreich.createpneumatics.block.PneumaticStationBlock;
import com.jondreich.createpneumatics.block.entity.PneumaticStationBlockEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.simibubi.create.foundation.blockEntity.renderer.SmartBlockEntityRenderer;
import dev.engine_room.flywheel.lib.model.baked.PartialModel;
import net.createmod.catnip.render.CachedBuffers;
import net.createmod.catnip.render.SuperByteBuffer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;

/**
 * Draws the station's filter (through Create's smart renderer) and its door, which swings open on its left
 * hinge whenever a package drops out. The door is authored on the south face, as the blockstate's doorway is.
 */
public class PneumaticStationRenderer extends SmartBlockEntityRenderer<PneumaticStationBlockEntity> {
    public static final PartialModel DOOR = PartialModel.of(
            ResourceLocation.fromNamespaceAndPath(CreatePneumatics.MODID, "block/pneumatic_station/door"));

    private static final float HINGE_X = 4 / 16f;
    private static final float HINGE_Z = 15 / 16f;

    public PneumaticStationRenderer(BlockEntityRendererProvider.Context context) {
        super(context);
    }

    /** Registers the door partial; call from the client constructor, before models bake. */
    public static void initPartials() {}

    @Override
    protected void renderSafe(PneumaticStationBlockEntity be, float partialTicks, PoseStack ms, MultiBufferSource buffer,
                              int light, int overlay) {
        super.renderSafe(be, partialTicks, ms, buffer, light, overlay);
        BlockState state = be.getBlockState();
        if (!(state.getBlock() instanceof PneumaticStationBlock)) return;
        // A pipe joined to the doorway replaces the door with a collar.
        if (state.getValue(PneumaticStationBlock.DOOR_PIPE)) return;

        SuperByteBuffer door = CachedBuffers.partial(DOOR, state);
        turnTowards(door, state.getValue(PneumaticStationBlock.DOOR))
                .translate(HINGE_X, 0, HINGE_Z)
                .rotateYDegrees(-be.getDoorAngle(partialTicks))
                .translate(-HINGE_X, 0, -HINGE_Z)
                .light(light)
                .renderInto(ms, buffer.getBuffer(RenderType.solid()));
    }

    /** Applies the same turn the blockstate gives the doorway for this door side (both are authored facing south). */
    static SuperByteBuffer turnTowards(SuperByteBuffer buffer, Direction door) {
        return switch (door) {
            case UP -> buffer.rotateXCenteredDegrees(-90);
            case DOWN -> buffer.rotateXCenteredDegrees(-270);
            case WEST -> buffer.rotateYCenteredDegrees(-90);
            case NORTH -> buffer.rotateYCenteredDegrees(-180);
            case EAST -> buffer.rotateYCenteredDegrees(-270);
            default -> buffer;
        };
    }

    @Override
    public AABB getRenderBoundingBox(PneumaticStationBlockEntity be) {
        // The open door reaches past the block face.
        return new AABB(be.getBlockPos()).inflate(1);
    }
}
