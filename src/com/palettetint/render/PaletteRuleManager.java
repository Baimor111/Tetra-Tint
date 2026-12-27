package com.palettetint.render;

import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.palettetint.TetraTintMod;
import com.palettetint.api.PaletteRule;
import com.palettetint.api.TintContext;
import com.palettetint.config.ConfigPaths;
import com.palettetint.config.TakeoverConfig;

import net.minecraft.resources.ResourceLocation;

import javax.annotation.Nullable;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Stream;

/** Loads built-in, data-pack and config palette rules and performs automatic rule matching. */
public final class PaletteRuleManager {
    private static final Gson GSON = new Gson();
    private static final String[] BUILTIN_IDS = {
            "netherite", "metal", "warm_metal", "dark_metal", "gem", "wood", "stone", "skin", "scale"
    };
    private static volatile PaletteRuleManager instance;

    private final Map<String, PaletteRule> builtins = new LinkedHashMap<>();
    private final Map<String, PaletteRule> dataRules = new LinkedHashMap<>();
    private final Map<String, PaletteRule> legacyDataRules = new LinkedHashMap<>();
    private final Map<String, PaletteRule> configRules = new LinkedHashMap<>();
    private final Map<String, PaletteRule> runtimeRules = new LinkedHashMap<>();
    private volatile List<PaletteRule> snapshot = List.of();
    private int nextOrder;

    private PaletteRuleManager() {
        loadBuiltins();
        reloadConfigRules();
    }

    public static PaletteRuleManager get() {
        PaletteRuleManager current = instance;
        if (current == null) {
            synchronized (PaletteRuleManager.class) {
                current = instance;
                if (current == null) {
                    current = new PaletteRuleManager();
                    instance = current;
                }
            }
        }
        return current;
    }

    private void loadBuiltins() {
        for (String id : BUILTIN_IDS) {
            String path = "/assets/palette_tint/rules/" + id + ".json";
            try (InputStream stream = PaletteRuleManager.class.getResourceAsStream(path)) {
                if (stream == null) {
                    TetraTintMod.LOGGER.error("Missing built-in rule resource {}", path);
                    continue;
                }
                JsonObject json = GSON.fromJson(
                        new InputStreamReader(stream, StandardCharsets.UTF_8), JsonObject.class);
                PaletteRule rule = PaletteRule.parse(json, id, nextOrder++);
                builtins.put(rule.id.toLowerCase(Locale.ROOT), rule);
            } catch (Exception exception) {
                TetraTintMod.LOGGER.error("Failed to load built-in palette rule {}", path, exception);
            }
        }
        rebuildSnapshot();
    }

    public synchronized void reloadConfigRules() {
        configRules.clear();
        Path directory = ConfigPaths.rules();
        try {
            Files.createDirectories(directory);
            if (Files.isDirectory(directory)) {
                try (Stream<Path> files = Files.list(directory)) {
                    files.filter(path -> path.getFileName().toString().toLowerCase(Locale.ROOT)
                            .endsWith(".json")).sorted().forEach(this::loadConfigRuleFile);
                }
            }
        } catch (Exception exception) {
            TetraTintMod.LOGGER.error("Failed to scan palette rule directory {}", directory, exception);
        }
        rebuildSnapshot();
    }

    private void loadConfigRuleFile(Path file) {
        try {
            String text = Files.readString(file, StandardCharsets.UTF_8);
            JsonObject json = GSON.fromJson(text, JsonObject.class);
            if (json == null) {
                return;
            }
            String filename = file.getFileName().toString();
            String fallbackId = filename.substring(0, filename.length() - 5);
            PaletteRule rule = PaletteRule.parse(json, fallbackId, nextOrder++);
            configRules.put(rule.id.toLowerCase(Locale.ROOT), rule);
        } catch (Exception exception) {
            TetraTintMod.LOGGER.error("Failed to load config palette rule {}", file, exception);
        }
    }

    /** Receives data pack rules from data/<namespace>/palette_tint/rules/*.json. */
    public synchronized void applyDataPackRules(Map<ResourceLocation, JsonElement> objects) {
        replaceDataRules(objects, dataRules, "palette_tint");
    }

    /** Legacy receiver for data/<namespace>/tetra_tint/rules/*.json. */
    public synchronized void applyLegacyDataPackRules(Map<ResourceLocation, JsonElement> objects) {
        replaceDataRules(objects, legacyDataRules, "tetra_tint");
    }

    private void replaceDataRules(Map<ResourceLocation, JsonElement> objects,
            Map<String, PaletteRule> target, String source) {
        target.clear();
        for (Map.Entry<ResourceLocation, JsonElement> entry : objects.entrySet()) {
            if (!entry.getValue().isJsonObject()) {
                continue;
            }
            try {
                String fallbackId = entry.getKey().m_135815_();
                int slash = fallbackId.lastIndexOf('/');
                if (slash >= 0) {
                    fallbackId = fallbackId.substring(slash + 1);
                }
                PaletteRule rule = PaletteRule.parse(entry.getValue().getAsJsonObject(),
                        fallbackId, nextOrder++);
                target.put(rule.id.toLowerCase(Locale.ROOT), rule);
            } catch (Exception exception) {
                TetraTintMod.LOGGER.error("Failed to parse {} data pack palette rule {}",
                        source, entry.getKey(), exception);
            }
        }
        rebuildSnapshot();
    }

    private void rebuildSnapshot() {
        Map<String, PaletteRule> merged = new LinkedHashMap<>(builtins);
        merged.putAll(legacyDataRules);
        merged.putAll(dataRules);
        merged.putAll(configRules);
        merged.putAll(runtimeRules);
        List<PaletteRule> rules = new ArrayList<>(merged.values());
        rules.sort(Comparator
                .comparingInt((PaletteRule rule) -> rule.priority).reversed()
                .thenComparingInt(rule -> rule.order));
        snapshot = List.copyOf(rules);
    }

    public synchronized void registerRuntimeRule(PaletteRule rule) {
        if (rule == null || rule.id == null || rule.id.isBlank()) {
            throw new IllegalArgumentException("rule id must not be empty");
        }
        runtimeRules.put(rule.id.toLowerCase(Locale.ROOT), rule);
        rebuildSnapshot();
    }

    public synchronized boolean unregisterRuntimeRule(String id) {
        if (id == null) {
            return false;
        }
        boolean removed = runtimeRules.remove(id.toLowerCase(Locale.ROOT)) != null;
        if (removed) {
            rebuildSnapshot();
        }
        return removed;
    }

    public List<PaletteRule> getAllRules() {
        return snapshot;
    }

    @Nullable
    public PaletteRule getRuleById(String id) {
        if (id == null) {
            return null;
        }
        String key = id.toLowerCase(Locale.ROOT);
        PaletteRule rule = runtimeRules.get(key);
        if (rule == null) {
            rule = configRules.get(key);
        }
        if (rule == null) {
            rule = dataRules.get(key);
        }
        if (rule == null) {
            rule = builtins.get(key);
        }
        if (rule == null && key.contains(":")) {
            String shortKey = PaletteRule.stripNamespace(key);
            rule = runtimeRules.get(shortKey);
            if (rule == null) {
                rule = configRules.get(shortKey);
            }
            if (rule == null) {
                rule = dataRules.get(shortKey);
            }
            if (rule == null) {
                rule = builtins.get(shortKey);
            }
        }
        return rule;
    }

    /**
     * Automatic rule matching order: material key rule -> category rule -> wildcard rule -> metal.
     * All candidates are checked by priority (higher first), then by color conditions.
     */
    public PaletteRule selectRule(TintContext context, int colorRgb) {
        String materialKey = context.getMaterialKey();
        String category = context.getMaterialCategory();
        for (PaletteRule rule : snapshot) {
            boolean eligible;
            if (!rule.materials.isEmpty()) {
                eligible = rule.matchesMaterialKey(materialKey);
            } else if (!rule.categories.isEmpty()) {
                eligible = rule.matchesCategory(category)
                        || ("bone".equalsIgnoreCase(category) && rule.matchesCategory("stone"));
            } else {
                eligible = true;
            }
            if (eligible && rule.matchesColor(colorRgb)) {
                return rule;
            }
        }
        PaletteRule fallback = getRuleById("metal");
        if (fallback != null) {
            return fallback;
        }
        List<PaletteRule> current = snapshot;
        if (!current.isEmpty()) {
            return current.get(0);
        }
        throw new IllegalStateException("No palette rules available");
    }
}
