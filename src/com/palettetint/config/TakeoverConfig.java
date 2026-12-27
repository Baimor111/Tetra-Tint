package com.palettetint.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.palettetint.TetraTintMod;
import com.palettetint.api.PaletteRule;
import com.palettetint.api.TakeoverRule;
import com.palettetint.api.TetraTintAPI;

import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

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

/**
 * Loads {@code config/tetra_tint/takeover.json}.
 *
 * <p>Version 2 separates Tetra module selectors from ordinary item selectors. Version 1 files are
 * still read and their top-level rules are treated as Tetra rules.</p>
 */
public final class TakeoverConfig {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final String[] DEFAULT_SLOTS = {
            "sword/blade", "double/head_left", "double/head_right", "single/head"
    };
    private static volatile TakeoverConfig instance;

    private final boolean enabled;
    private final boolean tetraEnabled;
    private final boolean itemsEnabled;
    private final boolean requireExplicitItemPalette;
    private final List<RuleEntry> tetraRules;
    private final List<RuleEntry> itemRules;

    private TakeoverConfig(boolean enabled, boolean tetraEnabled, boolean itemsEnabled,
            boolean requireExplicitItemPalette, List<RuleEntry> tetraRules,
            List<RuleEntry> itemRules) {
        this.enabled = enabled;
        this.tetraEnabled = tetraEnabled;
        this.itemsEnabled = itemsEnabled;
        this.requireExplicitItemPalette = requireExplicitItemPalette;
        this.tetraRules = tetraRules;
        this.itemRules = itemRules;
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

    public boolean isTetraEnabled() {
        return enabled && tetraEnabled;
    }

    public boolean isItemsEnabled() {
        return enabled && itemsEnabled;
    }

    /** When true, ordinary items are only changed when an explicit rule/API rule is available. */
    public boolean requiresExplicitItemPalette() {
        return requireExplicitItemPalette;
    }

    public boolean matches(@Nullable ResourceLocation itemId, @Nullable String partKey) {
        return matchesTetra(itemId, partKey, null);
    }

    public boolean matches(@Nullable ResourceLocation itemId, @Nullable String partKey,
            @Nullable String slot) {
        return matchesTetra(itemId, partKey, slot);
    }

    public boolean matchesTetra(@Nullable ResourceLocation itemId, @Nullable String partKey,
            @Nullable String slot) {
        if (!isTetraEnabled()) {
            return false;
        }
        for (RuleEntry rule : tetraRules) {
            if (rule.matchTetra(itemId, partKey, slot) > 0) {
                return true;
            }
        }
        for (TakeoverRule rule : TetraTintAPI.getTakeoverRules()) {
            try {
                if (rule.testTetra(itemId, partKey, slot)) {
                    return true;
                }
            } catch (RuntimeException ignored) {
                // Integration predicates must not break model baking.
            }
        }
        return false;
    }

    public boolean matchesItem(ItemStack stack, @Nullable ResourceLocation itemId) {
        if (!isItemsEnabled() || stack == null || stack.m_41619_()) {
            return false;
        }
        for (RuleEntry rule : itemRules) {
            if (rule.matchItem(stack, itemId) > 0) {
                return true;
            }
        }
        for (TakeoverRule rule : TetraTintAPI.getTakeoverRules()) {
            try {
                if (rule.testItem(stack, itemId)) {
                    return true;
                }
            } catch (RuntimeException ignored) {
                // Integration predicates must not break model baking.
            }
        }
        return false;
    }

    private static TakeoverConfig load() {
        Path directory = ConfigPaths.root();
        try {
            Files.createDirectories(directory);
            Files.createDirectories(directory.resolve("templates"));
            Files.createDirectories(directory.resolve("rules"));
        } catch (IOException ignored) {
        }

        Path file = directory.resolve("takeover.json");
        if (!Files.exists(file)) {
            TakeoverConfig defaults = defaults();
            writeDefault(file);
            return defaults;
        }

        try {
            JsonObject json = GSON.fromJson(Files.readString(file, StandardCharsets.UTF_8),
                    JsonObject.class);
            if (json == null) {
                return defaults();
            }

            boolean enabled = !json.has("enabled") || json.get("enabled").getAsBoolean();
            boolean tetraEnabled = true;
            boolean itemsEnabled = false;
            boolean requireExplicit = true;
            List<RuleEntry> tetra = new ArrayList<>();
            List<RuleEntry> items = new ArrayList<>();

            if (json.has("version") && json.get("version").getAsInt() >= 2) {
                if (json.has("tetra") && json.get("tetra").isJsonObject()) {
                    JsonObject domain = json.getAsJsonObject("tetra");
                    tetraEnabled = !domain.has("enabled") || domain.get("enabled").getAsBoolean();
                    readRules(domain, tetra);
                } else {
                    tetra = defaultTetraRules();
                }

                if (json.has("items") && json.get("items").isJsonObject()) {
                    JsonObject domain = json.getAsJsonObject("items");
                    itemsEnabled = domain.has("enabled") && domain.get("enabled").getAsBoolean();
                    requireExplicit = !domain.has("requireExplicitPalette")
                            || domain.get("requireExplicitPalette").getAsBoolean();
                    readRules(domain, items);
                }
            } else {
                // Version 1: every rule is Tetra-specific, including the old broad "all" type.
                readRules(json, tetra);
            }

            return new TakeoverConfig(enabled, tetraEnabled, itemsEnabled, requireExplicit,
                    tetra, items);
        } catch (Exception exception) {
            TetraTintMod.LOGGER.error("Failed to read {}, falling back to Tetra defaults",
                    file, exception);
            return defaults();
        }
    }

    private static void readRules(JsonObject domain, List<RuleEntry> target) {
        if (!domain.has("rules") || !domain.get("rules").isJsonArray()) {
            return;
        }
        for (JsonElement element : domain.getAsJsonArray("rules")) {
            if (!element.isJsonObject()) {
                continue;
            }
            RuleEntry entry = RuleEntry.parse(element.getAsJsonObject());
            if (entry != null) {
                target.add(entry);
            }
        }
    }

    private static TakeoverConfig defaults() {
        return new TakeoverConfig(true, true, false, true, defaultTetraRules(), List.of());
    }

    private static List<RuleEntry> defaultTetraRules() {
        List<RuleEntry> rules = new ArrayList<>(DEFAULT_SLOTS.length);
        for (String slot : DEFAULT_SLOTS) {
            rules.add(RuleEntry.tetraSlot(slot));
        }
        return List.copyOf(rules);
    }

    private static void writeDefault(Path file) {
        JsonObject root = new JsonObject();
        root.addProperty("version", 2);
        root.addProperty("enabled", true);

        JsonObject tetra = new JsonObject();
        tetra.addProperty("enabled", true);
        JsonArray tetraRules = new JsonArray();
        for (String slot : DEFAULT_SLOTS) {
            JsonObject entry = new JsonObject();
            entry.addProperty("type", "slot");
            entry.addProperty("slot", slot);
            tetraRules.add(entry);
        }
        tetra.add("rules", tetraRules);
        root.add("tetra", tetra);

        JsonObject items = new JsonObject();
        items.addProperty("enabled", false);
        items.addProperty("requireExplicitPalette", true);
        items.add("rules", new JsonArray());
        root.add("items", items);

        try {
            Files.writeString(file, GSON.toJson(root), StandardCharsets.UTF_8);
        } catch (IOException exception) {
            TetraTintMod.LOGGER.warn("Failed to create default takeover config {}", file, exception);
        }
    }

    private static final class RuleEntry {
        private static final int TETRA_ALL = 0;
        private static final int TETRA_PART = 1;
        private static final int TETRA_ITEM = 2;
        private static final int TETRA_SLOT = 3;

        private static final int ITEM_ID = 10;
        private static final int ITEM_TAG = 11;
        private static final int ITEM_NAMESPACE = 12;
        private static final int ALL_ITEMS = 13;

        private final int kind;
        @Nullable
        private final ResourceLocation item;
        @Nullable
        private final String part;
        @Nullable
        private final String slot;
        private final boolean wildcardParts;
        private final Set<String> parts;
        private final Set<ResourceLocation> items;
        private final Set<TagKey<Item>> tags;
        private final Set<String> namespaces;

        private RuleEntry(int kind, @Nullable ResourceLocation item, @Nullable String part,
                @Nullable String slot, boolean wildcardParts, Set<String> parts,
                Set<ResourceLocation> items, Set<TagKey<Item>> tags, Set<String> namespaces) {
            this.kind = kind;
            this.item = item;
            this.part = part;
            this.slot = slot;
            this.wildcardParts = wildcardParts;
            this.parts = parts;
            this.items = items;
            this.tags = tags;
            this.namespaces = namespaces;
        }

        static RuleEntry tetraSlot(String slot) {
            return new RuleEntry(TETRA_SLOT, null, null, normalize(slot), true, Set.of(),
                    Set.of(), Set.of(), Set.of());
        }

        @Nullable
        static RuleEntry parse(JsonObject json) {
            String type = json.has("type")
                    ? json.get("type").getAsString().toLowerCase(Locale.ROOT)
                    : "all";

            switch (type) {
                case "all":
                case "tetra_all":
                case "tetra-all":
                    return tetraAll();
                case "slot":
                case "tetra_slot":
                case "tetra-slot":
                    return parseSlot(json);
                case "part":
                case "module":
                case "tetra_part":
                case "tetra-module":
                    return parsePart(json);
                case "item":
                case "tetra_item":
                case "tetra-item":
                    return parseTetraItem(json);
                case "generic_item":
                case "vanilla_item":
                case "item_id":
                case "items":
                    return parseItemIds(json);
                case "tag":
                case "item_tag":
                case "item-tag":
                    return parseTags(json);
                case "namespace":
                case "item_namespace":
                case "item-namespace":
                    return parseNamespaces(json);
                case "all_items":
                case "all-vanilla":
                case "vanilla_all":
                    return new RuleEntry(ALL_ITEMS, null, null, null, true, Set.of(),
                            Set.of(), Set.of(), Set.of());
                default:
                    return null;
            }
        }

        private static RuleEntry tetraAll() {
            return new RuleEntry(TETRA_ALL, null, null, null, true, Set.of(),
                    Set.of(), Set.of(), Set.of());
        }

        @Nullable
        private static RuleEntry parseSlot(JsonObject json) {
            if (!json.has("slot") || !json.get("slot").isJsonPrimitive()) {
                return null;
            }
            String value = normalize(json.get("slot").getAsString());
            return value.isEmpty() ? null : tetraSlot(value);
        }

        @Nullable
        private static RuleEntry parsePart(JsonObject json) {
            String raw = json.has("part") ? json.get("part").getAsString()
                    : json.has("module") ? json.get("module").getAsString() : null;
            if (raw == null) {
                return null;
            }
            String value = normalize(raw);
            return value.isEmpty() ? null : new RuleEntry(TETRA_PART, null, value, null,
                    false, Set.of(), Set.of(), Set.of(), Set.of());
        }

        @Nullable
        private static RuleEntry parseTetraItem(JsonObject json) {
            if (!json.has("item")) {
                return null;
            }
            ResourceLocation id = parseId(json.get("item").getAsString());
            if (id == null) {
                return null;
            }
            boolean wildcard = true;
            Set<String> modules = new HashSet<>();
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
                        modules.add(normalize(value));
                    }
                }
                if (!wildcard && modules.isEmpty()) {
                    return null;
                }
            }
            return new RuleEntry(TETRA_ITEM, id, null, null, wildcard, modules,
                    Set.of(), Set.of(), Set.of());
        }

        @Nullable
        private static RuleEntry parseItemIds(JsonObject json) {
            Set<ResourceLocation> ids = new HashSet<>();
            readIdArray(json, "items", ids);
            if (json.has("item") && json.get("item").isJsonPrimitive()) {
                ResourceLocation id = parseId(json.get("item").getAsString());
                if (id != null) {
                    ids.add(id);
                }
            }
            return ids.isEmpty() ? null : new RuleEntry(ITEM_ID, null, null, null, true,
                    Set.of(), ids, Set.of(), Set.of());
        }

        @Nullable
        private static RuleEntry parseTags(JsonObject json) {
            Set<TagKey<Item>> tags = new HashSet<>();
            if (json.has("tags") && json.get("tags").isJsonArray()) {
                for (JsonElement element : json.getAsJsonArray("tags")) {
                    if (element.isJsonPrimitive()) {
                        addTag(tags, element.getAsString());
                    }
                }
            }
            if (json.has("tag") && json.get("tag").isJsonPrimitive()) {
                addTag(tags, json.get("tag").getAsString());
            }
            return tags.isEmpty() ? null : new RuleEntry(ITEM_TAG, null, null, null, true,
                    Set.of(), Set.of(), tags, Set.of());
        }

        @Nullable
        private static RuleEntry parseNamespaces(JsonObject json) {
            Set<String> namespaces = new HashSet<>();
            if (json.has("namespaces") && json.get("namespaces").isJsonArray()) {
                for (JsonElement element : json.getAsJsonArray("namespaces")) {
                    if (element.isJsonPrimitive()) {
                        namespaces.add(normalizeNamespace(element.getAsString()));
                    }
                }
            }
            if (json.has("namespace") && json.get("namespace").isJsonPrimitive()) {
                namespaces.add(normalizeNamespace(json.get("namespace").getAsString()));
            }
            return namespaces.isEmpty() ? null : new RuleEntry(ITEM_NAMESPACE, null, null, null,
                    true, Set.of(), Set.of(), Set.of(), namespaces);
        }

        private static void readIdArray(JsonObject json, String key, Set<ResourceLocation> target) {
            if (!json.has(key) || !json.get(key).isJsonArray()) {
                return;
            }
            for (JsonElement element : json.getAsJsonArray(key)) {
                if (element.isJsonPrimitive()) {
                    ResourceLocation id = parseId(element.getAsString());
                    if (id != null) {
                        target.add(id);
                    }
                }
            }
        }

        @Nullable
        private static ResourceLocation parseId(String raw) {
            try {
                return new ResourceLocation(raw);
            } catch (RuntimeException exception) {
                TetraTintMod.LOGGER.warn("Invalid item id in takeover config: {}", raw);
                return null;
            }
        }

        private static void addTag(Set<TagKey<Item>> tags, String raw) {
            ResourceLocation id = parseId(raw);
            if (id != null) {
                tags.add(TagKey.m_203882_(Registries.f_256913_, id));
            }
        }

        int matchTetra(@Nullable ResourceLocation itemId, @Nullable String partKey,
                @Nullable String slotKey) {
            String normalizedPart = partKey == null ? "" : normalize(partKey);
            String normalizedSlot = slotKey == null ? "" : normalize(slotKey);
            switch (kind) {
                case TETRA_ALL:
                    return 1;
                case TETRA_PART:
                    return !normalizedPart.isEmpty() && normalizedPart.equals(part) ? 2 : 0;
                case TETRA_ITEM:
                    if (itemId == null || item == null || !item.equals(itemId)) {
                        return 0;
                    }
                    if (wildcardParts) {
                        return 3;
                    }
                    return parts.contains(normalizedPart) || parts.contains(normalizedSlot) ? 4 : 0;
                case TETRA_SLOT:
                    return !normalizedSlot.isEmpty() && normalizedSlot.equals(slot) ? 2 : 0;
                default:
                    return 0;
            }
        }

        int matchItem(ItemStack stack, @Nullable ResourceLocation itemId) {
            if (itemId == null) {
                return 0;
            }
            switch (kind) {
                case ITEM_ID:
                    return items.contains(itemId) ? 100 : 0;
                case ITEM_TAG:
                    for (TagKey<Item> tag : tags) {
                        if (stack.m_204117_(tag)) {
                            return 80;
                        }
                    }
                    return 0;
                case ITEM_NAMESPACE:
                    return namespaces.contains(itemId.m_135827_()) ? 60 : 0;
                case ALL_ITEMS:
                    return 10;
                default:
                    return 0;
            }
        }

        private static String normalize(String value) {
            return PaletteRule.stripNamespace(value.trim().toLowerCase(Locale.ROOT));
        }

        private static String normalizeNamespace(String value) {
            String normalized = value.trim().toLowerCase(Locale.ROOT);
            int colon = normalized.indexOf(':');
            return colon >= 0 ? normalized.substring(0, colon) : normalized;
        }
    }
}
