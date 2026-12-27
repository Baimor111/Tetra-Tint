package com.palettetint.render;

import com.google.common.collect.ImmutableList;
import com.palettetint.TetraTintMod;
import com.palettetint.api.PaletteRule;
import com.palettetint.api.TetraTintAPI;
import com.palettetint.api.TintContext;
import com.palettetint.config.TakeoverConfig;
import com.palettetint.duck.TintedModelData;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexFormatElement;

import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.block.model.ItemOverrides;
import net.minecraft.client.renderer.block.model.ItemTransforms;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.client.model.IQuadTransformer;
import net.minecraftforge.client.model.data.ModelData;
import net.minecraftforge.registries.ForgeRegistries;

import se.mickelus.tetra.module.model.GridTextureModelData;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Baked model wrapper for Tetra modular items. Layers matching the takeover config are replaced
 * with palette-recolored dynamic textures; all other layers keep their original quads.
 */
public final class TintedBakedModel implements BakedModel {
    private final BakedModel delegate;
    private final ItemStack stack;
    @Nullable
    private final LivingEntity entity;
    @Nullable
    private final ItemDisplayContext displayContext;

    private volatile RenderPlan plan;
    private volatile int planGeneration = Integer.MIN_VALUE;

    TintedBakedModel(BakedModel delegate, ItemStack stack, @Nullable LivingEntity entity,
            @Nullable ItemDisplayContext displayContext) {
        this.delegate = delegate;
        this.stack = stack;
        this.entity = entity;
        this.displayContext = displayContext;
    }

    public BakedModel getDelegate() {
        return delegate;
    }

    private RenderPlan getPlan() {
        int generation = DynamicTextureCache.generation();
        RenderPlan current = plan;
        if (current != null && planGeneration == generation) {
            return current;
        }
        synchronized (this) {
            generation = DynamicTextureCache.generation();
            if (plan != null && planGeneration == generation) {
                return plan;
            }
            RenderPlan built = buildPlan();
            plan = built;
            planGeneration = generation;
            return built;
        }
    }

    private RenderPlan buildPlan() {
        try {
            List<GridTextureModelData> layers = collectLayers();
            if (layers.isEmpty()) {
                return RenderPlan.NO_CHANGE;
            }
            List<BakedQuad> allQuads = delegate.m_213637_(null, null, RandomSource.m_216327_());
            if (allQuads == null || allQuads.isEmpty()) {
                return RenderPlan.NO_CHANGE;
            }
            QuadMapping mapped = mapQuadsToLayers(layers, allQuads);
            ResourceLocation itemId = ForgeRegistries.ITEMS.getKey(stack.m_41720_());
            TakeoverConfig config = TakeoverConfig.get();
            for (GridTextureModelData layer : layers) {
                if (layer.getRenderType() != null) {
                    // Custom per-layer render types (for example emissive layers) cannot be merged
                    // into a single texture; preserve the old split-pass path for those items.
                    return buildSplitPlan(itemId, layers, mapped, config);
                }
            }
            return buildCombinedPlan(itemId, layers, mapped, config);
        } catch (RuntimeException exception) {
            TetraTintMod.LOGGER.error("Failed to build tinted model for {}",
                    stack.m_41720_(), exception);
            return RenderPlan.NO_CHANGE;
        }
    }

    /**
     * Renders every visible layer of a taken-over item through one combined dynamic texture and
     * one render pass. Tetra relies on layer draw order (handle lower, heads on top); splitting
     * taken and untaken layers into separate render types breaks that order, so all layers are
     * composited in Tetra's model order instead.
     */
    private RenderPlan buildCombinedPlan(@Nullable ResourceLocation itemId,
            List<GridTextureModelData> layers, QuadMapping mapped, TakeoverConfig config) {
        List<TintContext> contexts = new ArrayList<>(layers.size());
        boolean anyTaken = false;
        for (int i = 0; i < layers.size(); i++) {
            TintContext context = buildContext(itemId, layers.get(i));
            contexts.add(context);
            if (!mapped.perLayer.get(i).isEmpty()
                    && config.matches(itemId, context.getPartId(), context.getSlot())) {
                anyTaken = true;
            }
        }
        if (!anyTaken) {
            return RenderPlan.NO_CHANGE;
        }

        List<TemplateImage> layerImages = new ArrayList<>(layers.size());
        List<List<BakedQuad>> layerQuads = new ArrayList<>(layers.size());
        int width = 0;
        int height = 0;
        for (int i = 0; i < layers.size(); i++) {
            List<BakedQuad> quads = mapped.perLayer.get(i);
            if (quads.isEmpty()) {
                continue;
            }
            TintContext context = contexts.get(i);
            TemplateImage image = null;
            if (config.matches(itemId, context.getPartId(), context.getSlot())) {
                int color = ColorResolver.resolve(context, quads);

                PaletteRule rule = TetraTintAPI.findRule(context);
                if (rule == null) {
                    rule = findAssignedRule(itemId);
                }
                if (rule == null) {
                    rule = PaletteRuleManager.get().selectRule(context, color);
                }

                TemplateResolver.Result template = TemplateResolver.resolve(context, quads);
                if (template != null) {
                    image = template.image.recolor(rule, color);
                }
            }
            if (image == null) {
                image = originalLayerImage(context, quads);
            }
            if (image == null) {
                return buildSplitPlan(itemId, layers, mapped, config);
            }
            layerImages.add(image);
            layerQuads.add(quads);
            width = Math.max(width, image.width);
            height = Math.max(height, image.height);
        }
        if (layerImages.isEmpty() || width <= 0 || height <= 0) {
            return RenderPlan.NO_CHANGE;
        }

        int[] pixels = new int[width * height];
        for (TemplateImage image : layerImages) {
            compositeOnto(pixels, width, height, image);
        }
        TemplateImage combined = new TemplateImage(width, height, pixels);
        StringBuilder key = new StringBuilder(160);
        key.append(itemId).append("|combined|")
                .append(width).append('x').append(height).append('|')
                .append(Long.toHexString(combined.contentHash()));
        ResourceLocation dynamicId = DynamicTextureCache.getOrCreate(key.toString(), combined);

        List<BakedQuad> combinedQuads = new ArrayList<>();
        for (List<BakedQuad> quads : layerQuads) {
            for (BakedQuad quad : quads) {
                combinedQuads.add(remapQuad(quad));
            }
        }
        List<BakedModel> passes = new ArrayList<>(2);
        passes.add(new DynamicLayerPass(delegate, combinedQuads, dynamicId));
        if (!mapped.remaining.isEmpty()) {
            passes.add(new OriginalLayerPass(delegate, List.copyOf(mapped.remaining)));
        }
        return new RenderPlan(List.copyOf(passes), true);
    }

    private RenderPlan buildSplitPlan(@Nullable ResourceLocation itemId,
            List<GridTextureModelData> layers, QuadMapping mapped, TakeoverConfig config) {
        List<BakedModel> passes = new ArrayList<>(layers.size() + 1);
        boolean anyTaken = false;
        for (int i = 0; i < layers.size(); i++) {
            GridTextureModelData layer = layers.get(i);
            List<BakedQuad> quads = mapped.perLayer.get(i);
            if (quads.isEmpty()) {
                continue;
            }
            if (layer.getRenderType() != null) {
                // Custom per-layer RenderType (e.g. emissive) is preserved by leaving it alone.
                passes.add(new OriginalLayerPass(delegate, quads));
                continue;
            }
            TintContext context = buildContext(itemId, layer);
            if (!config.matches(itemId, context.getPartId(), context.getSlot())) {
                passes.add(new OriginalLayerPass(delegate, quads));
                continue;
            }
            int color = ColorResolver.resolve(context, quads);
            PaletteRule rule = TetraTintAPI.findRule(context);
            if (rule == null) {
                rule = findAssignedRule(itemId);
            }
            if (rule == null) {
                rule = PaletteRuleManager.get().selectRule(context, color);
            }

            TemplateResolver.Result template = TemplateResolver.resolve(context, quads);
            if (template == null) {
                passes.add(new OriginalLayerPass(delegate, quads));
                continue;
            }
            TemplateImage recolored = template.image.recolor(rule, color);
            StringBuilder key = new StringBuilder(160);
            key.append(itemId).append('|')
                    .append(context.getPartId()).append('|')
                    .append(context.getSlot()).append('|')
                    .append(context.getMaterialKey()).append('|')
                    .append(template.sourceKey).append(':')
                    .append(Long.toHexString(template.image.contentHash())).append('|')
                    .append(rule.id).append('|')
                    .append(Integer.toHexString(color & 0xFFFFFF));
            ResourceLocation dynamicId = DynamicTextureCache.getOrCreate(key.toString(), recolored);
            passes.add(new DynamicLayerPass(delegate, remapQuads(quads), dynamicId));
            anyTaken = true;
        }
        if (!mapped.remaining.isEmpty()) {
            // Keep any quad that could not be matched to a layer so nothing disappears.
            passes.add(new OriginalLayerPass(delegate, List.copyOf(mapped.remaining)));
        }
        if (!anyTaken) {
            return RenderPlan.NO_CHANGE;
        }
        return new RenderPlan(List.copyOf(passes), true);
    }

    @Nullable
    private TemplateImage originalLayerImage(TintContext context, List<BakedQuad> quads) {
        TextureAtlasSprite sprite = quads.get(0).m_173410_();
        if (sprite == null) {
            return null;
        }
        int tint = context.getOriginalTint();
        if ((tint & 0xFFFFFF) == 0) {
            tint = context.getMaterialTextureTint();
        }
        if ((tint & 0xFFFFFF) == 0) {
            tint = 0xFFFFFF;
        }
        try {
            return TemplateImage.fromSprite(sprite, tint & 0xFFFFFF);
        } catch (RuntimeException exception) {
            TetraTintMod.LOGGER.warn("Failed to rasterize original layer sprite: {}",
                    exception.toString());
            return null;
        }
    }

    private static void compositeOnto(int[] destination, int width, int height,
            TemplateImage source) {
        for (int y = 0; y < height; y++) {
            int sy = Math.min(source.height - 1, y * source.height / height);
            for (int x = 0; x < width; x++) {
                int sx = Math.min(source.width - 1, x * source.width / width);
                int src = source.pixels[sy * source.width + sx];
                int srcAlpha = (src >>> 24) & 0xFF;
                if (srcAlpha == 0) {
                    continue;
                }
                int index = y * width + x;
                if (srcAlpha == 255) {
                    destination[index] = src;
                    continue;
                }
                int dst = destination[index];
                int dstAlpha = (dst >>> 24) & 0xFF;
                if (dstAlpha == 0) {
                    destination[index] = src;
                    continue;
                }
                int srcR = (src >> 16) & 0xFF;
                int srcG = (src >> 8) & 0xFF;
                int srcB = src & 0xFF;
                int dstR = (dst >> 16) & 0xFF;
                int dstG = (dst >> 8) & 0xFF;
                int dstB = dst & 0xFF;
                int dstWeight = dstAlpha * (255 - srcAlpha);
                int outAlpha = srcAlpha + (dstWeight + 127) / 255;
                if (outAlpha <= 0) {
                    destination[index] = 0;
                    continue;
                }
                int denominator = outAlpha * 255;
                int outR = clampByte((srcR * srcAlpha * 255 + dstR * dstWeight + denominator / 2)
                        / denominator);
                int outG = clampByte((srcG * srcAlpha * 255 + dstG * dstWeight + denominator / 2)
                        / denominator);
                int outB = clampByte((srcB * srcAlpha * 255 + dstB * dstWeight + denominator / 2)
                        / denominator);
                destination[index] = (outAlpha << 24) | (outR << 16) | (outG << 8) | outB;
            }
        }
    }

    private static int clampByte(int value) {
        return value < 0 ? 0 : Math.min(value, 255);
    }

    private List<GridTextureModelData> collectLayers() {
        if (!(stack.m_41720_() instanceof se.mickelus.tetra.items.modular.IModularItem modular)) {
            return List.of();
        }
        ImmutableList<se.mickelus.tetra.module.model.IModuleModel> models =
                modular.getModels(stack, entity);
        List<GridTextureModelData> layers = new ArrayList<>();
        for (se.mickelus.tetra.module.model.IModuleModel model : models) {
            if (!(model instanceof GridTextureModelData layer)) {
                continue;
            }
            ItemDisplayContext[] contexts = layer.getContexts();
            if (contexts == null
                    || (containsContext(contexts, displayContext) != layer.isInvertPerspectives())) {
                layers.add(layer);
            }
        }
        return layers;
    }

    private static boolean containsContext(ItemDisplayContext[] contexts,
            @Nullable ItemDisplayContext target) {
        for (ItemDisplayContext context : contexts) {
            if (context == target) {
                return true;
            }
        }
        return false;
    }

    private static final class QuadMapping {
        final List<List<BakedQuad>> perLayer;
        final List<BakedQuad> remaining;

        QuadMapping(List<List<BakedQuad>> perLayer, List<BakedQuad> remaining) {
            this.perLayer = perLayer;
            this.remaining = remaining;
        }
    }

    private static QuadMapping mapQuadsToLayers(List<GridTextureModelData> layers,
            List<BakedQuad> quads) {
        List<List<BakedQuad>> result = new ArrayList<>(layers.size());
        if (layers.size() == quads.size()) {
            // Normal generated item layers produce exactly one quad per GridTextureModelData.
            for (BakedQuad quad : quads) {
                result.add(Collections.singletonList(quad));
            }
            return new QuadMapping(result, Collections.emptyList());
        }
        boolean[] used = new boolean[quads.size()];
        for (GridTextureModelData layer : layers) {
            List<BakedQuad> matched = new ArrayList<>();
            String location = layer.getLocation().toString();
            for (int i = 0; i < quads.size(); i++) {
                if (used[i]) {
                    continue;
                }
                BakedQuad quad = quads.get(i);
                TextureAtlasSprite sprite = quad.m_173410_();
                ResourceLocation spriteName = sprite == null || sprite.m_245424_() == null
                        ? null : sprite.m_245424_().m_246162_();
                if (spriteName != null && location.equals(spriteName.toString())) {
                    matched.add(quad);
                    used[i] = true;
                }
            }
            result.add(matched);
        }
        List<BakedQuad> remaining = new ArrayList<>();
        for (int i = 0; i < quads.size(); i++) {
            if (!used[i]) {
                remaining.add(quads.get(i));
            }
        }
        return new QuadMapping(result, remaining);
    }

    @Nullable
    private PaletteRule findAssignedRule(@Nullable ResourceLocation itemId) {
        String ruleId = TetraTintAPI.findItemRuleId(stack, itemId);
        if (ruleId == null || ruleId.isBlank()) {
            return null;
        }
        PaletteRule rule = PaletteRuleManager.get().getRuleById(ruleId);
        if (rule == null) {
            TetraTintMod.LOGGER.warn("Unknown assigned palette rule '{}' for {}", ruleId, itemId);
        }
        return rule;
    }

    private TintContext buildContext(@Nullable ResourceLocation itemId, GridTextureModelData layer) {
        TintedModelData data = (TintedModelData) (Object) layer;
        ResourceLocation originalTexture = layer.getLocation();
        ResourceLocation materialLocation = data.tt_getMaterialLocation();
        ResourceLocation typeSource = materialLocation != null ? materialLocation : originalTexture;
        String textureType = typeSource == null ? "" : lastPathSegment(typeSource.m_135815_());
        int textureTint = data.tt_getTextureTint();
        int glyphTint = data.tt_getGlyphTint();
        int originalTint = layer.getTint() != null ? layer.getTint().getRaw() : textureTint;
        return new TintContext(stack, itemId, data.tt_getPartKey(), data.tt_getSlot(),
                data.tt_getMaterialKey(), data.tt_getCategory(), originalTexture, materialLocation,
                textureType, originalTint, textureTint, glyphTint);
    }

    private static String lastPathSegment(String path) {
        int slash = path.lastIndexOf('/');
        return slash >= 0 ? path.substring(slash + 1) : path;
    }

    private static List<BakedQuad> remapQuads(List<BakedQuad> source) {
        List<BakedQuad> result = new ArrayList<>(source.size());
        for (BakedQuad quad : source) {
            result.add(remapQuad(quad));
        }
        return result;
    }

    private static BakedQuad remapQuad(BakedQuad template) {
        int stride = IQuadTransformer.STRIDE;
        int colorOffset = IQuadTransformer.COLOR;
        int uvOffset = IQuadTransformer.UV0;
        int[] source = template.m_111303_();
        int[] vertices = source.clone();
        TextureAtlasSprite sprite = template.m_173410_();
        float u0 = sprite.m_118409_();
        float u1 = sprite.m_118410_();
        float v0 = sprite.m_118411_();
        float v1 = sprite.m_118412_();
        float du = u1 - u0;
        float dv = v1 - v0;
        for (int vertex = 0; vertex < 4; vertex++) {
            int base = vertex * stride;
            float u = Float.intBitsToFloat(source[base + uvOffset]);
            float v = Float.intBitsToFloat(source[base + uvOffset + 1]);
            float normalizedU = du == 0.0F ? 0.0F : clamp01((u - u0) / du);
            float normalizedV = dv == 0.0F ? 0.0F : clamp01((v - v0) / dv);
            vertices[base + uvOffset] = Float.floatToRawIntBits(normalizedU);
            vertices[base + uvOffset + 1] = Float.floatToRawIntBits(normalizedV);
            // Texture is already colored by the palette; reset vertex color so nothing multiplies it.
            vertices[base + colorOffset] = 0xFFFFFFFF;
        }
        return new BakedQuad(vertices, -1, template.m_111306_(), sprite, template.m_111307_());
    }

    private static float clamp01(float value) {
        return value < 0.0F ? 0.0F : Math.min(value, 1.0F);
    }

    @Override
    public List<BakedQuad> m_213637_(@Nullable BlockState state, @Nullable Direction side,
            RandomSource rand) {
        return delegate.m_213637_(state, side, rand);
    }

    @Override
    public List<BakedQuad> getQuads(@Nullable BlockState state, @Nullable Direction side,
            RandomSource rand, ModelData data, @Nullable RenderType renderType) {
        return delegate.getQuads(state, side, rand, data, renderType);
    }

    @Override
    public boolean m_7541_() {
        return delegate.m_7541_();
    }

    @Override
    public boolean m_7539_() {
        return delegate.m_7539_();
    }

    @Override
    public boolean m_7547_() {
        return delegate.m_7547_();
    }

    @Override
    public boolean m_7521_() {
        return delegate.m_7521_();
    }

    @Override
    public TextureAtlasSprite m_6160_() {
        return delegate.m_6160_();
    }

    @Override
    public ItemTransforms m_7442_() {
        return delegate.m_7442_();
    }

    @Override
    public ItemOverrides m_7343_() {
        return delegate.m_7343_();
    }

    @Override
    public List<BakedModel> getRenderPasses(ItemStack renderStack, boolean rand) {
        RenderPlan current = getPlan();
        if (current.hasChanges) {
            return current.passes;
        }
        return delegate.getRenderPasses(renderStack, rand);
    }

    @Override
    public List<RenderType> getRenderTypes(ItemStack renderStack, boolean fabulous) {
        RenderPlan current = getPlan();
        if (!current.hasChanges) {
            return delegate.getRenderTypes(renderStack, fabulous);
        }
        List<RenderType> types = new ArrayList<>();
        for (BakedModel pass : current.passes) {
            types.addAll(pass.getRenderTypes(renderStack, fabulous));
        }
        return types;
    }

    @Override
    public BakedModel applyTransform(ItemDisplayContext context, PoseStack poseStack,
            boolean leftHand) {
        BakedModel transformed = delegate.applyTransform(context, poseStack, leftHand);
        if (transformed == null || transformed == delegate) {
            return this;
        }
        BakedModel wrapped = TintedModelBuilder.wrap(transformed, stack, entity, context, true);
        return wrapped == null ? transformed : wrapped;
    }

    private static final class RenderPlan {
        static final RenderPlan NO_CHANGE = new RenderPlan(List.of(), false);

        final List<BakedModel> passes;
        final boolean hasChanges;

        RenderPlan(List<BakedModel> passes, boolean hasChanges) {
            this.passes = passes;
            this.hasChanges = hasChanges;
        }
    }

    private abstract static class LayerPassModel implements BakedModel {
        final BakedModel delegate;

        LayerPassModel(BakedModel delegate) {
            this.delegate = delegate;
        }

        @Override
        public boolean m_7541_() {
            return delegate.m_7541_();
        }

        @Override
        public boolean m_7539_() {
            return delegate.m_7539_();
        }

        @Override
        public boolean m_7547_() {
            return delegate.m_7547_();
        }

        @Override
        public boolean m_7521_() {
            return delegate.m_7521_();
        }

        @Override
        public TextureAtlasSprite m_6160_() {
            return delegate.m_6160_();
        }

        @Override
        public ItemTransforms m_7442_() {
            return delegate.m_7442_();
        }

        @Override
        public ItemOverrides m_7343_() {
            return delegate.m_7343_();
        }

        @Override
        public List<BakedModel> getRenderPasses(ItemStack stack, boolean rand) {
            return Collections.singletonList(this);
        }
    }

    private static final class DynamicLayerPass extends LayerPassModel {
        private final List<BakedQuad> quads;
        private final RenderType renderType;

        DynamicLayerPass(BakedModel delegate, List<BakedQuad> quads, ResourceLocation texture) {
            super(delegate);
            this.quads = quads;
            this.renderType = RenderType.m_110467_(texture);
        }

        @Override
        public List<BakedQuad> m_213637_(@Nullable BlockState state, @Nullable Direction side,
                RandomSource rand) {
            if (state == null && side == null) {
                return quads;
            }
            return Collections.emptyList();
        }

        @Override
        public List<RenderType> getRenderTypes(ItemStack stack, boolean fabulous) {
            return Collections.singletonList(renderType);
        }
    }

    private static final class OriginalLayerPass extends LayerPassModel {
        private final List<BakedQuad> quads;

        OriginalLayerPass(BakedModel delegate, List<BakedQuad> quads) {
            super(delegate);
            this.quads = quads;
        }

        @Override
        public List<BakedQuad> m_213637_(@Nullable BlockState state, @Nullable Direction side,
                RandomSource rand) {
            if (state == null && side == null) {
                return quads;
            }
            return Collections.emptyList();
        }

        @Override
        public List<RenderType> getRenderTypes(ItemStack stack, boolean fabulous) {
            return delegate.getRenderTypes(stack, fabulous);
        }
    }
}
