package com.xtri6.grimpipes.client;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import org.jetbrains.annotations.Nullable;

import com.xtri6.grimpipes.block.PipeBlockEntity;
import com.xtri6.grimpipes.pipe.PipeGeometry;
import com.xtri6.grimpipes.pipe.PipeKey;
import com.xtri6.grimpipes.pipe.PipeType;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.block.model.ItemOverrides;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.client.ChunkRenderTypeSet;
import net.neoforged.neoforge.client.model.IDynamicBakedModel;
import net.neoforged.neoforge.client.model.data.ModelData;

/**
 * Builds pipe geometry from the block's {@link PipeKey}. Quads are generated once per distinct key and
 * cached, and they are baked into the chunk mesh like any normal block: zero per-frame cost.
 */
public final class PipeBakedModel implements IDynamicBakedModel {
    private static final ChunkRenderTypeSet RENDER_TYPES = ChunkRenderTypeSet.of(RenderType.cutout());

    /** Every sprite the pipe model draws with. Each colored part has a base and a full-bright glow layer. */
    public static final class Sprites {
        final TextureAtlasSprite[] strand = new TextureAtlasSprite[PipeType.COUNT];
        final TextureAtlasSprite[] strandGlow = new TextureAtlasSprite[PipeType.COUNT];
        final TextureAtlasSprite[] node = new TextureAtlasSprite[PipeType.COUNT];
        final TextureAtlasSprite[] nodeGlow = new TextureAtlasSprite[PipeType.COUNT];
        TextureAtlasSprite tipOutput;
        TextureAtlasSprite tipOutputGlow;
        TextureAtlasSprite tipInput;
        TextureAtlasSprite tipInputGlow;
        TextureAtlasSprite tierOverlay;
        TextureAtlasSprite flow;
        TextureAtlasSprite paint;
        TextureAtlasSprite paintNode;
    }

    /** Tint index for the paint stripes; the block color handler looks up the pipe's dye color. */
    public static final int PAINT_TINT = 10;

    private final Sprites s;
    private final TextureAtlasSprite[] node;
    private final Map<PipeKey, List<BakedQuad>> cache = new ConcurrentHashMap<>();

    public PipeBakedModel(Sprites sprites) {
        this.s = sprites;
        this.node = sprites.node;
    }

    @Override
    public List<BakedQuad> getQuads(@Nullable BlockState state, @Nullable Direction side, RandomSource rand,
                                    ModelData data, @Nullable RenderType renderType) {
        BlockState facade = data.get(PipeBlockEntity.MODEL_FACADE);
        if (facade != null) {
            BakedModel model = facadeModel(facade);
            if (renderType != null && !model.getRenderTypes(facade, rand, ModelData.EMPTY).contains(renderType)) {
                return List.of();
            }
            return retint(model.getQuads(facade, side, rand, ModelData.EMPTY, renderType));
        }
        if (side != null) {
            return List.of(); // nothing lies on the block boundary, so nothing is face-culled
        }
        PipeKey key = data.get(PipeBlockEntity.MODEL_KEY);
        if (key == null || key.typeMask() == 0) {
            return List.of();
        }
        List<BakedQuad> quads = cache.get(key);
        if (quads == null) {
            if (cache.size() > 4096) {
                cache.clear();
            }
            quads = build(key);
            cache.put(key, quads);
        }
        return quads;
    }

    @Override
    public ChunkRenderTypeSet getRenderTypes(BlockState state, RandomSource rand, ModelData data) {
        BlockState facade = data.get(PipeBlockEntity.MODEL_FACADE);
        return facade != null ? facadeModel(facade).getRenderTypes(facade, rand, ModelData.EMPTY) : RENDER_TYPES;
    }

    @Override
    public net.neoforged.neoforge.common.util.TriState useAmbientOcclusion(BlockState state, ModelData data, RenderType renderType) {
        BlockState facade = data.get(PipeBlockEntity.MODEL_FACADE);
        if (facade != null) {
            return facadeModel(facade).useAmbientOcclusion(facade, ModelData.EMPTY, renderType);
        }
        return net.neoforged.neoforge.common.util.TriState.FALSE;
    }

    private static BakedModel facadeModel(BlockState facade) {
        return Minecraft.getInstance().getBlockRenderer().getBlockModel(facade);
    }

    /** Facade tints are offset so the block color handler can tell them from the tier tints and ask the facade's own handler. */
    public static final int FACADE_TINT_OFFSET = 100;

    private static List<BakedQuad> retint(List<BakedQuad> quads) {
        boolean any = false;
        for (BakedQuad q : quads) {
            if (q.isTinted()) {
                any = true;
                break;
            }
        }
        if (!any) {
            return quads;
        }
        List<BakedQuad> out = new ArrayList<>(quads.size());
        for (BakedQuad q : quads) {
            out.add(q.isTinted() ? new BakedQuad(q.getVertices(), FACADE_TINT_OFFSET + q.getTintIndex(), q.getDirection(),
                    q.getSprite(), q.isShade(), q.hasAmbientOcclusion()) : q);
        }
        return out;
    }

    private List<BakedQuad> build(PipeKey key) {
        List<BakedQuad> out = new ArrayList<>();
        List<PipeGeometry.Part> parts = PipeGeometry.layout(key).parts();
        boolean showFlow = !ClientConfig.SPEC.isLoaded() || ClientConfig.SHOW_FLOW.get();
        boolean painted = key.paint() != 0;
        // Core faces hidden behind an arm are skipped.
        boolean[] armOn = new boolean[6];
        for (PipeGeometry.Part part : parts) {
            if (part.kind() == PipeGeometry.PartKind.ARM) {
                armOn[part.dir().get3DDataValue()] = true;
            }
        }
        // A straight run (arms on exactly two opposite sides) draws its core like the arms, so long lines look
        // seamless; junctions, corners and ends show the core block.
        int straightAxis = -1;
        int arms = 0;
        for (boolean on : armOn) {
            arms += on ? 1 : 0;
        }
        if (arms == 2) {
            for (Direction.Axis axis : Direction.Axis.values()) {
                if (armOn[Direction.fromAxisAndDirection(axis, Direction.AxisDirection.POSITIVE).get3DDataValue()]
                        && armOn[Direction.fromAxisAndDirection(axis, Direction.AxisDirection.NEGATIVE).get3DDataValue()]) {
                    straightAxis = axis.ordinal();
                }
            }
        }
        for (PipeGeometry.Part part : parts) {
            Direction dir = part.dir();
            for (Direction face : Direction.values()) {
                switch (part.kind()) {
                    case CORE -> {
                        if (armOn[face.get3DDataValue()]) {
                            continue;
                        }
                    }
                    case ARM -> {
                        if (face.getAxis() == dir.getAxis()) {
                            continue; // ends are hidden by the core, the next pipe, or the end plate
                        }
                    }
                    case TIP -> {
                        if (face == dir) {
                            continue; // pressed against the block it feeds
                        }
                    }
                }
                for (int i = 0; i < part.bands(); i++) {
                    float[][] band = part.band(face, i);
                    int type = part.types()[i];
                    switch (part.kind()) {
                        case CORE -> {
                            if (straightAxis >= 0) {
                                QuadBuilder.box(out, s.strand[type], band[0], band[1], face, straightAxis, -1, 0);
                                QuadBuilder.box(out, s.strandGlow[type], band[0], band[1], face, straightAxis, -1, 0.005f, true);
                                if (painted) {
                                    QuadBuilder.box(out, s.paint, band[0], band[1], face, straightAxis, PAINT_TINT, 0.01f);
                                }
                                if (showFlow && key.flowing(type)) {
                                    QuadBuilder.box(out, s.flow, band[0], band[1], face, straightAxis, -1, 0.015f, true);
                                }
                                continue;
                            }
                            QuadBuilder.box(out, s.node[type], band[0], band[1], face, -1, -1, 0);
                            QuadBuilder.box(out, s.nodeGlow[type], band[0], band[1], face, -1, -1, 0.005f, true);
                            if (painted) {
                                QuadBuilder.box(out, s.paintNode, band[0], band[1], face, -1, PAINT_TINT, 0.01f);
                            }
                        }
                        case ARM -> {
                            int axis = dir.getAxis().ordinal();
                            QuadBuilder.box(out, s.strand[type], band[0], band[1], face, axis, -1, 0);
                            QuadBuilder.box(out, s.strandGlow[type], band[0], band[1], face, axis, -1, 0.005f, true);
                            if (painted) {
                                QuadBuilder.box(out, s.paint, band[0], band[1], face, axis, PAINT_TINT, 0.01f);
                            }
                            if (showFlow && key.flowing(type)) {
                                // Bright streaks along a strand that is moving something.
                                QuadBuilder.box(out, s.flow, band[0], band[1], face, axis, -1, 0.015f, true);
                            }
                        }
                        case TIP -> {
                            boolean input = part.arms()[i] == PipeKey.ARM_INPUT;
                            QuadBuilder.box(out, input ? s.tipInput : s.tipOutput, band[0], band[1], face, -1, -1, 0);
                            QuadBuilder.box(out, input ? s.tipInputGlow : s.tipOutputGlow, band[0], band[1], face, -1, -1, 0.005f, true);
                            if (input) {
                                // Speed-card tier corners, tinted by the block color handler.
                                int tint = 1 + key.endTier(type, dir);
                                QuadBuilder.box(out, s.tierOverlay, band[0], band[1], face, -1, tint, 0.02f);
                            }
                        }
                    }
                }
            }
        }
        return List.copyOf(out);
    }

    @Override
    public boolean useAmbientOcclusion() {
        return false;
    }

    @Override
    public boolean isGui3d() {
        return false;
    }

    @Override
    public boolean usesBlockLight() {
        return true;
    }

    @Override
    public boolean isCustomRenderer() {
        return false;
    }

    @Override
    public TextureAtlasSprite getParticleIcon() {
        return node[PipeType.ITEM.ordinal()];
    }

    @Override
    public TextureAtlasSprite getParticleIcon(ModelData data) {
        BlockState facade = data.get(PipeBlockEntity.MODEL_FACADE);
        if (facade != null) {
            return facadeModel(facade).getParticleIcon(ModelData.EMPTY);
        }
        PipeKey key = data.get(PipeBlockEntity.MODEL_KEY);
        if (key != null && key.typeMask() != 0) {
            return node[Integer.numberOfTrailingZeros(key.typeMask())];
        }
        return getParticleIcon();
    }

    @Override
    public ItemOverrides getOverrides() {
        return ItemOverrides.EMPTY;
    }
}
