package com.palettetint.mixin;

import com.palettetint.render.TintedModelBuilder;

import net.minecraft.client.renderer.entity.ItemRenderer;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Wraps ordinary item models after vanilla resolves stack-specific overrides. */
@Mixin(ItemRenderer.class)
public abstract class ItemRendererMixin {
    @Inject(method = "m_174264_", at = @At("RETURN"), cancellable = true, remap = false)
    private void tetraTint$wrapGenericItemModel(ItemStack stack, Level level,
            LivingEntity entity, int seed, CallbackInfoReturnable<BakedModel> cir) {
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
