package com.jondreich.createpneumatics.block.entity;

import com.jondreich.createpneumatics.block.PneumaticCompressorBlock;
import com.jondreich.createpneumatics.pneumatic.PneumaticMath;
import com.jondreich.createpneumatics.pneumatic.PneumaticNetwork;
import com.jondreich.createpneumatics.pneumatic.PneumaticNetworkData;
import com.simibubi.create.content.kinetics.base.KineticBlockEntity;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;

import java.util.List;

/**
 * Turns rotational force + adjacent air into AIR pressure in the attached brass pipe run.
 */
public class PneumaticCompressorBlockEntity extends KineticBlockEntity {
    public PneumaticCompressorBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
        super(type, pos, state);
    }

    @Override
    public void tick() {
        super.tick();
        if (!(level instanceof ServerLevel serverLevel)) return;
        if (getSpeed() == 0) return;
        if (!hasAdjacentAir(serverLevel)) return;

        Direction facing = getBlockState().getValue(PneumaticCompressorBlock.HORIZONTAL_FACING);
        BlockPos pipePos = worldPosition.relative(facing);
        if (!PneumaticNetwork.isPipe(serverLevel, pipePos)) return;

        PneumaticNetworkData data = PneumaticNetworkData.get(serverLevel);
        PneumaticNetwork.Network network = data.networkAt(serverLevel, pipePos);
        if (network == null) return;

        double power = PneumaticMath.compressorPowerFraction(getSpeed());
        double gain = PneumaticMath.fillPerSecond(network.pipeCount(), power) / 20.0;
        data.addAir(network, gain);
    }

    public boolean hasAdjacentAir(LevelReader level) {
        if (level == null) return false;
        for (Direction direction : Direction.values()) {
            if (level.getBlockState(worldPosition.relative(direction)).isAir()) return true;
        }
        return false;
    }

    @Override
    public boolean addToGoggleTooltip(List<Component> tooltip, boolean isPlayerSneaking) {
        boolean added = super.addToGoggleTooltip(tooltip, isPlayerSneaking);

        float speed = getSpeed();
        boolean hasAir = hasAdjacentAir(level);
        Direction facing = getBlockState().getValue(PneumaticCompressorBlock.HORIZONTAL_FACING);
        boolean hasPipe = level != null
                && PneumaticNetwork.isPipe(level.getBlockState(worldPosition.relative(facing)));
        boolean running = speed != 0 && hasAir && hasPipe;

        tooltip.add(Component.literal("Pneumatic Compressor")
                .withStyle(ChatFormatting.GOLD));
        tooltip.add(Component.literal("  Speed: " + String.format("%.1f RPM", speed))
                .withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.literal("  Status: " + (running ? "Compressing" : "Idle"))
                .withStyle(running ? ChatFormatting.GREEN : ChatFormatting.DARK_GRAY));
        tooltip.add(Component.literal("  Air intake: " + (hasAir ? "OK" : "Blocked"))
                .withStyle(hasAir ? ChatFormatting.GRAY : ChatFormatting.RED));
        tooltip.add(Component.literal("  Pipe: " + (hasPipe ? "Connected" : "Missing"))
                .withStyle(hasPipe ? ChatFormatting.GRAY : ChatFormatting.RED));

        return true;
    }
}
