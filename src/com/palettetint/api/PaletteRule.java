package com.palettetint.api;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * A palette rule turns a grayscale template plus a material color into colored pixels.
 *
 * <p>The rule contains seven palette levels. A material color is converted to HSV, then every
 * level gets its brightness (value), saturation multiplier and hue offset from the rule. The
 * grayscale template is quantized to the nearest anchor and filled with the matching level.</p>
 */
public final class PaletteRule {
    public static final int[] DEFAULT_ANCHORS = { 24, 68, 107, 150, 190, 216, 255 };
    public static final int LEVEL_COUNT = 7;

    public final String id;
    public final int priority;
    public final List<String> materials;
    public final List<String> categories;
    public final int[] anchors;
    public final Level[] levels;

    public final float saturationMin;
    public final float saturationMax;
    public final float saturationScale;
    public final float neutralThreshold;

    public final boolean hasValueRange;
    public final float valueInputScale;
    public final float valueInputOffset;
    public final float valueMin;
    public final float valueMax;
    public final float valueReference;

    // Optional HSV conditions for selecting metal sub-styles.
    public final float conditionHueMin;
    public final float conditionHueMax;
    public final float conditionSaturationMin;
    public final float conditionSaturationMax;
    public final float conditionValueMin;
    public final float conditionValueMax;

    public final int order;

    public static final class Level {
        public final float value;
        public final float saturation;
        public final float hueOffset;
        public final boolean hasHueClamp;
        public final float hueMin;
        public final float hueMax;

        public Level(float value, float saturation, float hueOffset,
                boolean hasHueClamp, float hueMin, float hueMax) {
            this.value = value;
            this.saturation = saturation;
            this.hueOffset = hueOffset;
            this.hasHueClamp = hasHueClamp;
            this.hueMin = hueMin;
            this.hueMax = hueMax;
        }
    }

    private PaletteRule(String id, int priority, List<String> materials, List<String> categories,
            int[] anchors, Level[] levels, float saturationMin, float saturationMax,
            float saturationScale, float neutralThreshold, boolean hasValueRange,
            float valueInputScale, float valueInputOffset, float valueMin, float valueMax,
            float valueReference, float conditionHueMin, float conditionHueMax,
            float conditionSaturationMin, float conditionSaturationMax,
            float conditionValueMin, float conditionValueMax, int order) {
        this.id = id;
        this.priority = priority;
        this.materials = Collections.unmodifiableList(materials);
        this.categories = Collections.unmodifiableList(categories);
        this.anchors = anchors;
        this.levels = levels;
        this.saturationMin = saturationMin;
        this.saturationMax = saturationMax;
        this.saturationScale = saturationScale;
        this.neutralThreshold = neutralThreshold;
        this.hasValueRange = hasValueRange;
        this.valueInputScale = valueInputScale;
        this.valueInputOffset = valueInputOffset;
        this.valueMin = valueMin;
        this.valueMax = valueMax;
        this.valueReference = valueReference;
        this.conditionHueMin = conditionHueMin;
        this.conditionHueMax = conditionHueMax;
        this.conditionSaturationMin = conditionSaturationMin;
        this.conditionSaturationMax = conditionSaturationMax;
        this.conditionValueMin = conditionValueMin;
        this.conditionValueMax = conditionValueMax;
        this.order = order;
    }

    public static PaletteRule parse(JsonObject json, String fallbackId, int order) {
        String id = json.has("id") && json.get("id").isJsonPrimitive()
                ? json.get("id").getAsString()
                : fallbackId;
        int priority = json.has("priority") ? json.get("priority").getAsInt() : 100;

        List<String> materials = new ArrayList<>();
        List<String> categories = new ArrayList<>();
        float hueMin = Float.NaN;
        float hueMax = Float.NaN;
        float satMin = Float.NaN;
        float satMax = Float.NaN;
        float valMin = Float.NaN;
        float valMax = Float.NaN;
        if (json.has("match") && json.get("match").isJsonObject()) {
            JsonObject match = json.getAsJsonObject("match");
            readStringList(match, "materials", materials);
            readStringList(match, "categories", categories);
            hueMin = readFloat(match, "hueMin", Float.NaN);
            hueMax = readFloat(match, "hueMax", Float.NaN);
            satMin = readFloat(match, "saturationMin", Float.NaN);
            satMax = readFloat(match, "saturationMax", Float.NaN);
            valMin = readFloat(match, "valueMin", Float.NaN);
            valMax = readFloat(match, "valueMax", Float.NaN);
        }

        int[] anchors = DEFAULT_ANCHORS.clone();
        if (json.has("anchors") && json.get("anchors").isJsonArray()) {
            int[] parsed = readIntArray(json.getAsJsonArray("anchors"));
            if (parsed.length == LEVEL_COUNT) {
                anchors = parsed;
            }
        }

        float saturationMin = 0.0F;
        float saturationMax = 1.0F;
        if (json.has("saturationRange") && json.get("saturationRange").isJsonArray()) {
            float[] range = readFloatArray(json.getAsJsonArray("saturationRange"));
            if (range.length >= 2) {
                saturationMin = clamp(range[0], 0.0F, 1.0F);
                saturationMax = clamp(range[1], saturationMin, 1.0F);
            }
        }
        float saturationScale = readFloat(json, "saturationScale", 1.0F);
        float neutralThreshold = readFloat(json, "neutralThreshold", 0.0F);

        boolean hasValueRange = false;
        float inputScale = 1.0F;
        float inputOffset = 0.0F;
        float valueMin = 0.0F;
        float valueMax = 1.0F;
        float valueReference = 1.0F;
        if (json.has("valueRange") && json.get("valueRange").isJsonObject()) {
            JsonObject range = json.getAsJsonObject("valueRange");
            hasValueRange = true;
            inputScale = readFloat(range, "inputScale", 1.0F);
            inputOffset = readFloat(range, "inputOffset", 0.0F);
            valueMin = readFloat(range, "min", 0.0F);
            valueMax = readFloat(range, "max", 1.0F);
            valueReference = readFloat(range, "reference", 1.0F);
            if (valueReference <= 0.0001F) {
                valueReference = 1.0F;
            }
        }

        Level[] levels = new Level[LEVEL_COUNT];
        if (json.has("levels") && json.get("levels").isJsonArray()) {
            JsonArray array = json.getAsJsonArray("levels");
            for (int i = 0; i < LEVEL_COUNT; i++) {
                if (i >= array.size() || !array.get(i).isJsonObject()) {
                    throw new IllegalArgumentException("Rule " + id + " needs 7 palette levels");
                }
                JsonObject levelJson = array.get(i).getAsJsonObject();
                float value = readFloat(levelJson, "value", 1.0F);
                float saturation = readFloat(levelJson, "saturation", 1.0F);
                float hueOffset = readFloat(levelJson, "hueOffset", 0.0F);
                boolean hasHueClamp = false;
                float levelHueMin = 0.0F;
                float levelHueMax = 360.0F;
                if (levelJson.has("hueClamp") && levelJson.get("hueClamp").isJsonArray()) {
                    float[] clamp = readFloatArray(levelJson.getAsJsonArray("hueClamp"));
                    if (clamp.length >= 2) {
                        hasHueClamp = true;
                        levelHueMin = clamp[0];
                        levelHueMax = clamp[1];
                    }
                }
                levels[i] = new Level(value, saturation, hueOffset, hasHueClamp,
                        levelHueMin, levelHueMax);
            }
        } else {
            throw new IllegalArgumentException("Rule " + id + " is missing levels");
        }

        return new PaletteRule(id, priority, materials, categories, anchors, levels,
                saturationMin, saturationMax, saturationScale, neutralThreshold,
                hasValueRange, inputScale, inputOffset, valueMin, valueMax, valueReference,
                hueMin, hueMax, satMin, satMax, valMin, valMax, order);
    }

    public boolean matchesMaterialKey(String materialKey) {
        if (materials.isEmpty() || materialKey == null) {
            return false;
        }
        String shortKey = stripNamespace(materialKey);
        for (String material : materials) {
            if (stripNamespace(material).equalsIgnoreCase(shortKey)) {
                return true;
            }
        }
        return false;
    }

    public boolean matchesCategory(String category) {
        if (categories.isEmpty() || category == null) {
            return false;
        }
        for (String candidate : categories) {
            if (candidate.equalsIgnoreCase(category)) {
                return true;
            }
        }
        return false;
    }

    public boolean matchesColor(int rgb) {
        float[] hsv = rgbToHsv(rgb);
        float hue = hsv[0];
        float saturation = hsv[1];
        float value = hsv[2];
        if (!Float.isNaN(conditionHueMin) && hue < conditionHueMin) {
            return false;
        }
        if (!Float.isNaN(conditionHueMax) && hue > conditionHueMax) {
            return false;
        }
        if (!Float.isNaN(conditionSaturationMin) && saturation < conditionSaturationMin) {
            return false;
        }
        if (!Float.isNaN(conditionSaturationMax) && saturation > conditionSaturationMax) {
            return false;
        }
        if (!Float.isNaN(conditionValueMin) && value < conditionValueMin) {
            return false;
        }
        if (!Float.isNaN(conditionValueMax) && value > conditionValueMax) {
            return false;
        }
        return true;
    }

    /** Builds the seven RGB (0xRRGGBB) palette entries for a material color. */
    public int[] buildPalette(int rgb) {
        float[] hsv = rgbToHsv(rgb);
        float hue = hsv[0];
        float saturationIn = hsv[1];
        float valueIn = hsv[2];

        float saturation;
        if (neutralThreshold > 0.0F && saturationIn < neutralThreshold) {
            saturation = 0.0F;
        } else {
            saturation = clamp(saturationIn, saturationMin, saturationMax) * saturationScale;
        }
        saturation = clamp(saturation, 0.0F, 1.0F);

        float scale = 1.0F;
        if (hasValueRange) {
            float mainValue = clamp(valueIn * valueInputScale + valueInputOffset,
                    valueMin, valueMax);
            scale = mainValue / valueReference;
        }

        int[] palette = new int[LEVEL_COUNT];
        for (int i = 0; i < LEVEL_COUNT; i++) {
            Level level = levels[i];
            float value = clamp(level.value * scale, 0.0F, 1.0F);
            float levelSaturation = clamp(level.saturation * saturation, 0.0F, 1.0F);
            float levelHue = hue + level.hueOffset;
            if (level.hasHueClamp) {
                levelHue = clamp(levelHue, level.hueMin, level.hueMax);
            }
            levelHue = wrapHue(levelHue);
            palette[i] = hsvToRgb24(levelHue, levelSaturation, value);
        }
        return palette;
    }

    public int nearestLevel(int gray) {
        int best = 0;
        int bestDiff = Integer.MAX_VALUE;
        for (int i = 0; i < anchors.length; i++) {
            int diff = Math.abs(anchors[i] - gray);
            if (diff < bestDiff) {
                bestDiff = diff;
                best = i;
            }
        }
        return best;
    }

    public static float[] rgbToHsv(int rgb) {
        float r = ((rgb >> 16) & 0xFF) / 255.0F;
        float g = ((rgb >> 8) & 0xFF) / 255.0F;
        float b = (rgb & 0xFF) / 255.0F;
        float max = Math.max(r, Math.max(g, b));
        float min = Math.min(r, Math.min(g, b));
        float delta = max - min;
        float hue;
        if (delta == 0.0F) {
            hue = 0.0F;
        } else if (max == r) {
            hue = 60.0F * (((g - b) / delta) % 6.0F);
        } else if (max == g) {
            hue = 60.0F * (((b - r) / delta) + 2.0F);
        } else {
            hue = 60.0F * (((r - g) / delta) + 4.0F);
        }
        if (hue < 0.0F) {
            hue += 360.0F;
        }
        float saturation = max == 0.0F ? 0.0F : delta / max;
        return new float[] { wrapHue(hue), saturation, max };
    }

    public static int hsvToRgb24(float hue, float saturation, float value) {
        float h = wrapHue(hue) / 60.0F;
        int sector = (int) Math.floor(h);
        float fraction = h - sector;
        float p = value * (1.0F - saturation);
        float q = value * (1.0F - saturation * fraction);
        float t = value * (1.0F - saturation * (1.0F - fraction));
        float r;
        float g;
        float b;
        switch (sector % 6) {
            case 0:
                r = value; g = t; b = p; break;
            case 1:
                r = q; g = value; b = p; break;
            case 2:
                r = p; g = value; b = t; break;
            case 3:
                r = p; g = q; b = value; break;
            case 4:
                r = t; g = p; b = value; break;
            default:
                r = value; g = p; b = q; break;
        }
        int ri = (int) Math.round(clamp(r, 0.0F, 1.0F) * 255.0F);
        int gi = (int) Math.round(clamp(g, 0.0F, 1.0F) * 255.0F);
        int bi = (int) Math.round(clamp(b, 0.0F, 1.0F) * 255.0F);
        return (ri << 16) | (gi << 8) | bi;
    }

    public static String stripNamespace(String id) {
        int colon = id.indexOf(':');
        return colon >= 0 ? id.substring(colon + 1) : id;
    }

    public static float clamp(float value, float min, float max) {
        return value < min ? min : Math.min(value, max);
    }

    public static float wrapHue(float hue) {
        float result = hue % 360.0F;
        return result < 0.0F ? result + 360.0F : result;
    }

    private static void readStringList(JsonObject object, String key, List<String> target) {
        if (object.has(key) && object.get(key).isJsonArray()) {
            for (JsonElement element : object.getAsJsonArray(key)) {
                if (element.isJsonPrimitive()) {
                    target.add(element.getAsString().toLowerCase(Locale.ROOT));
                }
            }
        }
    }

    private static float readFloat(JsonObject object, String key, float fallback) {
        if (object.has(key) && object.get(key).isJsonPrimitive()) {
            try {
                return object.get(key).getAsFloat();
            } catch (RuntimeException ignored) {
                return fallback;
            }
        }
        return fallback;
    }

    private static float[] readFloatArray(JsonArray array) {
        float[] result = new float[array.size()];
        for (int i = 0; i < result.length; i++) {
            result[i] = array.get(i).getAsFloat();
        }
        return result;
    }

    private static int[] readIntArray(JsonArray array) {
        int[] result = new int[array.size()];
        for (int i = 0; i < result.length; i++) {
            result[i] = array.get(i).getAsInt();
        }
        return result;
    }
}