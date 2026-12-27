package com.palettetint.mixin;

import com.palettetint.duck.TintedModelData;
import net.minecraft.resources.ResourceLocation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import se.mickelus.tetra.module.data.MaterialData;
import se.mickelus.tetra.module.model.GridTextureModelData;

import java.util.List;

/** Records material identity and texture type on every material-derived Tetra layer. */
@Mixin(value = GridTextureModelData.class, remap = false)
public abstract class GridTextureModelDataMixin implements TintedModelData {
    @Unique
    private String tt_partKey;
    @Unique
    private String tt_slot;
    @Unique
    private String tt_materialKey;
    @Unique
    private String tt_category;
    @Unique
    private int tt_textureTint;
    @Unique
    private int tt_glyphTint;
    @Unique
    private ResourceLocation tt_materialLocation;

    @Inject(method = "forMaterial", at = @At("RETURN"), remap = false)
    private void tetraTint$tagMaterial(List<String> availableTextures, MaterialData material,
            CallbackInfoReturnable<GridTextureModelData> cir) {
        GridTextureModelData result = cir.getReturnValue();
        if (result == null || material == null) {
            return;
        }
        TintedModelData data = (TintedModelData) (Object) result;
        data.tt_setMaterialKey(material.key);
        data.tt_setCategory(material.category);
        int textureTint = 0;
        int glyphTint = 0;
        if (material.tints != null) {
            textureTint = material.tints.texture & 0xFFFFFF;
            glyphTint = material.tints.glyph & 0xFFFFFF;
        }
        data.tt_setTextureTint(textureTint);
        data.tt_setGlyphTint(glyphTint);
        data.tt_setMaterialLocation(result.getLocation());
    }

    @Inject(method = "copy", at = @At("RETURN"), remap = false)
    private void tetraTint$copyMetadata(CallbackInfoReturnable<GridTextureModelData> cir) {
        GridTextureModelData result = cir.getReturnValue();
        if (result == null || result == (Object) this) {
            return;
        }
        TintedModelData from = (TintedModelData) (Object) this;
        TintedModelData to = (TintedModelData) (Object) result;
        to.tt_setPartKey(from.tt_getPartKey());
        to.tt_setSlot(from.tt_getSlot());
        to.tt_setMaterialKey(from.tt_getMaterialKey());
        to.tt_setCategory(from.tt_getCategory());
        to.tt_setTextureTint(from.tt_getTextureTint());
        to.tt_setGlyphTint(from.tt_getGlyphTint());
        to.tt_setMaterialLocation(from.tt_getMaterialLocation());
    }

    @Override
    public String tt_getPartKey() {
        return tt_partKey;
    }

    @Override
    public void tt_setPartKey(String partKey) {
        this.tt_partKey = partKey;
    }

    @Override
    public String tt_getSlot() {
        return tt_slot;
    }

    @Override
    public void tt_setSlot(String slot) {
        this.tt_slot = slot;
    }

    @Override
    public String tt_getMaterialKey() {
        return tt_materialKey;
    }

    @Override
    public void tt_setMaterialKey(String materialKey) {
        this.tt_materialKey = materialKey;
    }

    @Override
    public String tt_getCategory() {
        return tt_category;
    }

    @Override
    public void tt_setCategory(String category) {
        this.tt_category = category;
    }

    @Override
    public int tt_getTextureTint() {
        return tt_textureTint;
    }

    @Override
    public void tt_setTextureTint(int textureTint) {
        this.tt_textureTint = textureTint;
    }

    @Override
    public int tt_getGlyphTint() {
        return tt_glyphTint;
    }

    @Override
    public void tt_setGlyphTint(int glyphTint) {
        this.tt_glyphTint = glyphTint;
    }

    @Override
    public ResourceLocation tt_getMaterialLocation() {
        return tt_materialLocation;
    }

    @Override
    public void tt_setMaterialLocation(ResourceLocation location) {
        this.tt_materialLocation = location;
    }
}
