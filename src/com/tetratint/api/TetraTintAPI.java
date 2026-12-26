package com.tetratint.api;

import com.tetratint.render.PaletteRuleManager;

import net.minecraft.resources.ResourceLocation;

import javax.annotation.Nullable;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Public integration API for other mods.
 *
 * <p>Providers are queried in registration order. Returning null from a provider falls through
 * to the next provider and finally to the built-in fallback chain.</p>
 */
public final class TetraTintAPI {
    private static final List<TemplateProvider> TEMPLATE_PROVIDERS = new CopyOnWriteArrayList<>();
    private static final List<ColorProvider> COLOR_PROVIDERS = new CopyOnWriteArrayList<>();
    private static final List<RuleProvider> RULE_PROVIDERS = new CopyOnWriteArrayList<>();

    private TetraTintAPI() {
    }

    public static void registerTemplateProvider(TemplateProvider provider) {
        TEMPLATE_PROVIDERS.add(Objects.requireNonNull(provider, "provider"));
    }

    public static void unregisterTemplateProvider(TemplateProvider provider) {
        TEMPLATE_PROVIDERS.remove(provider);
    }

    public static void registerColorProvider(ColorProvider provider) {
        COLOR_PROVIDERS.add(Objects.requireNonNull(provider, "provider"));
    }

    public static void unregisterColorProvider(ColorProvider provider) {
        COLOR_PROVIDERS.remove(provider);
    }

    public static void registerRuleProvider(RuleProvider provider) {
        RULE_PROVIDERS.add(Objects.requireNonNull(provider, "provider"));
    }

    public static void unregisterRuleProvider(RuleProvider provider) {
        RULE_PROVIDERS.remove(provider);
    }

    /** Looks up a built-in, data-pack or config rule by id. */
    @Nullable
    public static PaletteRule getPresetRule(String id) {
        return PaletteRuleManager.get().getRuleById(id);
    }

    public static List<PaletteRule> getAllRules() {
        return PaletteRuleManager.get().getAllRules();
    }

    @Nullable
    public static ResourceLocation findTemplate(TintContext context) {
        for (TemplateProvider provider : TEMPLATE_PROVIDERS) {
            try {
                ResourceLocation location = provider.getTemplate(context);
                if (location != null) {
                    return location;
                }
            } catch (RuntimeException ignored) {
            }
        }
        return null;
    }

    @Nullable
    public static Integer findColor(TintContext context) {
        for (ColorProvider provider : COLOR_PROVIDERS) {
            try {
                Integer color = provider.getColor(context);
                if (color != null) {
                    return color & 0xFFFFFF;
                }
            } catch (RuntimeException ignored) {
            }
        }
        return null;
    }

    @Nullable
    public static PaletteRule findRule(TintContext context) {
        for (RuleProvider provider : RULE_PROVIDERS) {
            try {
                PaletteRule rule = provider.getRule(context);
                if (rule != null) {
                    return rule;
                }
            } catch (RuntimeException ignored) {
            }
        }
        return null;
    }
}