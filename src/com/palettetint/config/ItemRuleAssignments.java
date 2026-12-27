package com.palettetint.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.palettetint.TetraTintMod;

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
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Loads item-type palette rule bindings from {@code config/tetra_tint/item_rules.json}.
 *
 * <p>Configuration supports exact item ids, item tags, namespaces and an all-items selector.
 * The {@code bindings} object is used by admin commands and the runtime binding API persistence
 * path; manual selector rules live in {@code assignments}.</p>
 */
public final class ItemRuleAssignments {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static volatile ItemRuleAssignments instance;

    private final Map<ResourceLocation, String> exactBindings;
    private final List<Assignment> assignments;
    private final List<JsonObject> rawAssignments;

    private ItemRuleAssignments(Map<ResourceLocation, String> exactBindings,
            List<Assignment> assignments, List<JsonObject> rawAssignments) {
        this.exactBindings = exactBindings;
        this.assignments = assignments;
        this.rawAssignments = rawAssignments;
    }

    public static ItemRuleAssignments get() {
        ItemRuleAssignments current = instance;
        if (current == null) {
            synchronized (ItemRuleAssignments.class) {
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
        synchronized (ItemRuleAssignments.class) {
            instance = load();
        }
    }

    @Nullable
    public String findRule(ItemStack stack, @Nullable ResourceLocation itemId) {
        if (itemId == null) {
            return null;
        }
        String exact = exactBindings.get(itemId);
        if (exact != null) {
            return exact;
        }

        Match best = null;
        for (Assignment assignment : assignments) {
            int score = assignment.score(stack, itemId);
            if (score <= 0) {
                continue;
            }
            Match candidate = new Match(assignment.rule, score, assignment.priority, assignment.order);
            if (best == null || candidate.compareTo(best) > 0) {
                best = candidate;
            }
        }
        return best == null ? null : best.rule;
    }

    public void setBinding(ResourceLocation itemId, String ruleId) {
        exactBindings.put(itemId, ruleId.toLowerCase(Locale.ROOT));
        save();
    }

    public void clearBinding(ResourceLocation itemId) {
        if (exactBindings.remove(itemId) != null) {
            save();
        }
    }

    public Map<ResourceLocation, String> getExactBindings() {
        return Map.copyOf(exactBindings);
    }

    private void save() {
        Path file = file();
        JsonObject root = new JsonObject();
        root.addProperty("version", 1);

        JsonObject bindings = new JsonObject();
        for (Map.Entry<ResourceLocation, String> entry : exactBindings.entrySet()) {
            bindings.addProperty(entry.getKey().toString(), entry.getValue());
        }
        root.add("bindings", bindings);

        JsonArray array = new JsonArray();
        for (JsonObject raw : rawAssignments) {
            array.add(raw.deepCopy());
        }
        root.add("assignments", array);

        try {
            Files.createDirectories(file.getParent());
            Files.writeString(file, GSON.toJson(root), StandardCharsets.UTF_8);
        } catch (IOException exception) {
            TetraTintMod.LOGGER.error("Failed to save item rule bindings {}", file, exception);
        }
    }

    private static Path file() {
        return ConfigPaths.root().resolve("item_rules.json");
    }

    private static ItemRuleAssignments load() {
        Path file = file();
        Map<ResourceLocation, String> exact = new HashMap<>();
        List<Assignment> parsed = new ArrayList<>();
        List<JsonObject> raw = new ArrayList<>();

        try {
            Files.createDirectories(file.getParent());
            if (!Files.exists(file)) {
                writeDefault(file);
                return new ItemRuleAssignments(exact, parsed, raw);
            }

            JsonObject root = GSON.fromJson(Files.readString(file, StandardCharsets.UTF_8),
                    JsonObject.class);
            if (root == null) {
                return new ItemRuleAssignments(exact, parsed, raw);
            }

            if (root.has("bindings") && root.get("bindings").isJsonObject()) {
                JsonObject bindings = root.getAsJsonObject("bindings");
                for (Map.Entry<String, JsonElement> entry : bindings.entrySet()) {
                    if (!entry.getValue().isJsonPrimitive()) {
                        continue;
                    }
                    try {
                        ResourceLocation id = new ResourceLocation(entry.getKey());
                        String rule = entry.getValue().getAsString();
                        if (!rule.isBlank()) {
                            exact.put(id, rule.toLowerCase(Locale.ROOT));
                        }
                    } catch (RuntimeException ignored) {
                        TetraTintMod.LOGGER.warn("Invalid item binding key: {}", entry.getKey());
                    }
                }
            }

            if (root.has("assignments") && root.get("assignments").isJsonArray()) {
                int order = 0;
                for (JsonElement element : root.getAsJsonArray("assignments")) {
                    if (!element.isJsonObject()) {
                        continue;
                    }
                    JsonObject json = element.getAsJsonObject();
                    raw.add(json.deepCopy());
                    Assignment assignment = Assignment.parse(json, order++);
                    if (assignment != null) {
                        parsed.add(assignment);
                    }
                }
            }
        } catch (Exception exception) {
            TetraTintMod.LOGGER.error("Failed to read {}, using empty item bindings", file, exception);
        }

        parsed.sort(Comparator.comparingInt((Assignment a) -> a.priority).reversed()
                .thenComparingInt(a -> a.order));
        return new ItemRuleAssignments(exact, parsed, raw);
    }

    private static void writeDefault(Path file) throws IOException {
        JsonObject root = new JsonObject();
        root.addProperty("version", 1);
        root.add("bindings", new JsonObject());
        root.add("assignments", new JsonArray());
        Files.writeString(file, GSON.toJson(root), StandardCharsets.UTF_8);
    }

    private static final class Match implements Comparable<Match> {
        final String rule;
        final int score;
        final int priority;
        final int order;

        Match(String rule, int score, int priority, int order) {
            this.rule = rule;
            this.score = score;
            this.priority = priority;
            this.order = order;
        }

        @Override
        public int compareTo(Match other) {
            int byScore = Integer.compare(score, other.score);
            if (byScore != 0) {
                return byScore;
            }
            int byPriority = Integer.compare(priority, other.priority);
            if (byPriority != 0) {
                return byPriority;
            }
            return Integer.compare(other.order, order);
        }
    }

    private static final class Assignment {
        final Set<ResourceLocation> items;
        final Set<TagKey<Item>> tags;
        final Set<String> namespaces;
        final boolean all;
        final String rule;
        final int priority;
        final int order;

        Assignment(Set<ResourceLocation> items, Set<TagKey<Item>> tags, Set<String> namespaces,
                boolean all, String rule, int priority, int order) {
            this.items = items;
            this.tags = tags;
            this.namespaces = namespaces;
            this.all = all;
            this.rule = rule;
            this.priority = priority;
            this.order = order;
        }

        @Nullable
        static Assignment parse(JsonObject json, int order) {
            if (!json.has("rule") || !json.get("rule").isJsonPrimitive()) {
                return null;
            }
            String rule = json.get("rule").getAsString().trim().toLowerCase(Locale.ROOT);
            if (rule.isEmpty()) {
                return null;
            }
            int priority = json.has("priority") && json.get("priority").isJsonPrimitive()
                    ? json.get("priority").getAsInt() : 0;

            Set<ResourceLocation> items = new HashSet<>();
            Set<TagKey<Item>> tags = new HashSet<>();
            Set<String> namespaces = new HashSet<>();
            boolean all = false;

            readItemIds(json, "items", items);
            if (json.has("item") && json.get("item").isJsonPrimitive()) {
                addItemId(items, json.get("item").getAsString());
            }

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

            if (json.has("all") && json.get("all").isJsonPrimitive()) {
                all = json.get("all").getAsBoolean();
            }
            if (json.has("type") && "all".equalsIgnoreCase(json.get("type").getAsString())) {
                all = true;
            }

            if (items.isEmpty() && tags.isEmpty() && namespaces.isEmpty() && !all) {
                return null;
            }
            return new Assignment(items, tags, namespaces, all, rule, priority, order);
        }

        private static void readItemIds(JsonObject json, String key, Set<ResourceLocation> target) {
            if (!json.has(key) || !json.get(key).isJsonArray()) {
                return;
            }
            for (JsonElement element : json.getAsJsonArray(key)) {
                if (element.isJsonPrimitive()) {
                    addItemId(target, element.getAsString());
                }
            }
        }

        private static void addItemId(Set<ResourceLocation> target, String raw) {
            try {
                target.add(new ResourceLocation(raw));
            } catch (RuntimeException ignored) {
                TetraTintMod.LOGGER.warn("Invalid item id in item_rules.json: {}", raw);
            }
        }

        private static void addTag(Set<TagKey<Item>> target, String raw) {
            try {
                target.add(TagKey.m_203882_(Registries.f_256913_, new ResourceLocation(raw)));
            } catch (RuntimeException ignored) {
                TetraTintMod.LOGGER.warn("Invalid item tag in item_rules.json: {}", raw);
            }
        }

        private static String normalizeNamespace(String raw) {
            String value = raw.trim().toLowerCase(Locale.ROOT);
            int colon = value.indexOf(':');
            return colon >= 0 ? value.substring(0, colon) : value;
        }

        int score(ItemStack stack, ResourceLocation itemId) {
            if (items.contains(itemId)) {
                return 100;
            }
            for (TagKey<Item> tag : tags) {
                if (stack.m_204117_(tag)) {
                    return 80;
                }
            }
            if (namespaces.contains(itemId.m_135827_())) {
                return 60;
            }
            return all ? 10 : 0;
        }
    }
}
