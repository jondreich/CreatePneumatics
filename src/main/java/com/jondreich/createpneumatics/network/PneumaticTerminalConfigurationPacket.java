package com.jondreich.createpneumatics.network;

import com.jondreich.createpneumatics.CreatePneumatics;
import com.jondreich.createpneumatics.block.entity.PneumaticTerminalBlockEntity;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.BlockPos;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/** Updates a terminal's address filter from its single-door interface. */
public record PneumaticTerminalConfigurationPacket(BlockPos pos, String addressFilter) implements CustomPacketPayload {
    public static final CustomPacketPayload.Type<PneumaticTerminalConfigurationPacket> TYPE =
            new CustomPacketPayload.Type<>(ResourceLocation.fromNamespaceAndPath(CreatePneumatics.MODID, "terminal_configuration"));

    public static final StreamCodec<ByteBuf, PneumaticTerminalConfigurationPacket> STREAM_CODEC =
            StreamCodec.composite(
                    BlockPos.STREAM_CODEC, PneumaticTerminalConfigurationPacket::pos,
                    ByteBufCodecs.STRING_UTF8, PneumaticTerminalConfigurationPacket::addressFilter,
                    PneumaticTerminalConfigurationPacket::new);

    @Override
    public CustomPacketPayload.Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handle(PneumaticTerminalConfigurationPacket payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (!(context.player() instanceof ServerPlayer player)) return;
            if (player.level().getBlockEntity(payload.pos()) instanceof PneumaticTerminalBlockEntity terminal
                    && player.distanceToSqr(Vec3.atCenterOf(payload.pos())) <= 64.0) {
                terminal.setAddressFilter(payload.addressFilter());
            }
        });
    }
}
