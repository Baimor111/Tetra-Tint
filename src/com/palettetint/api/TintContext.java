package com.palettetint.api;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

import javax.annotation.Nullable;

/** Read-only information about one modular item layer that is being tinted. */
public final class TintContext {
    private final ItemStack stack;
    private final ResourceLocation itemId;
    private final String partId;
    private final String slot;
    private final String materialKey;
    private final String materialCategory;
    private final ResourceLocation originalTexture;
    @Nullable
    private final ResourceLocation materialTextureLocation;
    private final String textureType;
    private final int originalTint;
    private final int materialTextureTint;
    private final int materialGlyphTint;

    public TintContext(ItemStack stack, ResourceLocation itemId, String partId, String slot,
            String materialKey, String materialCategory, ResourceLocation originalTexture,
            @Nullable ResourceLocation materialTextureLocation,
            String textureType, int originalTint, int materialTextureTint, int materialGlyphTint) {
        this.stack = stack;
        this.itemId = itemId;
        this.partId = partId == null ? "" : partId;
        this.slot = slot == null ? "" : slot;
        this.materialKey = materialKey == null ? "" : materialKey;
        this.materialCategory = materialCategory == null ? "" : materialCategory;
        this.originalTexture = originalTexture;
        this.materialTextureLocation = materialTextureLocation;
        this.textureType = textureType == null ? "" : textureType;
        this.originalTint = originalTint;
        this.materialTextureTint = materialTextureTint;
        this.materialGlyphTint = materialGlyphTint;
    }

    /** Creates a context for an ordinary, non-Tetra item sprite. */
    public static TintContext forGenericItem(ItemStack stack, ResourceLocation itemId,
            @Nullable ResourceLocation originalTexture, int tintRgb) {
        int tint = tintRgb & 0xFFFFFF;
        return new TintContext(stack, itemId, "", "", "", "", originalTexture, null,
                "generic", tint, tint, 0);
    }

    public boolean isGenericItem() {
        return "generic".equals(textureType) && partId.isEmpty() && slot.isEmpty();
    }

    public ItemStack getStack() {
        return stack;
    }

    public ResourceLocation getItemId() {
        return itemId;
    }

    /** Tetra module path such as {@code sword/basic_blade}; may be empty if unknown. */
    public String getPartId() {
        return partId;
    }

    /** Tetra slot such as {@code sword/blade}. */
    public String getSlot() {
        return slot;
    }

    /** Material key such as {@code iron} or {@code diamond}. */
    public String getMaterialKey() {
        return materialKey;
    }

    /** Material category such as {@code metal}, {@code gem}, {@code wood}. */
    public String getMaterialCategory() {
        return materialCategory;
    }

    /** The atlased texture location this layer originally uses. */
    @Nullable
    public ResourceLocation getOriginalTexture() {
        return originalTexture;
    }

    /** Texture location before slot suffixing, used to derive the material's {@code metal} variant. */
    @Nullable
    public ResourceLocation getMaterialTextureLocation() {
        return materialTextureLocation;
    }

    /** Selected Tetra texture type, e.g. {@code metal}, {@code shiny}, {@code crude}. */
    public String getTextureType() {
        return textureType;
    }

    /** Tint currently attached to the layer (ARGB, alpha is usually 0xFF). */
    public int getOriginalTint() {
        return originalTint;
    }

    public int getMaterialTextureTint() {
        return materialTextureTint;
    }

    public int getMaterialGlyphTint() {
        return materialGlyphTint;
    }
}