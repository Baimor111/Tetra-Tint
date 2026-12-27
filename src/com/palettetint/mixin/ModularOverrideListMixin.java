package com.palettetint.mixin;

import com.palettetint.render.TintedModelBuilder;

import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import se.mickelus.tetra.client.model.ModularOverrideList;

/**
 * Wraps the baked modular item model returned by Tetra with a model that replaces taken-over
 * layers with palette-recolored dynamic textures.
 */
@Mixin(value = ModularOverrideList.class, remap = false)
public abstract class ModularOverrideListMixin {
    @Inject(method = "getOverrideModel", at = @At("RETURN"), cancellable = true, remap = false)
    private void tetraTint$wrapModel(ItemStack stack, Level level, LivingEntity entity,
            CallbackInfoReturnable<BakedModel> cir) {
        BakedModel original = cir.getReturnValue();
        if (original == null) {
            return;
        }
        BakedModel wrapped = TintedModelBuilder.wrap(original, stack, entity, null, false);
        if (wrapped != null && wrapped != original) {
            cir.setReturnValue(wrapped);
        }
    }
}
