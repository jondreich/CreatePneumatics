package com.jondreich.createpneumatics.block.entity;

import com.jondreich.createpneumatics.pneumatic.PneumaticConstants;
import com.jondreich.createpneumatics.pneumatic.PneumaticMath;
import com.jondreich.createpneumatics.pneumatic.PneumaticNetwork;
import com.jondreich.createpneumatics.pneumatic.PneumaticNetworkData;
import com.simibubi.create.content.kinetics.base.KineticBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;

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

        Direction facing = getBlockState().getValue(com.jondreich.createpneumatics.block.PneumaticCompressorBlock.HORIZONTAL_FACING);
        BlockPos pipePos = worldPosition.relative(facing);
        if (!PneumaticNetwork.isPipe(serverLevel, pipePos)) return;

        PneumaticNetworkData data = PneumaticNetworkData.get(serverLevel);
        PneumaticNetwork.Network network = data.networkAt(serverLevel, pipePos);
        if (network == null) return;

        double power = PneumaticMath.compressorPowerFraction(getSpeed());
        double gain = PneumaticMath.fillPerSecond(network.pipeCount(), power) / 20.0;
        data.addAir(network, gain);
    }

    public boolean hasAdjacentAir(ServerLevel level) {
        for (Direction direction : Direction.values()) {
            if (level.getBlockState(worldPosition.relative(direction)).isAir()) return true;
        }
        return false;
    }

    @Override
    protected void read(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
        super.read(tag, registries, clientPacket);
    }

    @Override
    protected void write(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
        super.write(tag, registries, clientPacket);
    }
}
