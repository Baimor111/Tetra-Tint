package com.tetratint.render;

import com.tetratint.config.TakeoverConfig;

import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;

import se.mickelus.tetra.items.modular.IModularItem;

import javax.annotation.Nullable;

/** Creates the tinted BakedModel wrapper when the stack is a Tetra modular item. */
public final class TintedModelBuilder {
    private TintedModelBuilder() {
    }

    @Nullable
    public static BakedModel wrap(@Nullable BakedModel original, @Nullable ItemStack stack,
            @Nullable LivingEntity entity, @Nullable ItemDisplayContext context,
            boolean transformed) {
        if (original == null || original instanceof TintedBakedModel) {
            return original;
        }
        if (stack == null || stack.m_41619_() || !(stack.m_41720_() instanceof IModularItem)) {
            return original;
        }
        if (!TakeoverConfig.get().isEnabled()) {
            return original;
        }
        ItemStack copy = stack.m_41777_();
        return new TintedBakedModel(original, copy, entity, context);
    }
}