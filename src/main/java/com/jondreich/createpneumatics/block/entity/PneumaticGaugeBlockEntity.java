package com.jondreich.createpneumatics.block.entity;

import com.jondreich.createpneumatics.block.PneumaticGaugeBlock;
import com.jondreich.createpneumatics.pneumatic.PneumaticMath;
import com.jondreich.createpneumatics.pneumatic.PneumaticNetwork;
import com.jondreich.createpneumatics.pneumatic.PneumaticNetworkData;
import com.simibubi.create.foundation.blockEntity.SmartBlockEntity;
import com.simibubi.create.foundation.blockEntity.behaviour.BlockEntityBehaviour;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;

import java.util.List;

/** Reads the adjacent pipe run's pressure density and updates the gauge's {@code power} state. */
public class PneumaticGaugeBlockEntity extends SmartBlockEntity {
    private int tickCounter;

    public PneumaticGaugeBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
        super(type, pos, state);
    }

    @Override
    public void addBehaviours(List<BlockEntityBehaviour> behaviours) {
    }

    @Override
    public void tick() {
        super.tick();
        if (!(level instanceof ServerLevel serverLevel)) return;
        if (++tickCounter < 5) return;
        tickCounter = 0;

        Direction facing = getBlockState().getValue(PneumaticGaugeBlock.FACING);
        BlockPos pipePos = worldPosition.relative(facing);
        int power = 0;
        if (PneumaticNetwork.isPipe(serverLevel, pipePos)) {
            PneumaticNetworkData data = PneumaticNetworkData.get(serverLevel);
            PneumaticNetwork.Network network = data.networkAt(serverLevel, pipePos);
            if (network != null) {
                double density = PneumaticMath.airPerPipe(data.getAir(network), network.pipeCount());
                if (density > 0) power = 1;
                if (density >= 2) power = 2;
                if (density >= 5) power = 3;
                if (density >= 8) power = 4;
            }
        }
        if (getBlockState().getValue(PneumaticGaugeBlock.POWER) != power) {
            level.setBlockAndUpdate(worldPosition, getBlockState().setValue(PneumaticGaugeBlock.POWER, power));
        }
    }
}
