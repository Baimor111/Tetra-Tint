package com.palettetint.api;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

import javax.annotation.Nullable;

/**
 * Dynamic item-level palette rule resolver. Return a registered rule id, or null to continue
 * through NBT, runtime bindings and configuration bindings.
 */
@FunctionalInterface
public interface ItemRuleResolver {
    @Nullable
    String getRuleId(ItemStack stack, @Nullable ResourceLocation itemId);
}
