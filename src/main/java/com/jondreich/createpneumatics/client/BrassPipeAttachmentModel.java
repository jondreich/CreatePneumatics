package com.jondreich.createpneumatics.client;

import com.jondreich.createpneumatics.CreatePneumatics;
import com.simibubi.create.content.decoration.bracket.BracketedBlockEntityBehaviour;
import com.simibubi.create.content.fluids.FluidTransportBehaviour;
import com.simibubi.create.content.fluids.FluidTransportBehaviour.AttachmentTypes.ComponentPartials;
import com.simibubi.create.foundation.blockEntity.behaviour.BlockEntityBehaviour;
import com.simibubi.create.foundation.model.BakedModelWrapperWithData;
import dev.engine_room.flywheel.lib.model.baked.PartialModel;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.client.ChunkRenderTypeSet;
import net.neoforged.neoforge.client.model.data.ModelData;
import net.neoforged.neoforge.client.model.data.ModelProperty;
import net.neoforged.neoforge.common.util.TriState;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Brass counterpart of Create's {@code PipeAttachmentModel}. Create's version always draws its copper rim,
 * connector and drain partials; this one gathers the same model data (via Create's own
 * {@link FluidTransportBehaviour#getRenderedRimAttachment}) but draws brass partials. No encased variant
 * exists for brass pipes, so the casing overlay is left out.
 */
public class BrassPipeAttachmentModel extends BakedModelWrapperWithData {
    private static final ModelProperty<PipeModelData> PIPE_PROPERTY = new ModelProperty<>();

    /** Brass partials, keyed like Create's {@code AllPartialModels.PIPE_ATTACHMENTS}. */
    private static final Map<ComponentPartials, Map<Direction, PartialModel>> ATTACHMENTS = new EnumMap<>(ComponentPartials.class);

    /** Must run before model loading, so Flywheel knows to load the partials: call from the client mod constructor. */
    public static void initPartials() {
        for (ComponentPartials type : ComponentPartials.values()) {
            Map<Direction, PartialModel> byDirection = new EnumMap<>(Direction.class);
            for (Direction direction : Direction.values()) {
                byDirection.put(direction, PartialModel.of(ResourceLocation.fromNamespaceAndPath(CreatePneumatics.MODID,
                        "block/pressurized_fluid_pipe/" + type.name().toLowerCase(Locale.ROOT) + "/" + direction.getSerializedName())));
            }
            ATTACHMENTS.put(type, byDirection);
        }
    }

    /** What to draw around one pipe: an attachment per side plus an optional bracket. */
    private record PipeModelData(Map<Direction, FluidTransportBehaviour.AttachmentTypes> attachments, @Nullable BakedModel bracket) {
        FluidTransportBehaviour.AttachmentTypes getAttachment(Direction direction) {
            return attachments.getOrDefault(direction, FluidTransportBehaviour.AttachmentTypes.NONE);
        }
    }

    private final boolean ao;

    public BrassPipeAttachmentModel(BakedModel original, boolean ao) {
        super(original);
        this.ao = ao;
    }

    @Override
    protected ModelData.Builder gatherModelData(ModelData.Builder builder, BlockAndTintGetter level, BlockPos pos,
                                                BlockState state, ModelData blockEntityData) {
        Map<Direction, FluidTransportBehaviour.AttachmentTypes> attachments = new EnumMap<>(Direction.class);
        FluidTransportBehaviour transport = BlockEntityBehaviour.get(level, pos, FluidTransportBehaviour.TYPE);
        if (transport != null)
            for (Direction direction : Direction.values())
                attachments.put(direction, transport.getRenderedRimAttachment(level, pos, state, direction));

        BakedModel bracketModel = null;
        BracketedBlockEntityBehaviour bracket = BlockEntityBehaviour.get(level, pos, BracketedBlockEntityBehaviour.TYPE);
        if (bracket != null && bracket.getBracket() != null)
            bracketModel = Minecraft.getInstance().getBlockRenderer().getBlockModel(bracket.getBracket());

        return builder.with(PIPE_PROPERTY, new PipeModelData(attachments, bracketModel));
    }

    @Override
    public ChunkRenderTypeSet getRenderTypes(BlockState state, RandomSource rand, ModelData data) {
        PipeModelData pipeData = data.get(PIPE_PROPERTY);
        if (pipeData == null)
            return super.getRenderTypes(state, rand, data);
        List<ChunkRenderTypeSet> sets = new ArrayList<>();
        sets.add(super.getRenderTypes(state, rand, data));
        for (Direction direction : Direction.values())
            for (ComponentPartials partial : pipeData.getAttachment(direction).partials)
                sets.add(ATTACHMENTS.get(partial).get(direction).get().getRenderTypes(state, rand, data));
        return ChunkRenderTypeSet.union(sets);
    }

    /**
     * The renderer calls this once per render type in {@link #getRenderTypes}, which is the union of the base
     * model's and the attachments' types. Baked models ignore the render type argument, so each sub-model's
     * quads are added only for its own render types; otherwise e.g. the glass window would be drawn again in
     * the rims' solid pass and appear opaque on the last glass segment of a line.
     */
    @Override
    public List<BakedQuad> getQuads(@Nullable BlockState state, @Nullable Direction side, RandomSource rand,
                                    ModelData data, @Nullable RenderType renderType) {
        PipeModelData pipeData = data.get(PIPE_PROPERTY);
        if (pipeData == null)
            return super.getQuads(state, side, rand, data, renderType);

        List<BakedQuad> quads = new ArrayList<>();
        addQuads(quads, originalModel, state, side, rand, data, renderType);
        BakedModel bracket = pipeData.bracket();
        if (bracket != null)
            addQuads(quads, bracket, state, side, rand, data, renderType);
        for (Direction direction : Direction.values())
            for (ComponentPartials partial : pipeData.getAttachment(direction).partials)
                addQuads(quads, ATTACHMENTS.get(partial).get(direction).get(), state, side, rand, data, renderType);
        return quads;
    }

    private static void addQuads(List<BakedQuad> quads, BakedModel model, @Nullable BlockState state,
                                 @Nullable Direction side, RandomSource rand, ModelData data,
                                 @Nullable RenderType renderType) {
        if (renderType == null || state == null || model.getRenderTypes(state, rand, data).contains(renderType))
            quads.addAll(model.getQuads(state, side, rand, data, renderType));
    }

    @Override
    public TriState useAmbientOcclusion(BlockState state, ModelData data, RenderType renderType) {
        return ao ? TriState.TRUE : TriState.FALSE;
    }

    @Override
    public boolean useAmbientOcclusion() {
        return ao;
    }
}
