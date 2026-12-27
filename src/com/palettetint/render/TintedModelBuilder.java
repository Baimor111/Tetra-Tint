package com.palettetint.render;

import com.palettetint.config.TakeoverConfig;

import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.registries.ForgeRegistries;

import se.mickelus.tetra.items.modular.IModularItem;

import javax.annotation.Nullable;

/** Selects the Tetra layer pipeline or the generic ordinary-item pipeline. */
public final class TintedModelBuilder {
    private TintedModelBuilder() {
    }

    @Nullable
    public static BakedModel wrap(@Nullable BakedModel original, @Nullable ItemStack stack,
            @Nullable LivingEntity entity, @Nullable ItemDisplayContext context,
            boolean transformed) {
        if (original == null
                || original instanceof TintedBakedModel
                || original instanceof GenericTintedBakedModel) {
            return original;
        }
        if (stack == null || stack.m_41619_() || !TakeoverConfig.get().isEnabled()) {
            return original;
        }

        ItemStack copy = stack.m_41777_();
        if (stack.m_41720_() instanceof IModularItem) {
            if (!TakeoverConfig.get().isTetraEnabled()) {
                return original;
            }
            return new TintedBakedModel(original, copy, entity, context);
        }

        ResourceLocation itemId = ForgeRegistries.ITEMS.getKey(stack.m_41720_());
        if (!GenericTintedBakedModel.shouldWrap(original, stack, itemId)) {
            return original;
        }
        return new GenericTintedBakedModel(original, copy, itemId, entity, context);
    }
}
