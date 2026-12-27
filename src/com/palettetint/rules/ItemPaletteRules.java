package com.palettetint.rules;

import com.palettetint.api.ItemRuleResolver;
import com.palettetint.config.ItemRuleAssignments;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.nbt.CompoundTag;

import javax.annotation.Nullable;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Item-level palette-rule lookup and mutation.
 *
 * <p>Explicit stack NBT has priority over runtime API bindings and configuration assignments.
 * Dynamic {@link ItemRuleResolver} instances are queried before persistent bindings so another
 * mod can enforce context-sensitive rules.</p>
 */
public final class ItemPaletteRules {
    public static final String NBT_KEY = "palette_tint:rule";
    public static final String LEGACY_NBT_KEY = "tetra_tint:palette_rule";

    private static final List<ItemRuleResolver> RESOLVERS = new CopyOnWriteArrayList<>();
    private static final Map<ResourceLocation, String> RUNTIME_BINDINGS = new ConcurrentHashMap<>();

    private ItemPaletteRules() {
    }

    public static void registerResolver(ItemRuleResolver resolver) {
        RESOLVERS.add(resolver);
    }

    public static void unregisterResolver(ItemRuleResolver resolver) {
        RESOLVERS.remove(resolver);
    }

    public static void registerBinding(ResourceLocation itemId, String ruleId) {
        RUNTIME_BINDINGS.put(itemId, normalize(ruleId));
    }

    public static void unregisterBinding(ResourceLocation itemId) {
        RUNTIME_BINDINGS.remove(itemId);
    }

    @Nullable
    public static String getStackRule(ItemStack stack) {
        if (stack.m_41619_()) {
            return null;
        }
        CompoundTag tag = stack.m_41783_();
        if (tag == null) {
            return null;
        }
        String key = tag.m_128403_(NBT_KEY) ? NBT_KEY
                : tag.m_128403_(LEGACY_NBT_KEY) ? LEGACY_NBT_KEY : null;
        if (key == null) {
            return null;
        }
        String value = tag.m_128461_(key);
        return value == null || value.isBlank() ? null : normalize(value);
    }

    public static void setStackRule(ItemStack stack, String ruleId) {
        if (stack.m_41619_()) {
            return;
        }
        CompoundTag tag = stack.m_41784_();
        tag.m_128359_(NBT_KEY, normalize(ruleId));
        tag.m_128473_(LEGACY_NBT_KEY);
    }

    public static void clearStackRule(ItemStack stack) {
        if (stack.m_41619_()) {
            return;
        }
        CompoundTag tag = stack.m_41783_();
        if (tag != null) {
            tag.m_128473_(NBT_KEY);
            tag.m_128473_(LEGACY_NBT_KEY);
        }
    }

    @Nullable
    public static String resolveRuleId(ItemStack stack, @Nullable ResourceLocation itemId) {
        RuleResolution resolution = resolveRule(stack, itemId);
        return resolution == null ? null : resolution.ruleId();
    }

    @Nullable
    public static RuleResolution resolveRule(ItemStack stack, @Nullable ResourceLocation itemId) {
        if (stack.m_41619_()) {
            return null;
        }

        String nbt = getStackRule(stack);
        if (nbt != null) {
            return new RuleResolution(nbt, "item_nbt");
        }

        for (ItemRuleResolver resolver : RESOLVERS) {
            try {
                String resolved = resolver.getRuleId(stack, itemId);
                if (resolved != null && !resolved.isBlank()) {
                    return new RuleResolution(normalize(resolved), "item_rule_resolver");
                }
            } catch (RuntimeException ignored) {
                // A broken integration must not break item rendering.
            }
        }

        if (itemId != null) {
            String runtime = RUNTIME_BINDINGS.get(itemId);
            if (runtime != null) {
                return new RuleResolution(runtime, "runtime_binding");
            }
        }

        String configured = ItemRuleAssignments.get().findRule(stack, itemId);
        return RuleResolution.of(configured, "item_rules_config");
    }

    private static String normalize(String ruleId) {
        return ruleId.trim().toLowerCase(java.util.Locale.ROOT);
    }
}
