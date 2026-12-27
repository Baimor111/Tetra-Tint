package com.palettetint.api;

import com.palettetint.render.TemplateImage;

import javax.annotation.Nullable;

/**
 * Supplies an in-memory grayscale template. Unlike {@link TemplateProvider}, this does not require
 * the template to exist as a resource location.
 */
@FunctionalInterface
public interface TemplateImageProvider {
    @Nullable
    TemplateImage getTemplateImage(TintContext context);
}
