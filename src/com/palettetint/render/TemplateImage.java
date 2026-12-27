package com.palettetint.render;

import com.mojang.blaze3d.platform.NativeImage;
import com.palettetint.api.PaletteRule;

import net.minecraft.client.renderer.texture.TextureAtlasSprite;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;

/** Small ARGB pixel container used for grayscale templates and generated colorized textures. */
public final class TemplateImage {
    public final int width;
    public final int height;
    /** Pixels in 0xAARRGGBB order. */
    public final int[] pixels;

    public TemplateImage(int width, int height, int[] pixels) {
        this.width = width;
        this.height = height;
        this.pixels = pixels;
    }

    public static TemplateImage fromStream(InputStream stream) throws IOException {
        BufferedImage image = javax.imageio.ImageIO.read(stream);
        if (image == null) {
            throw new IOException("Unsupported image");
        }
        int width = image.getWidth();
        int height = image.getHeight();
        int[] pixels = new int[width * height];
        int[] row = new int[width];
        for (int y = 0; y < height; y++) {
            image.getRGB(0, y, width, 1, row, 0, width);
            System.arraycopy(row, 0, pixels, y * width, width);
        }
        return new TemplateImage(width, height, pixels);
    }

    /**
     * Reads the layer's atlased texture pixels, multiplies them by the original Tetra tint and
     * converts the result to a normalized grayscale template. Forge's sprite pixel accessor
     * returns NativeImage's internal ABGR-packed integer.
     */
    public static TemplateImage fromTintedSprite(TextureAtlasSprite sprite, int tintRgb) {
        if (sprite.m_245424_() == null) {
            throw new IllegalStateException("Sprite has no contents");
        }
        int width = sprite.m_245424_().m_246492_();
        int height = sprite.m_245424_().m_245330_();
        if (width <= 0 || height <= 0) {
            throw new IllegalStateException("Sprite has invalid size " + width + "x" + height);
        }
        int[] pixels = new int[width * height];
        int tintR = (tintRgb >> 16) & 0xFF;
        int tintG = (tintRgb >> 8) & 0xFF;
        int tintB = tintRgb & 0xFF;
        int minLum = 255;
        int maxLum = 0;
        int[] lums = new int[width * height];
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                int raw = sprite.getPixelRGBA(0, x, y);
                int alpha = (raw >>> 24) & 0xFF;
                if (alpha == 0) {
                    continue;
                }
                int r = raw & 0xFF;
                int g = (raw >> 8) & 0xFF;
                int b = (raw >> 16) & 0xFF;
                int tr = r * tintR / 255;
                int tg = g * tintG / 255;
                int tb = b * tintB / 255;
                int lum = (299 * tr + 587 * tg + 114 * tb + 500) / 1000;
                int index = y * width + x;
                lums[index] = lum;
                pixels[index] = alpha << 24;
                if (lum < minLum) {
                    minLum = lum;
                }
                if (lum > maxLum) {
                    maxLum = lum;
                }
            }
        }
        int range = maxLum - minLum;
        if (range > 0) {
            for (int i = 0; i < pixels.length; i++) {
                if ((pixels[i] >>> 24) == 0) {
                    continue;
                }
                int gray = (lums[i] - minLum) * 255 / range;
                pixels[i] = (pixels[i] & 0xFF000000) | (gray << 16) | (gray << 8) | gray;
            }
        } else {
            for (int i = 0; i < pixels.length; i++) {
                if ((pixels[i] >>> 24) == 0) {
                    continue;
                }
                int gray = lums[i];
                pixels[i] = (pixels[i] & 0xFF000000) | (gray << 16) | (gray << 8) | gray;
            }
        }
        return new TemplateImage(width, height, pixels);
    }

    /**
     * Rasterizes the layer's original atlased sprite pixels with the supplied RGB tint applied.
     * Used when an item is rendered as a single combined texture but some layers are not taken
     * over by the palette pipeline and must keep their original colors.
     */
    public static TemplateImage fromSprite(TextureAtlasSprite sprite, int tintRgb) {
        if (sprite.m_245424_() == null) {
            throw new IllegalStateException("Sprite has no contents");
        }
        int width = sprite.m_245424_().m_246492_();
        int height = sprite.m_245424_().m_245330_();
        if (width <= 0 || height <= 0) {
            throw new IllegalStateException("Sprite has invalid size " + width + "x" + height);
        }
        int[] pixels = new int[width * height];
        int tintR = (tintRgb >> 16) & 0xFF;
        int tintG = (tintRgb >> 8) & 0xFF;
        int tintB = tintRgb & 0xFF;
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                int raw = sprite.getPixelRGBA(0, x, y);
                int alpha = (raw >>> 24) & 0xFF;
                if (alpha == 0) {
                    continue;
                }
                int r = (raw & 0xFF) * tintR / 255;
                int g = ((raw >> 8) & 0xFF) * tintG / 255;
                int b = ((raw >> 16) & 0xFF) * tintB / 255;
                pixels[y * width + x] = (alpha << 24) | (r << 16) | (g << 8) | b;
            }
        }
        return new TemplateImage(width, height, pixels);
    }

    public TemplateImage recolor(PaletteRule rule, int materialColor) {
        int[] palette = rule.buildPalette(materialColor & 0xFFFFFF);
        int[] output = new int[pixels.length];
        for (int i = 0; i < pixels.length; i++) {
            int pixel = pixels[i];
            int alpha = (pixel >>> 24) & 0xFF;
            if (alpha == 0) {
                continue;
            }
            int r = (pixel >> 16) & 0xFF;
            int g = (pixel >> 8) & 0xFF;
            int b = pixel & 0xFF;
            int gray = (299 * r + 587 * g + 114 * b + 500) / 1000;
            int level = rule.nearestLevel(gray);
            output[i] = (alpha << 24) | (palette[level] & 0xFFFFFF);
        }
        return new TemplateImage(width, height, output);
    }

    public NativeImage toNativeImage() {
        NativeImage image = new NativeImage(width, height, true);
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                int pixel = pixels[y * width + x];
                int a = (pixel >>> 24) & 0xFF;
                int r = (pixel >> 16) & 0xFF;
                int g = (pixel >> 8) & 0xFF;
                int b = pixel & 0xFF;
                // NativeImage RGBA storage is little-endian ABGR inside an int.
                int packed = (a << 24) | (b << 16) | (g << 8) | r;
                image.m_84988_(x, y, packed);
            }
        }
        return image;
    }

    public long contentHash() {
        long hash = 0xcbf29ce484222325L;
        hash ^= width;
        hash *= 0x100000001b3L;
        hash ^= height;
        hash *= 0x100000001b3L;
        for (int pixel : pixels) {
            hash ^= pixel;
            hash *= 0x100000001b3L;
        }
        return hash;
    }
}