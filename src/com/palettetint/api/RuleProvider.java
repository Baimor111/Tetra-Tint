package com.palettetint.api;

import javax.annotation.Nullable;

/** Supplies a palette rule. Return null to continue with automatic matching. */
@FunctionalInterface
public interface RuleProvider {
    @Nullable
    PaletteRule getRule(TintContext context);
}