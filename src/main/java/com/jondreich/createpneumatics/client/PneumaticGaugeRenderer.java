package com.jondreich.createpneumatics.client;

import com.jondreich.createpneumatics.block.PneumaticGaugeBlock;
import com.jondreich.createpneumatics.block.entity.PneumaticGaugeBlockEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.simibubi.create.AllPartialModels;
import net.createmod.catnip.data.Iterate;
import net.createmod.catnip.render.CachedBuffers;
import net.createmod.catnip.render.SuperByteBuffer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Draws Create's stressometer face and needle on each exposed side face of the gauge, as Create's
 * {@code GaugeRenderer} does. Create's parts sit on the block's outer face; the gauge body is 2px narrower,
 * so they are pushed in 1px and stand 1px proud of it, like the stressometer's plate on its body.
 */
public class PneumaticGaugeRenderer implements BlockEntityRenderer<PneumaticGaugeBlockEntity> {
    private static final float INSET = 1 / 16f;
    private static final float DIAL_PIVOT = 5.75f / 16;

    public PneumaticGaugeRenderer(BlockEntityRendererProvider.Context context) {}

    @Override
    public void render(PneumaticGaugeBlockEntity be, float partialTicks, PoseStack ms, MultiBufferSource buffer,
                       int light, int overlay) {
        BlockState state = be.getBlockState();
        if (!(state.getBlock() instanceof PneumaticGaugeBlock)) return;

        SuperByteBuffer head = CachedBuffers.partial(AllPartialModels.GAUGE_HEAD_STRESS, state);
        SuperByteBuffer dial = CachedBuffers.partial(AllPartialModels.GAUGE_DIAL, state);
        float progress = Mth.lerp(partialTicks, be.prevDialState, be.dialState);
        VertexConsumer vb = buffer.getBuffer(RenderType.solid());

        for (Direction face : Iterate.horizontalDirections) {
            if (!PneumaticGaugeBlock.showsDialOn(be.getLevel(), be.getBlockPos(), state, face))
                continue;
            towards(dial, face)
                    .translate(0, DIAL_PIVOT, DIAL_PIVOT)
                    .rotate((float) (Math.PI / 2 * -progress), Direction.EAST)
                    .translate(0, -DIAL_PIVOT, -DIAL_PIVOT)
                    .light(light)
                    .renderInto(ms, vb);
            towards(head, face)
                    .light(light)
                    .renderInto(ms, vb);
        }
    }

    /** Turns a part authored on the east face towards {@code face}, then sinks it towards the body. */
    private static SuperByteBuffer towards(SuperByteBuffer buffer, Direction face) {
        return buffer.rotateCentered((float) ((-face.toYRot() - 90) / 180 * Math.PI), Direction.UP)
                .translate(-INSET, 0, 0);
    }
}
