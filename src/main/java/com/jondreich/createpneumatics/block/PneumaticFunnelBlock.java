package com.jondreich.createpneumatics.block;

import com.jondreich.createpneumatics.block.entity.PneumaticFunnelBlockEntity;
import com.jondreich.createpneumatics.pneumatic.PneumaticNetwork;
import com.jondreich.createpneumatics.registry.ModBlockEntities;
import com.simibubi.create.content.equipment.wrench.IWrenchable;
import com.simibubi.create.foundation.block.IBE;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;

/**
 * Brass-funnel analogue for pressurized tubes: attaches to a pipe, filters items, and either
 * extracts from the inventory behind it into the tube run or inserts tube arrivals into that inventory.
 * {@code facing} points from the funnel towards the pipe; the inventory is on the opposite side.
 */
public class PneumaticFunnelBlock extends Block implements IBE<PneumaticFunnelBlockEntity>, IWrenchable {
    public enum Mode implements StringRepresentable {
        EXTRACT,
        INSERT;

        @Override
        public String getSerializedName() {
            return name().toLowerCase(java.util.Locale.ROOT);
        }
    }

    public static final DirectionProperty FACING = BlockStateProperties.FACING;
    public static final EnumProperty<Mode> MODE = EnumProperty.create("mode", Mode.class);

    public PneumaticFunnelBlock(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(MODE, Mode.EXTRACT));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, MODE);
        super.createBlockStateDefinition(builder);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        Level level = context.getLevel();
        Direction clickedFace = context.getClickedFace();
        BlockPos placementPos = context.getClickedPos();
        BlockPos clickedPos = placementPos.relative(clickedFace.getOpposite());

        Direction facing = null;
        // Placed against a pipe face: face the pipe directly.
        if (PneumaticNetwork.isPipe(level.getBlockState(clickedPos))) {
            facing = clickedFace.getOpposite();
        } else {
            // Otherwise prefer any adjacent pipe so the funnel attaches sensibly.
            for (Direction direction : Direction.values()) {
                if (PneumaticNetwork.isPipe(level.getBlockState(placementPos.relative(direction)))) {
                    facing = direction;
                    break;
                }
            }
        }
        if (facing == null) {
            facing = context.getHorizontalDirection();
        }
        return defaultBlockState().setValue(FACING, facing).setValue(MODE, Mode.EXTRACT);
    }

    @Override
    public InteractionResult onWrenched(BlockState state, UseOnContext context) {
        Level level = context.getLevel();
        if (!level.isClientSide) {
            BlockState toggled = state.setValue(MODE,
                    state.getValue(MODE) == Mode.EXTRACT ? Mode.INSERT : Mode.EXTRACT);
            level.setBlockAndUpdate(context.getClickedPos(), toggled);
            IWrenchable.playRotateSound(level, context.getClickedPos());
        }
        return InteractionResult.SUCCESS;
    }

    @Override
    public BlockState rotate(BlockState state, Rotation rotation) {
        return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
    }

    @Override
    @SuppressWarnings("deprecation")
    public BlockState mirror(BlockState state, Mirror mirror) {
        return state.rotate(mirror.getRotation(state.getValue(FACING)));
    }

    @Override
    public void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean isMoving) {
        IBE.onRemove(state, level, pos, newState);
    }

    @Override
    public Class<PneumaticFunnelBlockEntity> getBlockEntityClass() {
        return PneumaticFunnelBlockEntity.class;
    }

    @Override
    public BlockEntityType<? extends PneumaticFunnelBlockEntity> getBlockEntityType() {
        return ModBlockEntities.PNEUMATIC_FUNNEL.get();
    }
}
