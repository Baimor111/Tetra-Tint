package com.palettetint.render.template;

import com.palettetint.api.TintContext;
import com.palettetint.render.TemplateImage;

import javax.annotation.Nullable;

/**
 * Transforms a raw template image into the grayscale image consumed by palette rules.
 * Implementations must preserve the image dimensions and should preserve alpha.
 */
@FunctionalInterface
public interface TemplateProcessor {
    TemplateImage process(TemplateImage input, TintContext context, String source);
}
