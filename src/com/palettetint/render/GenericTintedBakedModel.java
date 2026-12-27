package com.palettetint.render;

import com.palettetint.TetraTintMod;
import com.palettetint.api.PaletteRule;
import com.palettetint.api.TetraTintAPI;
import com.palettetint.api.TintContext;
import com.palettetint.config.TakeoverConfig;
import com.palettetint.rules.ItemPaletteRules;
import com.palettetint.rules.RuleResolution;

import com.mojang.blaze3d.vertex.PoseStack;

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

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Generic item model wrapper for non-Tetra items.
 *
 * <p>All quads are grouped by atlas sprite, recolored, packed into one generated atlas and
 * rendered in a single pass. Models with custom renderers or multiple original render passes are
 * left untouched because their geometry cannot safely be flattened this way.</p>
 */
public final class GenericTintedBakedModel implements BakedModel {
    private final BakedModel delegate;
    private final ItemStack stack;
    @Nullable
    private final LivingEntity entity;
    @Nullable
    private final ItemDisplayContext displayContext;
    private final ResourceLocation itemId;

    private volatile RenderPlan plan;
    private volatile int planGeneration = Integer.MIN_VALUE;

    GenericTintedBakedModel(BakedModel delegate, ItemStack stack, ResourceLocation itemId,
            @Nullable LivingEntity entity, @Nullable ItemDisplayContext displayContext) {
        this.delegate = delegate;
        this.stack = stack;
        this.itemId = itemId;
        this.entity = entity;
        this.displayContext = displayContext;
    }

    public static boolean shouldWrap(BakedModel model, ItemStack stack,
            @Nullable ResourceLocation itemId) {
        if (model == null || itemId == null || model.m_7521_()) {
            return false;
        }
        TakeoverConfig config = TakeoverConfig.get();
        if (!config.matchesItem(stack, itemId)) {
            return false;
        }
        // Rule/color/template gates are evaluated in buildPlan in the required runtime order.
        // Wrapping itself is cheap and returns the original model when any gate rejects the item.
        return true;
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
            // 1. Takeover scope. Config may have been reloaded after the model was wrapped.
            if (!TakeoverConfig.get().matchesItem(stack, itemId)) {
                return RenderPlan.NO_CHANGE;
            }

            List<BakedQuad> quads = delegate.m_213637_(null, null, RandomSource.m_216327_());
            if (quads == null || quads.isEmpty()) {
                return RenderPlan.NO_CHANGE;
            }
            if (delegate.getRenderPasses(stack, false).size() > 1) {
                return RenderPlan.NO_CHANGE;
            }

            Map<GroupKey, Group> groups = new LinkedHashMap<>();
            Map<String, Integer> apiColors = new HashMap<>();

            // Ordinary items are only recolored when an integration supplies a color or the quad
            // has an effective vanilla ItemColors tint index. A completely uncolored item keeps
            // its original baked model. Split by resolved color because one sprite can contain
            // multiple tint indices.
            for (BakedQuad quad : quads) {
                TextureAtlasSprite sprite = quad.m_173410_();
                if (sprite == null) {
                    return RenderPlan.NO_CHANGE;
                }
                ResourceLocation spriteName = sprite.m_245424_() == null ? null
                        : sprite.m_245424_().m_246162_();
                String textureKey = spriteName == null ? "" : spriteName.toString();

                Integer apiColor;
                if (apiColors.containsKey(textureKey)) {
                    apiColor = apiColors.get(textureKey);
                } else {
                    TintContext apiContext =
                            TintContext.forGenericItem(stack, itemId, spriteName, 0);
                    apiColor = TetraTintAPI.findColor(apiContext);
                    apiColors.put(textureKey, apiColor);
                }

                Integer color;
                if (apiColor != null) {
                    color = apiColor;
                } else {
                    color = GenericItemTints.getQuadTint(stack, quad.m_111305_());
                }
                if (color == null) {
                    return RenderPlan.NO_CHANGE;
                }

                final int resolvedColor = color;
                GroupKey key = new GroupKey(sprite, spriteName, resolvedColor);
                groups.computeIfAbsent(key,
                                ignored -> new Group(sprite, spriteName, resolvedColor))
                        .quads.add(quad);
            }

            List<Group> groupList = new ArrayList<>(groups.values());
            List<Cell> cells = new ArrayList<>(groupList.size());
            List<BakedQuad> outputQuads = new ArrayList<>(quads.size());
            int cellWidth = 1;
            int cellHeight = 1;

            for (Group group : groupList) {
                TextureAtlasSprite sprite = group.sprite;
                List<BakedQuad> groupQuads = group.quads;
                TintContext context =
                        TintContext.forGenericItem(stack, itemId, group.spriteName, group.color);

                PaletteRule rule = TetraTintAPI.findRule(context);
                String ruleId;
                if (rule != null) {
                    ruleId = rule.id;
                } else {
                    RuleResolution resolution = ItemPaletteRules.resolveRule(stack, itemId);
                    ruleId = resolution == null ? null : resolution.ruleId();
                    if (ruleId != null) {
                        rule = PaletteRuleManager.get().getRuleById(ruleId);
                        if (rule == null) {
                            TetraTintMod.LOGGER.warn(
                                    "Unknown palette rule '{}' for generic item {}", ruleId, itemId);
                            return RenderPlan.NO_CHANGE;
                        }
                    }
                }
                if (rule == null) {
                    return RenderPlan.NO_CHANGE;
                }

                TemplateResolver.Result template = TemplateResolver.resolve(context, groupQuads);
                if (template == null) {
                    return RenderPlan.NO_CHANGE;
                }
                TemplateImage image = template.image.recolor(rule, group.color);
                int cellX = cells.size();
                cells.add(new Cell(image, cellX));
                cellWidth = Math.max(cellWidth, image.width);
                cellHeight = Math.max(cellHeight, image.height);
            }

            int columns = (int) Math.ceil(Math.sqrt(cells.size()));
            int rows = (cells.size() + columns - 1) / columns;
            int atlasWidth = columns * cellWidth;
            int atlasHeight = rows * cellHeight;
            int[] atlasPixels = new int[atlasWidth * atlasHeight];

            for (int i = 0; i < cells.size(); i++) {
                Cell cell = cells.get(i);
                int column = i % columns;
                int row = i / columns;
                int originX = column * cellWidth;
                int originY = row * cellHeight;
                cell.originX = originX;
                cell.originY = originY;
                cell.atlasWidth = atlasWidth;
                cell.atlasHeight = atlasHeight;
                for (int y = 0; y < cell.image.height; y++) {
                    int sourceStart = y * cell.image.width;
                    int targetStart = (originY + y) * atlasWidth + originX;
                    System.arraycopy(cell.image.pixels, sourceStart, atlasPixels, targetStart,
                            cell.image.width);
                }
            }

            for (int i = 0; i < cells.size(); i++) {
                Cell cell = cells.get(i);
                Group group = groupList.get(i);
                for (BakedQuad quad : group.quads) {
                    outputQuads.add(remapQuad(quad, group.sprite, cell));
                }
            }

            TemplateImage atlas = new TemplateImage(atlasWidth, atlasHeight, atlasPixels);
            String cacheKey = "generic|" + itemId + "|" + atlasWidth + 'x' + atlasHeight + '|'
                    + Long.toHexString(atlas.contentHash());
            ResourceLocation texture = DynamicTextureCache.getOrCreate(cacheKey, atlas);
            return new RenderPlan(List.of(new GenericPass(delegate, outputQuads, texture)), true);
        } catch (RuntimeException exception) {
            TetraTintMod.LOGGER.error("Failed to build generic tinted model for {}", itemId,
                    exception);
            return RenderPlan.NO_CHANGE;
        }
    }

    private static BakedQuad remapQuad(BakedQuad source, TextureAtlasSprite sprite, Cell cell) {
        int stride = IQuadTransformer.STRIDE;
        int colorOffset = IQuadTransformer.COLOR;
        int uvOffset = IQuadTransformer.UV0;
        int[] vertices = source.m_111303_().clone();

        float u0 = sprite.m_118409_();
        float u1 = sprite.m_118410_();
        float v0 = sprite.m_118411_();
        float v1 = sprite.m_118412_();
        float du = u1 - u0;
        float dv = v1 - v0;

        for (int vertex = 0; vertex < 4; vertex++) {
            int base = vertex * stride;
            float u = Float.intBitsToFloat(vertices[base + uvOffset]);
            float v = Float.intBitsToFloat(vertices[base + uvOffset + 1]);
            float normalizedU = du == 0.0F ? 0.0F : clamp01((u - u0) / du);
            float normalizedV = dv == 0.0F ? 0.0F : clamp01((v - v0) / dv);

            float atlasU = (cell.originX + normalizedU * cell.image.width) / cell.atlasWidth;
            float atlasV = (cell.originY + normalizedV * cell.image.height) / cell.atlasHeight;
            vertices[base + uvOffset] = Float.floatToRawIntBits(atlasU);
            vertices[base + uvOffset + 1] = Float.floatToRawIntBits(atlasV);
            vertices[base + colorOffset] = 0xFFFFFFFF;
        }
        return new BakedQuad(vertices, -1, source.m_111306_(), sprite, source.m_111307_());
    }

    private static float clamp01(float value) {
        return value < 0.0F ? 0.0F : Math.min(value, 1.0F);
    }

    @Override
    public List<BakedQuad> m_213637_(@Nullable BlockState state, @Nullable Direction side,
            RandomSource random) {
        return delegate.m_213637_(state, side, random);
    }

    @Override
    public List<BakedQuad> getQuads(@Nullable BlockState state, @Nullable Direction side,
            RandomSource random, ModelData modelData, @Nullable RenderType renderType) {
        return delegate.getQuads(state, side, random, modelData, renderType);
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
        return false;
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
    public List<BakedModel> getRenderPasses(ItemStack renderStack, boolean fabulous) {
        RenderPlan plan = getPlan();
        return plan.hasChanges ? plan.passes : delegate.getRenderPasses(renderStack, fabulous);
    }

    @Override
    public List<RenderType> getRenderTypes(ItemStack renderStack, boolean fabulous) {
        RenderPlan plan = getPlan();
        if (!plan.hasChanges) {
            return delegate.getRenderTypes(renderStack, fabulous);
        }
        List<RenderType> types = new ArrayList<>();
        for (BakedModel pass : plan.passes) {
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

    private static final class GroupKey {
        final TextureAtlasSprite sprite;
        final ResourceLocation spriteName;
        final int color;

        GroupKey(TextureAtlasSprite sprite, ResourceLocation spriteName, int color) {
            this.sprite = sprite;
            this.spriteName = spriteName;
            this.color = color;
        }

        @Override
        public boolean equals(Object other) {
            if (this == other) {
                return true;
            }
            if (!(other instanceof GroupKey key)) {
                return false;
            }
            return color == key.color
                    && Objects.equals(sprite, key.sprite)
                    && Objects.equals(spriteName, key.spriteName);
        }

        @Override
        public int hashCode() {
            return Objects.hash(sprite, spriteName, color);
        }
    }

    private static final class Group {
        final TextureAtlasSprite sprite;
        final ResourceLocation spriteName;
        final int color;
        final List<BakedQuad> quads = new ArrayList<>();

        Group(TextureAtlasSprite sprite, ResourceLocation spriteName, int color) {
            this.sprite = sprite;
            this.spriteName = spriteName;
            this.color = color;
        }
    }

    private static final class Cell {
        final TemplateImage image;
        final int order;
        int originX;
        int originY;
        int atlasWidth = 1;
        int atlasHeight = 1;

        Cell(TemplateImage image, int order) {
            this.image = image;
            this.order = order;
        }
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

    private static final class GenericPass implements BakedModel {
        private final BakedModel parent;
        private final List<BakedQuad> quads;
        private final RenderType renderType;

        GenericPass(BakedModel parent, List<BakedQuad> quads, ResourceLocation texture) {
            this.parent = parent;
            this.quads = quads;
            this.renderType = RenderType.m_110467_(texture);
        }

        @Override
        public List<BakedQuad> m_213637_(@Nullable BlockState state, @Nullable Direction side,
                RandomSource random) {
            if (state == null && side == null) {
                return quads;
            }
            return Collections.emptyList();
        }

        @Override
        public List<RenderType> getRenderTypes(ItemStack stack, boolean fabulous) {
            return Collections.singletonList(renderType);
        }

        @Override
        public List<BakedModel> getRenderPasses(ItemStack stack, boolean fabulous) {
            return Collections.singletonList(this);
        }

        @Override
        public boolean m_7541_() {
            return parent.m_7541_();
        }

        @Override
        public boolean m_7539_() {
            return parent.m_7539_();
        }

        @Override
        public boolean m_7547_() {
            return parent.m_7547_();
        }

        @Override
        public boolean m_7521_() {
            return false;
        }

        @Override
        public TextureAtlasSprite m_6160_() {
            return parent.m_6160_();
        }

        @Override
        public ItemTransforms m_7442_() {
            return parent.m_7442_();
        }

        @Override
        public ItemOverrides m_7343_() {
            return parent.m_7343_();
        }
    }
}
