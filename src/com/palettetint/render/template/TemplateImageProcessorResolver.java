package com.palettetint.render.template;

import com.palettetint.api.TintContext;
import com.palettetint.render.TemplateImage;

import javax.annotation.Nullable;

/**
 * Selects a registered template processor using the raw template pixels as additional evidence.
 * Returning {@code null} falls through to the next external selector and then configuration.
 */
@FunctionalInterface
public interface TemplateImageProcessorResolver {
    @Nullable
    String selectProcessorId(TemplateImage rawImage, TintContext context, String source);
}
