package com.palettetint.duck;

import net.minecraft.resources.ResourceLocation;

/**
 * Duck interface attached to Tetra's GridTextureModelData objects so model baking and rendering
 * can keep the material and module identity after Tetra copies/transforms the model data.
 */
public interface TintedModelData {
    String tt_getPartKey();

    void tt_setPartKey(String partKey);

    String tt_getSlot();

    void tt_setSlot(String slot);

    String tt_getMaterialKey();

    void tt_setMaterialKey(String materialKey);

    String tt_getCategory();

    void tt_setCategory(String category);

    int tt_getTextureTint();

    void tt_setTextureTint(int textureTint);

    int tt_getGlyphTint();

    void tt_setGlyphTint(int glyphTint);

    ResourceLocation tt_getMaterialLocation();

    void tt_setMaterialLocation(ResourceLocation location);
}
