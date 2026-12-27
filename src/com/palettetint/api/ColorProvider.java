package com.palettetint.api;

import javax.annotation.Nullable;

/** Supplies a material color as 0xRRGGBB. Return null to continue with the next fallback. */
@FunctionalInterface
public interface ColorProvider {
    @Nullable
    Integer getColor(TintContext context);
}