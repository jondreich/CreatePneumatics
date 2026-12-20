package com.jondreich.createpneumatics.client;

import com.jondreich.createpneumatics.CreatePneumatics;
import com.jondreich.createpneumatics.block.PneumaticGaugeBlock;
import com.jondreich.createpneumatics.block.entity.PneumaticGaugeBlockEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.engine_room.flywheel.lib.model.baked.PartialModel;
import net.createmod.catnip.data.Iterate;
import net.createmod.catnip.render.CachedBuffers;
import net.createmod.catnip.render.SuperByteBuffer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Draws a thin radio-dial readout on each exposed side face of the gauge: an amber scale in a brass bezel
 * running along the pipe, with a red pointer. The pointer rests on the centre mark and slides towards the
 * end of the pipe packages travel to, further for faster carriers. On a vertical gauge the strip is turned
 * a quarter, so it runs up the pipe and the pointer slides up or down.
 *
 * <p>The parts are authored on the east face, against the gauge body, as if the pipe ran along z.
 */
public class PneumaticGaugeRenderer implements BlockEntityRenderer<PneumaticGaugeBlockEntity> {
    /** How far the pointer slides from the centre mark at full speed. */
    private static final float MAX_SLIDE = 4 / 16f;

    public static final PartialModel DIAL = partial("dial");
    public static final PartialModel POINTER = partial("pointer");

    public PneumaticGaugeRenderer(BlockEntityRendererProvider.Context context) {}

    /** Registers the partial models; call from the client constructor, before models bake. */
    public static void initPartials() {}

    private static PartialModel partial(String name) {
        return PartialModel.of(ResourceLocation.fromNamespaceAndPath(CreatePneumatics.MODID,
                "block/pneumatic_gauge/" + name));
    }

    @Override
    public void render(PneumaticGaugeBlockEntity be, float partialTicks, PoseStack ms, MultiBufferSource buffer,
                       int light, int overlay) {
        BlockState state = be.getBlockState();
        if (!(state.getBlock() instanceof PneumaticGaugeBlock)) return;

        Direction.Axis axis = state.getValue(PneumaticGaugeBlock.AXIS);
        SuperByteBuffer dial = CachedBuffers.partial(DIAL, state);
        SuperByteBuffer pointer = CachedBuffers.partial(POINTER, state);
        float reading = Mth.lerp(partialTicks, be.prevDialState, be.dialState);
        VertexConsumer vb = buffer.getBuffer(RenderType.solid());

        for (Direction side : Iterate.horizontalDirections) {
            if (!PneumaticGaugeBlock.showsDialOn(be.getLevel(), be.getBlockPos(), state, side))
                continue;
            float turn = axis.isVertical() ? -Mth.HALF_PI : 0;
            towards(pointer, side, turn)
                    .translate(0, 0, reading * MAX_SLIDE * forwardSign(side, axis))
                    .light(light)
                    .renderInto(ms, vb);
            towards(dial, side, turn)
                    .light(light)
                    .renderInto(ms, vb);
        }
    }

    /**
     * Which way along the authored face's z the pointer slides to move towards the positive end of
     * {@code axis}. The face's turn about the vertical carries that z round to the world; on a vertical gauge
     * the quarter turn carries it up.
     */
    private static float forwardSign(Direction side, Direction.Axis axis) {
        if (axis.isVertical()) return 1;
        double yaw = Math.toRadians(-side.toYRot() - 90);
        double along = axis == Direction.Axis.X ? Math.sin(yaw) : Math.cos(yaw);
        return along > 0 ? 1 : -1;
    }

    /** Turns a part authored on the east face towards {@code side}, then about the face's centre by {@code turn}. */
    private static SuperByteBuffer towards(SuperByteBuffer buffer, Direction side, float turn) {
        return buffer.rotateCentered((float) ((-side.toYRot() - 90) / 180 * Math.PI), Direction.UP)
                .rotateCentered(turn, Direction.EAST);
    }
}
