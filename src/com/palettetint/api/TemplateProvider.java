package com.palettetint.api;

import net.minecraft.resources.ResourceLocation;

import javax.annotation.Nullable;

/**
 * Supplies a custom grayscale template texture for a layer.
 *
 * <p>The returned location is an asset path relative to {@code assets/<namespace>/}, for example
 * {@code new ResourceLocation("mymod", "textures/tetra_tint/blade.png")} loads
 * {@code assets/mymod/textures/tetra_tint/blade.png}.</p>
 */
@FunctionalInterface
public interface TemplateProvider {
    @Nullable
    ResourceLocation getTemplate(TintContext context);
}