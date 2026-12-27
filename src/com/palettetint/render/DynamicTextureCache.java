package com.palettetint.render;

import com.palettetint.TetraTintMod;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.ResourceLocation;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HashMap;
import java.util.Map;

/** Creates, caches and clears the dynamic item textures produced by palette recoloring. */
public final class DynamicTextureCache {
    private static final int MAX_ENTRIES = 4096;
    private static final Map<String, ResourceLocation> IDS = new HashMap<>();
    private static final Map<String, DynamicTexture> TEXTURES = new HashMap<>();
    private static volatile int generation;

    private DynamicTextureCache() {
    }

    public static int generation() {
        return generation;
    }

    public static synchronized void clear() {
        IDS.clear();
        TEXTURES.clear();
        generation++;
    }

    public static synchronized ResourceLocation getOrCreate(String key, TemplateImage image) {
        if (IDS.size() >= MAX_ENTRIES) {
            clear();
        }
        ResourceLocation existing = IDS.get(key);
        if (existing != null) {
            return existing;
        }
        String hash = sha256(key, 24);
        ResourceLocation id = new ResourceLocation(TetraTintMod.MODID, "dynamic/tint/" + hash);
        DynamicTexture texture = new DynamicTexture(image.toNativeImage());
        Minecraft minecraft = Minecraft.m_91087_();
        if (minecraft != null) {
            minecraft.m_91097_().m_118495_(id, texture);
        }
        TEXTURES.put(key, texture);
        IDS.put(key, id);
        return id;
    }

    private static String sha256(String value, int chars) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] bytes = digest.digest(value.getBytes(StandardCharsets.UTF_8));
            StringBuilder builder = new StringBuilder(bytes.length * 2);
            for (byte b : bytes) {
                builder.append(Character.forDigit((b >> 4) & 0xF, 16));
                builder.append(Character.forDigit(b & 0xF, 16));
            }
            return builder.substring(0, Math.min(chars, builder.length()));
        } catch (Exception exception) {
            return Integer.toHexString(value.hashCode());
        }
    }
}