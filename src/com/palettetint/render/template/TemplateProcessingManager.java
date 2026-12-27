package com.palettetint.render.template;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.palettetint.TetraTintMod;
import com.palettetint.api.TintContext;
import com.palettetint.config.ConfigPaths;
import com.palettetint.render.TemplateImage;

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
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Loads named template preprocessing presets and selects them by source, item or Tetra part.
 *
 * <p>Lookup order: dynamic API resolver -&gt; assignments -&gt; source defaults -&gt; luminance.
 * Config-defined presets override built-in presets; runtime API processors provide code-only
 * ids and do not override an explicit config preset with the same id.</p>
 */
public final class TemplateProcessingManager {
    public static final String MEMORY = "memory";
    public static final String PROVIDER = "provider";
    public static final String FILE = "file";
    public static final String METAL = "metal";
    public static final String DERIVED = "derived";

    public static final String AUTO = "auto";
    public static final String LUMINANCE = "luminance";
    public static final String LUMINANCE_NORMALIZED = "luminance_normalized";
    public static final String ALPHA_GRAY = "alpha_gray";

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static volatile TemplateProcessingManager instance;

    private final Map<String, List<Operation>> configPresets = new LinkedHashMap<>();
    private final Map<String, String> defaults = new LinkedHashMap<>();
    private final List<Assignment> assignments = new ArrayList<>();

    private final Map<String, TemplateProcessor> runtimeProcessors = new ConcurrentHashMap<>();
    private final List<Object> resolvers = new CopyOnWriteArrayList<>();

    private TemplateProcessingManager() {
        load();
    }

    public static TemplateProcessingManager get() {
        TemplateProcessingManager current = instance;
        if (current == null) {
            synchronized (TemplateProcessingManager.class) {
                current = instance;
                if (current == null) {
                    current = new TemplateProcessingManager();
                    instance = current;
                }
            }
        }
        return current;
    }

    public static void reload() {
        synchronized (TemplateProcessingManager.class) {
            if (instance == null) {
                instance = new TemplateProcessingManager();
            } else {
                instance.load();
            }
        }
    }

    public void registerProcessor(String id, TemplateProcessor processor) {
        if (id == null || id.isBlank()) {
            throw new IllegalArgumentException("processor id must not be empty");
        }
        if (processor == null) {
            throw new IllegalArgumentException("processor must not be null");
        }
        runtimeProcessors.put(normalize(id), processor);
    }

    public void unregisterProcessor(String id) {
        if (id != null) {
            runtimeProcessors.remove(normalize(id));
        }
    }

    public void registerResolver(TemplateProcessorResolver resolver) {
        resolvers.add(resolver);
    }

    public void unregisterResolver(TemplateProcessorResolver resolver) {
        resolvers.remove(resolver);
    }

    public void registerImageResolver(TemplateImageProcessorResolver resolver) {
        resolvers.add(resolver);
    }

    public void unregisterImageResolver(TemplateImageProcessorResolver resolver) {
        resolvers.remove(resolver);
    }

    public Set<String> getProcessorIds() {
        Set<String> ids = new java.util.TreeSet<>();
        ids.add(AUTO);
        ids.addAll(builtinPresets().keySet());
        ids.addAll(configPresets.keySet());
        ids.addAll(runtimeProcessors.keySet());
        return Set.copyOf(ids);
    }

    public TemplateImage process(TemplateImage raw, TintContext context, String source) {
        ProcessingResult result = processDetailed(raw, context, source);
        return result == null ? null : result.image;
    }

    public ProcessingResult processDetailed(TemplateImage raw, TintContext context, String source) {
        if (raw == null) {
            return null;
        }
        String normalizedSource = normalizeSource(source);
        String selectedId = resolveProcessorId(raw, context, normalizedSource);
        String effectiveId = selectedId;
        try {
            TemplateProcessor processor;
            if (AUTO.equals(selectedId)) {
                effectiveId = detectAutoProcessor(raw, normalizedSource);
                processor = createProcessor(effectiveId);
            } else {
                processor = createProcessor(selectedId);
            }
            if (processor == null) {
                effectiveId = LUMINANCE + " (missing:" + selectedId + ")";
                processor = createOperationProcessor(builtinPresets().get(LUMINANCE));
            }
            TemplateImage result = processor.process(raw, context, normalizedSource);
            if (result == null) {
                effectiveId = LUMINANCE + " (null-result:" + effectiveId + ")";
                result = TemplateOperations.luminance(raw);
            }
            return new ProcessingResult(result, selectedId, effectiveId);
        } catch (RuntimeException exception) {
            TetraTintMod.LOGGER.warn("Template processor '{}' failed for {}; using luminance",
                    selectedId, source, exception);
            return new ProcessingResult(TemplateOperations.luminance(raw), selectedId,
                    LUMINANCE + " (error:" + exception.getClass().getSimpleName() + ")");
        }
    }

    public static final class ProcessingResult {
        public final TemplateImage image;
        public final String selectedProcessor;
        public final String effectiveProcessor;

        ProcessingResult(TemplateImage image, String selectedProcessor, String effectiveProcessor) {
            this.image = image;
            this.selectedProcessor = selectedProcessor;
            this.effectiveProcessor = effectiveProcessor;
        }
    }

    @Nullable
    public String resolveProcessorId(TintContext context, String source) {
        return resolveProcessorId(null, context, source);
    }

    @Nullable
    public String resolveProcessorId(@Nullable TemplateImage rawImage, TintContext context,
            String source) {
        String normalizedSource = normalizeSource(source);

        for (Object resolver : resolvers) {
            try {
                String id = null;
                if (rawImage != null && resolver instanceof TemplateImageProcessorResolver imageResolver) {
                    id = imageResolver.selectProcessorId(rawImage, context, normalizedSource);
                }
                if (!isAvailable(id) && resolver instanceof TemplateProcessorResolver contextResolver) {
                    id = contextResolver.getProcessorId(context, normalizedSource);
                }
                if (isAvailable(id)) {
                    return normalize(id);
                }
            } catch (RuntimeException ignored) {
                // A broken integration must not break model baking.
            }
        }

        Assignment best = null;
        Match bestMatch = null;
        for (Assignment assignment : assignments) {
            Match match = assignment.match(context, normalizedSource);
            if (match == null) {
                continue;
            }
            if (bestMatch == null || match.compareTo(bestMatch) > 0) {
                best = assignment;
                bestMatch = match;
            }
        }
        if (best != null) {
            return best.processor;
        }

        String def = defaults.get(normalizedSource);
        if (AUTO.equals(normalize(def))) {
            return AUTO;
        }
        if (isAvailable(def)) {
            return normalize(def);
        }

        if (rawImage != null) {
            return detectAutoProcessor(rawImage, normalizedSource);
        }
        return fallbackProcessor(normalizedSource);
    }

    /**
     * Conservative content-based selection. It only detects high-confidence alpha masks and
     * low-contrast luminance ranges; colored images use ordinary luminance conversion. It does not
     * guess inversion or a specific color channel.
     */
    private String detectAutoProcessor(TemplateImage image, String normalizedSource) {
        int visible = 0;
        int partialAlpha = 0;
        int minAlpha = 255;
        int maxAlpha = 0;
        int minLuminance = 255;
        int maxLuminance = 0;
        long chromaSum = 0;

        for (int pixel : image.pixels) {
            int alpha = pixel >>> 24;
            if (alpha == 0) {
                continue;
            }
            visible++;
            minAlpha = Math.min(minAlpha, alpha);
            maxAlpha = Math.max(maxAlpha, alpha);
            if (alpha >= 16 && alpha <= 239) {
                partialAlpha++;
            }

            int r = (pixel >> 16) & 0xFF;
            int g = (pixel >> 8) & 0xFF;
            int b = pixel & 0xFF;
            chromaSum += Math.max(r, Math.max(g, b)) - Math.min(r, Math.min(g, b));

            int luminance = (299 * r + 587 * g + 114 * b + 500) / 1000;
            minLuminance = Math.min(minLuminance, luminance);
            maxLuminance = Math.max(maxLuminance, luminance);
        }

        if (visible >= 8) {
            int alphaRange = maxAlpha - minAlpha;
            double averageChroma = (double) chromaSum / visible;
            int luminanceRange = maxLuminance - minLuminance;
            int partialThreshold = Math.max(8, visible / 4);

            // A binary silhouette only has anti-aliased edge pixels; require a real alpha gradient
            // before treating alpha as the source of shading.
            if (partialAlpha >= partialThreshold
                    && alphaRange >= 96
                    && luminanceRange <= 32
                    && averageChroma <= 24.0) {
                return ALPHA_GRAY;
            }

            if (luminanceRange < 48) {
                return LUMINANCE_NORMALIZED;
            }
        }

        return fallbackProcessor(normalizedSource);
    }

    private static String fallbackProcessor(String normalizedSource) {
        return DERIVED.equals(normalizedSource) ? LUMINANCE_NORMALIZED : LUMINANCE;
    }

    private boolean isAvailable(@Nullable String id) {
        if (id == null || id.isBlank()) {
            return false;
        }
        String normalized = normalize(id);
        return AUTO.equals(normalized)
                || configPresets.containsKey(normalized)
                || runtimeProcessors.containsKey(normalized)
                || builtinPresets().containsKey(normalized);
    }

    @Nullable
    private TemplateProcessor createProcessor(String id) {
        String normalized = normalize(id);

        List<Operation> configOperations = configPresets.get(normalized);
        if (configOperations != null) {
            TemplateProcessor processor = createOperationProcessor(configOperations);
            if (processor != null) {
                return processor;
            }
        }

        TemplateProcessor runtime = runtimeProcessors.get(normalized);
        if (runtime != null) {
            return runtime;
        }

        List<Operation> builtin = builtinPresets().get(normalized);
        return createOperationProcessor(builtin);
    }

    @Nullable
    private TemplateProcessor createOperationProcessor(@Nullable List<Operation> operations) {
        if (operations == null || operations.isEmpty()) {
            return null;
        }
        List<Operation> immutable = List.copyOf(operations);
        return (image, context, source) -> TemplateOperations.apply(image, immutable);
    }

    private void load() {
        configPresets.clear();
        defaults.clear();
        assignments.clear();

        Path file = ConfigPaths.root().resolve("template_processing.json");
        if (!Files.isRegularFile(file)) {
            writeDefault(file);
        }

        try {
            if (!Files.isRegularFile(file)) {
                fillBuiltinDefaults();
                return;
            }
            JsonObject root = GSON.fromJson(Files.readString(file, StandardCharsets.UTF_8),
                    JsonObject.class);
            if (root == null) {
                fillBuiltinDefaults();
                return;
            }

            if (root.has("defaults") && root.get("defaults").isJsonObject()) {
                JsonObject object = root.getAsJsonObject("defaults");
                for (Map.Entry<String, JsonElement> entry : object.entrySet()) {
                    if (entry.getValue().isJsonPrimitive()) {
                        String source = normalizeSource(entry.getKey());
                        defaults.put(source, normalize(entry.getValue().getAsString()));
                    }
                }
            }

            if (root.has("presets") && root.get("presets").isJsonObject()) {
                JsonObject presets = root.getAsJsonObject("presets");
                for (Map.Entry<String, JsonElement> entry : presets.entrySet()) {
                    if (!entry.getValue().isJsonObject()) {
                        continue;
                    }
                    List<Operation> operations = parseOperations(
                            entry.getValue().getAsJsonObject());
                    if (!operations.isEmpty()) {
                        configPresets.put(normalize(entry.getKey()), operations);
                    }
                }
            }

            if (root.has("assignments") && root.get("assignments").isJsonArray()) {
                int order = 0;
                for (JsonElement element : root.getAsJsonArray("assignments")) {
                    if (!element.isJsonObject()) {
                        continue;
                    }
                    Assignment assignment = Assignment.parse(element.getAsJsonObject(), order++);
                    if (assignment != null) {
                        assignments.add(assignment);
                    }
                }
                assignments.sort((a, b) -> {
                    int byPriority = Integer.compare(b.priority, a.priority);
                    return byPriority != 0 ? byPriority : Integer.compare(a.order, b.order);
                });
            }
        } catch (Exception exception) {
            TetraTintMod.LOGGER.error("Failed to read template_processing.json; using defaults",
                    exception);
            configPresets.clear();
            defaults.clear();
            assignments.clear();
        }
    }

    private void fillBuiltinDefaults() {
        defaults.put(MEMORY, AUTO);
        defaults.put(PROVIDER, AUTO);
        defaults.put(FILE, AUTO);
        defaults.put(METAL, AUTO);
        defaults.put(DERIVED, AUTO);
    }

    private static List<Operation> parseOperations(JsonObject presetObject) {
        if (!presetObject.has("steps") || !presetObject.get("steps").isJsonArray()) {
            return List.of();
        }
        List<Operation> operations = new ArrayList<>();
        for (JsonElement element : presetObject.getAsJsonArray("steps")) {
            if (!element.isJsonObject()) {
                continue;
            }
            Operation operation = Operation.parse(element.getAsJsonObject());
            if (operation != null) {
                operations.add(operation);
            }
        }
        return operations;
    }

    private static Map<String, List<Operation>> builtinPresets() {
        Map<String, List<Operation>> result = new LinkedHashMap<>();
        result.put(LUMINANCE, List.of(Operation.channel("luminance")));
        result.put(LUMINANCE_NORMALIZED, List.of(
                Operation.channel("luminance"), Operation.simple("normalize")));
        result.put("invert_luminance", List.of(
                Operation.channel("luminance"), Operation.simple("invert")));
        result.put("alpha_gray", List.of(Operation.channel("alpha")));
        result.put("red_channel", List.of(Operation.channel("red")));
        result.put("green_channel", List.of(Operation.channel("green")));
        result.put("blue_channel", List.of(Operation.channel("blue")));
        return result;
    }

    private void writeDefault(Path file) {
        try {
            Files.createDirectories(file.getParent());
            Map<String, Object> root = new LinkedHashMap<>();
            root.put("version", 2);
            root.put("defaults", defaults.isEmpty() ? defaultMap() : new LinkedHashMap<>(defaults));

            Map<String, Object> presets = new LinkedHashMap<>();
            for (Map.Entry<String, List<Operation>> entry : builtinPresets().entrySet()) {
                Map<String, Object> preset = new LinkedHashMap<>();
                List<Map<String, Object>> steps = new ArrayList<>();
                for (Operation operation : entry.getValue()) {
                    steps.add(operation.toMap());
                }
                preset.put("steps", steps);
                presets.put(entry.getKey(), preset);
            }
            root.put("presets", presets);
            root.put("assignments", List.of());
            Files.writeString(file, GSON.toJson(root), StandardCharsets.UTF_8);
        } catch (IOException exception) {
            TetraTintMod.LOGGER.warn("Failed to write default template_processing.json", exception);
        }
    }

    private static Map<String, String> defaultMap() {
        Map<String, String> map = new LinkedHashMap<>();
        map.put(MEMORY, AUTO);
        map.put(PROVIDER, AUTO);
        map.put(FILE, AUTO);
        map.put(METAL, AUTO);
        map.put(DERIVED, AUTO);
        return map;
    }

    private static String normalize(String value) {
        return value == null ? "" : value.trim().toLowerCase(Locale.ROOT);
    }

    private static String normalizeSource(String source) {
        String value = normalize(source);
        return switch (value) {
            case "templateprovider", "resource", "resource_location" -> PROVIDER;
            case "config", "template_file" -> FILE;
            case "metal_texture" -> METAL;
            case "derived_sprite", "sprite", "fallback" -> DERIVED;
            default -> value;
        };
    }

    private static final class Match implements Comparable<Match> {
        final int score;
        final int priority;
        final int order;

        Match(int score, int priority, int order) {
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
        final String processor;
        final int priority;
        final int order;
        final Condition condition;

        Assignment(String processor, int priority, int order, Condition condition) {
            this.processor = processor;
            this.priority = priority;
            this.order = order;
            this.condition = condition;
        }

        @Nullable
        static Assignment parse(JsonObject json, int order) {
            if (!json.has("processor") || !json.get("processor").isJsonPrimitive()) {
                return null;
            }
            String processor = normalize(json.get("processor").getAsString());
            if (processor.isEmpty()) {
                return null;
            }
            JsonObject when = json.has("when") && json.get("when").isJsonObject()
                    ? json.getAsJsonObject("when") : json;
            Condition condition = Condition.parse(when);
            if (condition.empty()) {
                return null;
            }
            int priority = json.has("priority") && json.get("priority").isJsonPrimitive()
                    ? json.get("priority").getAsInt() : 0;
            return new Assignment(processor, priority, order, condition);
        }

        @Nullable
        Match match(TintContext context, String source) {
            Integer score = condition.score(context, source);
            return score == null || score <= 0 ? null : new Match(score, priority, order);
        }
    }

    private static final class Condition {
        final Set<String> sources;
        final Set<ResourceLocation> items;
        final Set<TagKey<Item>> tags;
        final Set<String> namespaces;
        final Set<ResourceLocation> tetraItems;
        final Set<String> tetraParts;
        final Set<String> tetraSlots;
        final Set<ResourceLocation> textures;
        final boolean allItems;

        Condition(Set<String> sources, Set<ResourceLocation> items, Set<TagKey<Item>> tags,
                Set<String> namespaces, Set<ResourceLocation> tetraItems, Set<String> tetraParts,
                Set<String> tetraSlots, Set<ResourceLocation> textures, boolean allItems) {
            this.sources = sources;
            this.items = items;
            this.tags = tags;
            this.namespaces = namespaces;
            this.tetraItems = tetraItems;
            this.tetraParts = tetraParts;
            this.tetraSlots = tetraSlots;
            this.textures = textures;
            this.allItems = allItems;
        }

        static Condition parse(JsonObject json) {
            return new Condition(
                    readStrings(json, "sources", "source"),
                    readIds(json, "items", "item"),
                    readTags(json),
                    readNamespaces(json),
                    readIds(json, "tetraItems", "tetra_item"),
                    readStrings(json, "tetraParts", "parts", "part"),
                    readStrings(json, "tetraSlots", "slots", "slot"),
                    readIds(json, "textures", "texture"),
                    readBool(json, "allItems", "all_items", "all"));
        }

        boolean empty() {
            return sources.isEmpty() && items.isEmpty() && tags.isEmpty() && namespaces.isEmpty()
                    && tetraItems.isEmpty() && tetraParts.isEmpty() && tetraSlots.isEmpty()
                    && textures.isEmpty() && !allItems;
        }

        @Nullable
        Integer score(TintContext context, String source) {
            int score = Integer.MAX_VALUE;

            if (!sources.isEmpty()) {
                if (!sources.contains(source)) {
                    return null;
                }
                score = Math.min(score, 20);
            }

            ResourceLocation itemId = context.getItemId();
            ItemStack stack = context.getStack();

            if (!items.isEmpty()) {
                if (itemId == null || !items.contains(itemId)) {
                    return null;
                }
                score = Math.min(score, 100);
            }

            if (!tags.isEmpty()) {
                boolean matched = false;
                if (stack != null && !stack.m_41619_()) {
                    for (TagKey<Item> tag : tags) {
                        if (stack.m_204117_(tag)) {
                            matched = true;
                            break;
                        }
                    }
                }
                if (!matched) {
                    return null;
                }
                score = Math.min(score, 80);
            }

            if (!namespaces.isEmpty()) {
                if (itemId == null || !namespaces.contains(itemId.m_135827_())) {
                    return null;
                }
                score = Math.min(score, 60);
            }

            if (!tetraItems.isEmpty()) {
                if (itemId == null || !tetraItems.contains(itemId)) {
                    return null;
                }
                boolean hasPartSelector = !tetraParts.isEmpty() || !tetraSlots.isEmpty();
                if (hasPartSelector) {
                    boolean partMatch = matchesPartOrSlot(context.getPartId(), tetraParts)
                            || matchesPartOrSlot(context.getSlot(), tetraParts)
                            || matchesPartOrSlot(context.getSlot(), tetraSlots);
                    if (!partMatch) {
                        return null;
                    }
                    score = Math.min(score, 110);
                } else {
                    score = Math.min(score, 70);
                }
            } else if (!tetraParts.isEmpty() || !tetraSlots.isEmpty()) {
                boolean matched = matchesPartOrSlot(context.getPartId(), tetraParts)
                        || matchesPartOrSlot(context.getSlot(), tetraParts)
                        || matchesPartOrSlot(context.getSlot(), tetraSlots);
                if (!matched) {
                    return null;
                }
                score = Math.min(score, 90);
            }

            if (!textures.isEmpty()) {
                ResourceLocation texture = context.getOriginalTexture();
                if (texture == null || !textures.contains(texture)) {
                    return null;
                }
                score = Math.min(score, 70);
            }

            if (allItems) {
                score = Math.min(score, 10);
            }

            return score == Integer.MAX_VALUE ? null : score;
        }

        private static boolean matchesPartOrSlot(String actual, Set<String> expected) {
            if (actual == null || actual.isEmpty() || expected.isEmpty()) {
                return false;
            }
            String normalized = normalize(actual);
            return expected.contains(normalized);
        }
    }

    private static Set<String> readStrings(JsonObject json, String... keys) {
        Set<String> result = new java.util.HashSet<>();
        for (String key : keys) {
            if (!json.has(key)) {
                continue;
            }
            JsonElement element = json.get(key);
            if (element.isJsonArray()) {
                for (JsonElement value : element.getAsJsonArray()) {
                    if (value.isJsonPrimitive()) {
                        result.add(normalize(value.getAsString()));
                    }
                }
            } else if (element.isJsonPrimitive()) {
                result.add(normalize(element.getAsString()));
            }
        }
        return result;
    }

    private static Set<ResourceLocation> readIds(JsonObject json, String arrayKey, String singleKey) {
        Set<ResourceLocation> result = new java.util.HashSet<>();
        readIdArray(json, arrayKey, result);
        if (json.has(singleKey) && json.get(singleKey).isJsonPrimitive()) {
            addId(result, json.get(singleKey).getAsString());
        }
        return result;
    }

    private static void readIdArray(JsonObject json, String key, Set<ResourceLocation> target) {
        if (!json.has(key) || !json.get(key).isJsonArray()) {
            return;
        }
        for (JsonElement element : json.getAsJsonArray(key)) {
            if (element.isJsonPrimitive()) {
                addId(target, element.getAsString());
            }
        }
    }

    private static void addId(Set<ResourceLocation> target, String raw) {
        try {
            target.add(new ResourceLocation(raw));
        } catch (RuntimeException exception) {
            TetraTintMod.LOGGER.warn("Invalid resource location in template_processing.json: {}", raw);
        }
    }

    private static Set<TagKey<Item>> readTags(JsonObject json) {
        Set<TagKey<Item>> result = new java.util.HashSet<>();
        Set<String> raw = readStrings(json, "tags", "tag");
        for (String value : raw) {
            try {
                result.add(TagKey.m_203882_(Registries.f_256913_, new ResourceLocation(value)));
            } catch (RuntimeException exception) {
                TetraTintMod.LOGGER.warn("Invalid item tag in template_processing.json: {}", value);
            }
        }
        return result;
    }

    private static Set<String> readNamespaces(JsonObject json) {
        Set<String> raw = readStrings(json, "namespaces", "namespace");
        Set<String> result = new java.util.HashSet<>();
        for (String value : raw) {
            int colon = value.indexOf(':');
            result.add(colon >= 0 ? value.substring(0, colon) : value);
        }
        return result;
    }

    private static boolean readBool(JsonObject json, String... keys) {
        for (String key : keys) {
            if (json.has(key) && json.get(key).isJsonPrimitive()) {
                try {
                    return json.get(key).getAsBoolean();
                } catch (RuntimeException ignored) {
                    return false;
                }
            }
        }
        return false;
    }

    /** One ordered pixel operation. Parameters are intentionally primitive JSON values. */
    private static final class Operation {
        final String type;
        final String channel;
        final double amount;
        final double inputBlack;
        final double inputWhite;
        final double min;
        final double max;

        private Operation(String type, String channel, double amount, double inputBlack,
                double inputWhite, double min, double max) {
            this.type = type;
            this.channel = channel;
            this.amount = amount;
            this.inputBlack = inputBlack;
            this.inputWhite = inputWhite;
            this.min = min;
            this.max = max;
        }

        static Operation channel(String source) {
            return new Operation("channel", source, 0, 0, 255, 0, 255);
        }

        static Operation simple(String type) {
            return new Operation(type, "luminance", 1, 0, 255, 0, 255);
        }

        @Nullable
        static Operation parse(JsonObject json) {
            if (!json.has("op") || !json.get("op").isJsonPrimitive()) {
                return null;
            }
            String type = normalize(json.get("op").getAsString());
            String channel = json.has("source") ? normalize(json.get("source").getAsString())
                    : "luminance";
            double gamma = json.has("value") ? json.get("value").getAsDouble() : 1.0;
            double black = json.has("inputBlack") ? json.get("inputBlack").getAsDouble() : 0.0;
            double white = json.has("inputWhite") ? json.get("inputWhite").getAsDouble() : 255.0;
            double min = json.has("min") ? json.get("min").getAsDouble() : 0.0;
            double max = json.has("max") ? json.get("max").getAsDouble() : 255.0;

            return switch (type) {
                case "channel" -> new Operation(type, channel, gamma, black, white, min, max);
                case "invert", "normalize" -> simple(type);
                case "gamma" -> gamma > 0 ? new Operation(type, channel, gamma, black, white, min, max) : null;
                case "levels" -> white > black
                        ? new Operation(type, channel, gamma, black, white, min, max) : null;
                case "clamp" -> max >= min
                        ? new Operation(type, channel, gamma, black, white, min, max) : null;
                case "threshold" -> new Operation(type, channel,
                        json.has("value") ? gamma : 128.0, black, white, min, max);
                default -> null;
            };
        }

        Map<String, Object> toMap() {
            Map<String, Object> map = new LinkedHashMap<>();
            switch (type) {
                case "channel" -> {
                    map.put("op", "channel");
                    map.put("source", channel);
                }
                case "gamma" -> {
                    map.put("op", "gamma");
                    map.put("value", amount);
                }
                case "levels" -> {
                    map.put("op", "levels");
                    map.put("inputBlack", inputBlack);
                    map.put("inputWhite", inputWhite);
                }
                case "clamp" -> {
                    map.put("op", "clamp");
                    map.put("min", min);
                    map.put("max", max);
                }
                case "threshold" -> {
                    map.put("op", "threshold");
                    map.put("value", amount);
                }
                default -> map.put("op", type);
            }
            return map;
        }
    }

    /** Stateless pixel execution separated from configuration parsing. */
    private static final class TemplateOperations {
        static TemplateImage luminance(TemplateImage image) {
            return apply(image, List.of(Operation.channel("luminance")));
        }

        static TemplateImage apply(TemplateImage image, List<Operation> operations) {
            int[] source = image.pixels;
            int[] gray = new int[source.length];
            int[] output = new int[source.length];

            for (int i = 0; i < source.length; i++) {
                int pixel = source[i];
                int r = (pixel >> 16) & 0xFF;
                int g = (pixel >> 8) & 0xFF;
                int b = pixel & 0xFF;
                gray[i] = (299 * r + 587 * g + 114 * b + 500) / 1000;
            }

            for (Operation op : operations) {
                switch (op.type) {
                    case "channel" -> applyChannel(source, gray, op.channel);
                    case "invert" -> {
                        for (int i = 0; i < gray.length; i++) {
                            gray[i] = 255 - clamp255(gray[i]);
                        }
                    }
                    case "normalize" -> normalize(source, gray);
                    case "gamma" -> {
                        double inv = 1.0 / op.amount;
                        for (int i = 0; i < gray.length; i++) {
                            gray[i] = (int) Math.round(255.0
                                    * Math.pow(clamp255(gray[i]) / 255.0, inv));
                        }
                    }
                    case "levels" -> {
                        double scale = 255.0 / (op.inputWhite - op.inputBlack);
                        for (int i = 0; i < gray.length; i++) {
                            double value = (clamp255(gray[i]) - op.inputBlack) * scale;
                            gray[i] = clamp255((int) Math.round(value));
                        }
                    }
                    case "clamp" -> {
                        for (int i = 0; i < gray.length; i++) {
                            gray[i] = (int) Math.max(op.min, Math.min(op.max, gray[i]));
                        }
                    }
                    case "threshold" -> {
                        for (int i = 0; i < gray.length; i++) {
                            gray[i] = gray[i] >= op.amount ? 255 : 0;
                        }
                    }
                    default -> {
                        // Unknown operations are ignored; parsing already prevents config errors.
                    }
                }
            }

            for (int i = 0; i < source.length; i++) {
                int alpha = (source[i] >>> 24) & 0xFF;
                int value = clamp255(gray[i]);
                output[i] = (alpha << 24) | (value << 16) | (value << 8) | value;
            }
            return new TemplateImage(image.width, image.height, output);
        }

        private static void applyChannel(int[] source, int[] gray, String channel) {
            for (int i = 0; i < source.length; i++) {
                int pixel = source[i];
                gray[i] = switch (channel) {
                    case "red", "r" -> (pixel >> 16) & 0xFF;
                    case "green", "g" -> (pixel >> 8) & 0xFF;
                    case "blue", "b" -> pixel & 0xFF;
                    case "alpha", "a" -> (pixel >>> 24) & 0xFF;
                    default -> {
                        int r = (pixel >> 16) & 0xFF;
                        int g = (pixel >> 8) & 0xFF;
                        int b = pixel & 0xFF;
                        yield (299 * r + 587 * g + 114 * b + 500) / 1000;
                    }
                };
            }
        }

        private static void normalize(int[] source, int[] gray) {
            int min = 255;
            int max = 0;
            for (int i = 0; i < source.length; i++) {
                if ((source[i] >>> 24) == 0) {
                    continue;
                }
                min = Math.min(min, gray[i]);
                max = Math.max(max, gray[i]);
            }
            int range = max - min;
            if (range <= 0) {
                return;
            }
            for (int i = 0; i < source.length; i++) {
                if ((source[i] >>> 24) == 0) {
                    continue;
                }
                gray[i] = (gray[i] - min) * 255 / range;
            }
        }

        private static int clamp255(int value) {
            return Math.max(0, Math.min(255, value));
        }
    }
}
