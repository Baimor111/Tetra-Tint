package com.palettetint.render.template;

import com.palettetint.api.TintContext;

import javax.annotation.Nullable;

/**
 * Dynamically selects a registered template processor id for one resolved template.
 * Returning {@code null} falls through to assignment configuration and source defaults.
 *
 * <p>Use {@link TemplateImageProcessorResolver} when selection must inspect raw pixels.</p>
 */
@FunctionalInterface
public interface TemplateProcessorResolver {
    @Nullable
    String getProcessorId(TintContext context, String source);
}
