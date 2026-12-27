package com.palettetint.render;

import com.palettetint.TetraTintMod;
import com.palettetint.api.TetraTintAPI;
import com.palettetint.api.TintContext;

import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;

import javax.annotation.Nullable;
import java.lang.reflect.Method;
import java.util.List;
import java.util.Locale;

/**
 * Resolves the material color: API provider -> material texture tint (falling back to glyph tint
 * when texture tint is pure white) -> free_tetra auto tint -> average sprite color -> #D8D8D8.
 */
public final class ColorResolver {
    private static final int DEFAULT_COLOR = 0xD8D8D8;
    private static volatile boolean autoTintLookedUp;
    @Nullable
    private static volatile Method freeTetraAutoTint;

    private ColorResolver() {
    }

    public static int resolve(TintContext context, List<BakedQuad> layerQuads) {
        Integer provided = TetraTintAPI.findColor(context);
        if (provided != null) {
            return provided & 0xFFFFFF;
        }

        int textureTint = context.getMaterialTextureTint() & 0xFFFFFF;
        int glyphTint = context.getMaterialGlyphTint() & 0xFFFFFF;
        // White texture tint carries no color information (vanilla Tetra uses it for iron).
        if (textureTint != 0 && textureTint != 0xFFFFFF) {
            return textureTint;
        }
        if (glyphTint != 0) {
            return glyphTint;
        }
        if (textureTint == 0xFFFFFF) {
            return textureTint;
        }

        Integer auto = resolveFreeTetraAutoTint(context);
        if (auto != null) {
            return auto & 0xFFFFFF;
        }

        if (layerQuads != null && !layerQuads.isEmpty()) {
            BakedQuad quad = layerQuads.get(0);
            TextureAtlasSprite sprite = quad.m_173410_();
            if (sprite != null) {
                Integer average = averageSpriteColor(sprite);
                if (average != null) {
                    return average & 0xFFFFFF;
                }
            }
        }
        return DEFAULT_COLOR;
    }

    @Nullable
    private static Integer resolveFreeTetraAutoTint(TintContext context) {
        Method method = lookupAutoTintMethod();
        if (method == null) {
            return null;
        }
        String materialKey = context.getMaterialKey();
        if (materialKey.isEmpty()) {
            return null;
        }
        String[] candidates = materialKey.indexOf(':') >= 0
                ? new String[] { materialKey }
                : new String[] { materialKey, "minecraft:" + materialKey, "tetra:" + materialKey };
        for (String candidate : candidates) {
            try {
                Object result = method.invoke(null, candidate);
                if (result instanceof String hex && !hex.isBlank()) {
                    return Integer.parseInt(hex.trim(), 16) & 0xFFFFFF;
                }
            } catch (Throwable ignored) {
            }
        }
        return null;
    }

    @Nullable
    private static Method lookupAutoTintMethod() {
        if (!autoTintLookedUp) {
            synchronized (ColorResolver.class) {
                if (!autoTintLookedUp) {
                    try {
                        Class<?> clazz = Class.forName("com.freetetra.ClientAutoTint");
                        freeTetraAutoTint = clazz.getMethod("resolveItemColor", String.class);
                    } catch (Throwable ignored) {
                        freeTetraAutoTint = null;
                    }
                    autoTintLookedUp = true;
                }
            }
        }
        return freeTetraAutoTint;
    }

    @Nullable
    private static Integer averageSpriteColor(TextureAtlasSprite sprite) {
        try {
            if (sprite.m_245424_() == null) {
                return null;
            }
            int width = sprite.m_245424_().m_246492_();
            int height = sprite.m_245424_().m_245330_();
            if (width <= 0 || height <= 0) {
                return null;
            }
            int step = Math.max(1, Math.min(width, height) / 32);
            double sumR = 0.0;
            double sumG = 0.0;
            double sumB = 0.0;
            double sumWeight = 0.0;
            for (int y = 0; y < height; y += step) {
                for (int x = 0; x < width; x += step) {
                    int raw = sprite.getPixelRGBA(0, x, y);
                    int alpha = (raw >>> 24) & 0xFF;
                    if (alpha < 32) {
                        continue;
                    }
                    int r = raw & 0xFF;
                    int g = (raw >> 8) & 0xFF;
                    int b = (raw >> 16) & 0xFF;
                    double max = Math.max(r, Math.max(g, b));
                    double min = Math.min(r, Math.min(g, b));
                    double chroma = (max - min) / 255.0;
                    double luminance = (0.299 * r + 0.587 * g + 0.114 * b) / 255.0;
                    double weight = (alpha / 255.0) * (0.35 + chroma);
                    if (luminance < 0.06 && chroma < 0.06) {
                        weight *= 0.15;
                    }
                    if (luminance > 0.96 && chroma < 0.06) {
                        weight *= 0.5;
                    }
                    sumR += r * weight;
                    sumG += g * weight;
                    sumB += b * weight;
                    sumWeight += weight;
                }
            }
            if (sumWeight <= 0.0) {
                return null;
            }
            double r = sumR / sumWeight;
            double g = sumG / sumWeight;
            double b = sumB / sumWeight;
            double luminance = (0.299 * r + 0.587 * g + 0.114 * b) / 255.0;
            if (luminance > 0.001 && luminance < 0.28) {
                double scale = 0.28 / luminance;
                r *= scale;
                g *= scale;
                b *= scale;
            } else if (luminance > 0.88) {
                double scale = 0.88 / luminance;
                r *= scale;
                g *= scale;
                b *= scale;
            }
            int ri = clampByte(r);
            int gi = clampByte(g);
            int bi = clampByte(b);
            return (ri << 16) | (gi << 8) | bi;
        } catch (RuntimeException exception) {
            TetraTintMod.LOGGER.warn("Failed to compute average sprite color: {}",
                    exception.toString());
            return null;
        }
    }

    private static int clampByte(double value) {
        int rounded = (int) Math.round(value);
        return Math.max(0, Math.min(255, rounded));
    }

    @SuppressWarnings("unused")
    private static String hex(int color) {
        return String.format(Locale.ROOT, "%06x", color & 0xFFFFFF);
    }
}