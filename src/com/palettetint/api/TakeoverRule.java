package com.palettetint.api;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

import javax.annotation.Nullable;

/**
 * Programmatic takeover predicate for other mods.
 *
 * <p>Every method defaults to {@code false}; implement only the domain your mod needs.</p>
 */
public interface TakeoverRule {
    default boolean testTetra(@Nullable ResourceLocation itemId, @Nullable String partId,
            @Nullable String slot) {
        return false;
    }

    default boolean testItem(ItemStack stack, @Nullable ResourceLocation itemId) {
        return false;
    }
}
