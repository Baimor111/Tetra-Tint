package com.tetratint.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.tetratint.TetraTintMod;
import com.tetratint.api.PaletteRule;

import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.fml.loading.FMLPaths;

import javax.annotation.Nullable;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** Loads config/tetra_tint/takeover.json and decides whether a layer should be taken over. */
public final class TakeoverConfig {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final String[] DEFAULT_SLOTS = {
            "sword/blade", "double/head_left", "double/head_right", "single/head"
    };
    private static volatile TakeoverConfig instance;

    private final boolean enabled;
    private final List<RuleEntry> rules;

    private TakeoverConfig(boolean enabled, List<RuleEntry> rules) {
        this.enabled = enabled;
        this.rules = rules;
    }

    public static TakeoverConfig get() {
        TakeoverConfig current = instance;
        if (current == null) {
            synchronized (TakeoverConfig.class) {
                current = instance;
                if (current == null) {
                    current = load();
                    instance = current;
                }
            }
        }
        return current;
    }

    public static void reload() {
        synchronized (TakeoverConfig.class) {
            instance = load();
        }
    }

    public boolean isEnabled() {
        return enabled;
    }

    public boolean matches(@Nullable ResourceLocation itemId, @Nullable String partKey) {
        return matches(itemId, partKey, null);
    }

    public boolean matches(@Nullable ResourceLocation itemId, @Nullable String partKey,
            @Nullable String slot) {
        if (!enabled || rules.isEmpty()) {
            return false;
        }
        int bestScore = 0;
        boolean matched = false;
        for (RuleEntry rule : rules) {
            int score = rule.matchScore(itemId, partKey, slot);
            if (score > 0 && score >= bestScore) {
                bestScore = score;
                matched = true;
            }
        }
        return matched;
    }

    private static TakeoverConfig load() {
        Path directory = FMLPaths.CONFIGDIR.get().resolve("tetra_tint");
        try {
            Files.createDirectories(directory);
            Files.createDirectories(directory.resolve("templates"));
            Files.createDirectories(directory.resolve("rules"));
        } catch (IOException ignored) {
        }
        Path file = directory.resolve("takeover.json");
        if (!Files.exists(file)) {
            writeDefault(file);
            return new TakeoverConfig(true, defaultRules());
        }
        try {
            String text = Files.readString(file, StandardCharsets.UTF_8);
            JsonObject json = GSON.fromJson(text, JsonObject.class);
            if (json == null) {
                return new TakeoverConfig(true, defaultRules());
            }
            boolean enabled = !json.has("enabled") || json.get("enabled").getAsBoolean();
            List<RuleEntry> rules = new ArrayList<>();
            if (json.has("rules") && json.get("rules").isJsonArray()) {
                JsonArray array = json.getAsJsonArray("rules");
                for (JsonElement element : array) {
                    if (!element.isJsonObject()) {
                        continue;
                    }
                    RuleEntry entry = RuleEntry.parse(element.getAsJsonObject());
                    if (entry != null) {
                        rules.add(entry);
                    }
                }
            }
            return new TakeoverConfig(enabled, rules);
        } catch (Exception exception) {
            TetraTintMod.LOGGER.error("Failed to read {}, falling back to default", file, exception);
            return new TakeoverConfig(true, defaultRules());
        }
    }

    private static List<RuleEntry> defaultRules() {
        List<RuleEntry> defaults = new ArrayList<>(DEFAULT_SLOTS.length);
        for (String slot : DEFAULT_SLOTS) {
            defaults.add(RuleEntry.slot(slot));
        }
        return defaults;
    }

    private static void writeDefault(Path file) {
        JsonObject root = new JsonObject();
        root.addProperty("enabled", true);
        JsonArray rules = new JsonArray();
        for (String slot : DEFAULT_SLOTS) {
            JsonObject entry = new JsonObject();
            entry.addProperty("type", "slot");
            entry.addProperty("slot", slot);
            rules.add(entry);
        }
        root.add("rules", rules);
        try {
            Files.writeString(file, GSON.toJson(root), StandardCharsets.UTF_8);
        } catch (IOException exception) {
            TetraTintMod.LOGGER.warn("Failed to create default takeover config {}", file, exception);
        }
    }

    private static final class RuleEntry {
        private final int kind;
        @Nullable
        private final ResourceLocation item;
        @Nullable
        private final String part;
        @Nullable
        private final String slot;
        private final boolean wildcardParts;
        private final Set<String> parts;

        private RuleEntry(int kind, @Nullable ResourceLocation item, @Nullable String part,
                @Nullable String slot, boolean wildcardParts, Set<String> parts) {
            this.kind = kind;
            this.item = item;
            this.part = part;
            this.slot = slot;
            this.wildcardParts = wildcardParts;
            this.parts = parts;
        }

        static RuleEntry all() {
            return new RuleEntry(0, null, null, null, true, Set.of());
        }

        static RuleEntry slot(String slot) {
            return new RuleEntry(3, null, null, normalizePart(slot), true, Set.of());
        }

        @Nullable
        static RuleEntry parse(JsonObject json) {
            String type = json.has("type") ? json.get("type").getAsString().toLowerCase(Locale.ROOT)
                    : "all";
            if ("all".equals(type)) {
                return all();
            }
            if ("slot".equals(type)) {
                if (!json.has("slot") || !json.get("slot").isJsonPrimitive()) {
                    return null;
                }
                String slot = normalizePart(json.get("slot").getAsString());
                return slot.isEmpty() ? null : slot(slot);
            }
            if ("part".equals(type)) {
                if (!json.has("part")) {
                    return null;
                }
                String part = normalizePart(json.get("part").getAsString());
                return new RuleEntry(1, null, part, null, false, Set.of());
            }
            if ("item".equals(type)) {
                if (!json.has("item")) {
                    return null;
                }
                ResourceLocation item;
                try {
                    item = new ResourceLocation(json.get("item").getAsString());
                } catch (RuntimeException exception) {
                    return null;
                }
                boolean wildcard = true;
                Set<String> parts = new HashSet<>();
                if (json.has("parts") && json.get("parts").isJsonArray()) {
                    wildcard = false;
                    for (JsonElement element : json.getAsJsonArray("parts")) {
                        if (!element.isJsonPrimitive()) {
                            continue;
                        }
                        String value = element.getAsString();
                        if ("*".equals(value)) {
                            wildcard = true;
                        } else {
                            parts.add(normalizePart(value));
                        }
                    }
                    if (!wildcard && parts.isEmpty()) {
                        return null;
                    }
                }
                return new RuleEntry(2, item, null, null, wildcard, parts);
            }
            return null;
        }

        int matchScore(@Nullable ResourceLocation itemId, @Nullable String partKey,
                @Nullable String slotKey) {
            String normalizedPart = partKey == null ? "" : normalizePart(partKey);
            switch (kind) {
                case 0:
                    return 1;
                case 1:
                    return !normalizedPart.isEmpty() && normalizedPart.equals(part) ? 2 : 0;
                case 2:
                    if (itemId == null || item == null || !item.equals(itemId)) {
                        return 0;
                    }
                    if (wildcardParts) {
                        return 3;
                    }
                    return parts.contains(normalizedPart) ? 4 : 0;
                case 3:
                    if (slotKey == null || slotKey.isEmpty()) {
                        return 0;
                    }
                    return normalizePart(slotKey).equals(slot) ? 2 : 0;
                default:
                    return 0;
            }
        }

        private static String normalizePart(String part) {
            return PaletteRule.stripNamespace(part.trim().toLowerCase(Locale.ROOT));
        }
    }
}