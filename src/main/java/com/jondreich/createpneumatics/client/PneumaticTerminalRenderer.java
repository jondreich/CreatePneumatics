package com.jondreich.createpneumatics.client;

import com.jondreich.createpneumatics.block.PneumaticTerminalBlock;
import com.jondreich.createpneumatics.block.entity.PneumaticTerminalBlockEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import net.createmod.catnip.render.CachedBuffers;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;

/**
 * Draws the terminal's door, hinged on its left edge (seen from the front), swinging outward while
 * a package comes or goes. The door model is authored facing south, like the cabinet body.
 */
public class PneumaticTerminalRenderer implements BlockEntityRenderer<PneumaticTerminalBlockEntity> {
    private static final float HINGE_X = 4 / 16f;
    private static final float HINGE_Z = 14.5f / 16f;

    public PneumaticTerminalRenderer(BlockEntityRendererProvider.Context context) {}

    @Override
    public void render(PneumaticTerminalBlockEntity be, float partialTicks, PoseStack ms, MultiBufferSource buffer,
                       int light, int overlay) {
        BlockState state = be.getBlockState();
        if (!(state.getBlock() instanceof PneumaticTerminalBlock)) return;
        Direction front = state.getValue(PneumaticTerminalBlock.FRONT);
        // A Packager on the door side covers the doorway with its port instead.
        if (state.getValue(PneumaticTerminalBlock.PORTS.get(front))) return;

        float angle = be.getDoorAngle(partialTicks);
        CachedBuffers.partial(PneumaticTerminalClient.DOOR, state)
                // Same turn as the blockstate's y rotation for this front (the body is authored facing south).
                .rotateYCenteredDegrees(-yRotation(front))
                .translate(HINGE_X, 0, HINGE_Z)
                .rotateYDegrees(-angle)
                .translate(-HINGE_X, 0, -HINGE_Z)
                .light(light)
                .renderInto(ms, buffer.getBuffer(RenderType.solid()));
    }

    /** The blockstate y rotation that turns a south-facing model to face {@code front}. */
    static float yRotation(Direction front) {
        return switch (front) {
            case WEST -> 90;
            case NORTH -> 180;
            case EAST -> 270;
            default -> 0;
        };
    }

    @Override
    public AABB getRenderBoundingBox(PneumaticTerminalBlockEntity be) {
        // The open door reaches past the block face.
        return new AABB(be.getBlockPos()).inflate(1);
    }
}
