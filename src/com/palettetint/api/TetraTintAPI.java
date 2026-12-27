package com.palettetint.api;

import com.palettetint.config.ItemRuleAssignments;
import com.palettetint.config.TakeoverConfig;
import com.palettetint.render.PaletteRuleManager;
import com.palettetint.render.template.TemplateProcessingManager;
import com.palettetint.render.template.TemplateImageProcessorResolver;
import com.palettetint.render.template.TemplateProcessor;
import com.palettetint.render.template.TemplateProcessorResolver;
import com.palettetint.rules.ItemPaletteRules;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

import javax.annotation.Nullable;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * @deprecated Use {@link PaletteTintAPI}. Retained as the compatibility entry point for
 * integrations written under the old Tetra Tint name.
 *
 * <p>Providers are queried in registration order. Returning null from a provider falls through
 * to the next provider and finally to the built-in fallback chain.</p>
 */
@Deprecated
public class TetraTintAPI {
    private static final List<TemplateProvider> TEMPLATE_PROVIDERS = new CopyOnWriteArrayList<>();
    private static final List<TemplateImageProvider> TEMPLATE_IMAGE_PROVIDERS =
            new CopyOnWriteArrayList<>();
    private static final List<ColorProvider> COLOR_PROVIDERS = new CopyOnWriteArrayList<>();
    private static final List<RuleProvider> RULE_PROVIDERS = new CopyOnWriteArrayList<>();
    private static final List<TakeoverRule> TAKEOVER_RULES = new CopyOnWriteArrayList<>();

    private static volatile Runnable clientRefreshHook = () -> {
    };

    protected TetraTintAPI() {
    }

    public static void registerTemplateProvider(TemplateProvider provider) {
        TEMPLATE_PROVIDERS.add(Objects.requireNonNull(provider, "provider"));
    }

    public static void unregisterTemplateProvider(TemplateProvider provider) {
        TEMPLATE_PROVIDERS.remove(provider);
    }

    /** Registers an in-memory grayscale template provider. */
    public static void registerTemplateImageProvider(TemplateImageProvider provider) {
        TEMPLATE_IMAGE_PROVIDERS.add(Objects.requireNonNull(provider, "provider"));
    }

    public static void unregisterTemplateImageProvider(TemplateImageProvider provider) {
        TEMPLATE_IMAGE_PROVIDERS.remove(provider);
    }

    /** Registers a named code-side template preprocessing operation. */
    public static void registerTemplateProcessor(String id, TemplateProcessor processor) {
        TemplateProcessingManager.get().registerProcessor(id, processor);
    }

    public static void unregisterTemplateProcessor(String id) {
        TemplateProcessingManager.get().unregisterProcessor(id);
    }

    /** Registers a dynamic selector that returns a named template processor id. */
    public static void registerTemplateProcessorResolver(TemplateProcessorResolver resolver) {
        TemplateProcessingManager.get().registerResolver(resolver);
    }

    public static void unregisterTemplateProcessorResolver(TemplateProcessorResolver resolver) {
        TemplateProcessingManager.get().unregisterResolver(resolver);
    }

    /** Registers a dynamic selector that can inspect raw template pixels. */
    public static void registerTemplateImageProcessorResolver(
            TemplateImageProcessorResolver resolver) {
        TemplateProcessingManager.get().registerImageResolver(resolver);
    }

    public static void unregisterTemplateImageProcessorResolver(
            TemplateImageProcessorResolver resolver) {
        TemplateProcessingManager.get().unregisterImageResolver(resolver);
    }

    public static Set<String> getTemplateProcessorIds() {
        return TemplateProcessingManager.get().getProcessorIds();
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

    /** Reads the explicit rule id stored on one item stack, or null. */
    @Nullable
    public static String getStackRuleId(ItemStack stack) {
        return ItemPaletteRules.getStackRule(stack);
    }

    /** Stores a rule id in the item stack NBT. Call on the server thread for multiplayer sync. */
    public static void setStackRuleId(ItemStack stack, String ruleId) {
        ItemPaletteRules.setStackRule(stack, ruleId);
    }

    /** Removes the item-stack NBT rule override. */
    public static void clearStackRuleId(ItemStack stack) {
        ItemPaletteRules.clearStackRule(stack);
    }

    /** Registers a dynamic resolver for item-level palette rule ids. */
    public static void registerItemRuleResolver(ItemRuleResolver resolver) {
        Objects.requireNonNull(resolver, "resolver");
        ItemPaletteRules.registerResolver(resolver);
    }

    public static void unregisterItemRuleResolver(ItemRuleResolver resolver) {
        ItemPaletteRules.unregisterResolver(resolver);
    }

    /** Registers a runtime item-id to rule-id binding. It is not written to config. */
    public static void registerItemBinding(ResourceLocation itemId, String ruleId) {
        ItemPaletteRules.registerBinding(itemId, ruleId);
    }

    public static void unregisterItemBinding(ResourceLocation itemId) {
        ItemPaletteRules.unregisterBinding(itemId);
    }

    /** Adds or updates a persisted exact item-id binding in {@code item_rules.json}. */
    public static void saveItemBinding(ResourceLocation itemId, String ruleId) {
        ItemRuleAssignments.get().setBinding(itemId, ruleId);
    }

    /** Removes a persisted exact item-id binding from {@code item_rules.json}. */
    public static void removeSavedItemBinding(ResourceLocation itemId) {
        ItemRuleAssignments.get().clearBinding(itemId);
    }

    /** Registers a programmatic Tetra/generic takeover predicate. */
    public static void registerTakeoverRule(TakeoverRule rule) {
        TAKEOVER_RULES.add(Objects.requireNonNull(rule, "rule"));
    }

    public static void unregisterTakeoverRule(TakeoverRule rule) {
        TAKEOVER_RULES.remove(rule);
    }

    public static List<TakeoverRule> getTakeoverRules() {
        return List.copyOf(TAKEOVER_RULES);
    }

    /** Registers or replaces a runtime palette rule. */
    public static void registerPaletteRule(PaletteRule rule) {
        PaletteRuleManager.get().registerRuntimeRule(rule);
    }

    public static boolean unregisterPaletteRule(String id) {
        return PaletteRuleManager.get().unregisterRuntimeRule(id);
    }

    /** Looks up a built-in, data-pack, config or runtime rule by id. */
    @Nullable
    public static PaletteRule getPresetRule(String id) {
        return PaletteRuleManager.get().getRuleById(id);
    }

    public static List<PaletteRule> getAllRules() {
        return PaletteRuleManager.get().getAllRules();
    }

    /** Reloads config/rule managers and asks client caches to clear when present. */
    public static void refresh() {
        TakeoverConfig.reload();
        ItemRuleAssignments.reload();
        TemplateProcessingManager.reload();
        PaletteRuleManager.get().reloadConfigRules();
        try {
            clientRefreshHook.run();
        } catch (RuntimeException ignored) {
            // Dedicated server has no client texture caches.
        }
    }

    /** Internal client-only cache invalidation hook. */
    public static void setClientRefreshHook(Runnable hook) {
        clientRefreshHook = Objects.requireNonNull(hook, "hook");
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
    public static com.palettetint.render.TemplateImage findTemplateImage(TintContext context) {
        for (TemplateImageProvider provider : TEMPLATE_IMAGE_PROVIDERS) {
            try {
                com.palettetint.render.TemplateImage image = provider.getTemplateImage(context);
                if (image != null) {
                    return image;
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

    public static boolean hasDynamicRuleProviders() {
        return !RULE_PROVIDERS.isEmpty();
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

    /** Resolves NBT, API and config item rule ids without resolving a full PaletteRule. */
    @Nullable
    public static String findItemRuleId(ItemStack stack, @Nullable ResourceLocation itemId) {
        return ItemPaletteRules.resolveRuleId(stack, itemId);
    }
}
