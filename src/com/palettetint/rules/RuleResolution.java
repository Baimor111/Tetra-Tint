package com.palettetint.rules;

import javax.annotation.Nullable;

/** A resolved item rule id and the source that supplied it. */
public record RuleResolution(String ruleId, String source) {
    @Nullable
    public static RuleResolution of(@Nullable String ruleId, String source) {
        return ruleId == null || ruleId.isBlank() ? null : new RuleResolution(ruleId, source);
    }
}
