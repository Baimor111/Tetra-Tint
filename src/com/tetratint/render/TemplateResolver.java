package com.tetratint.render;

import com.tetratint.TetraTintMod;
import com.tetratint.api.TetraTintAPI;
import com.tetratint.api.TintContext;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;
import net.minecraftforge.fml.loading.FMLPaths;

import javax.annotation.Nullable;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Resolves the grayscale template for a layer in this order:
 * API provider -> config/tetra_tint/templates -> original metal texture -> original tinted sprite rasterized to grayscale.
 */
public final class TemplateResolver {
    private static final Map<String, TemplateImage> CACHE = new HashMap<>();

    private TemplateResolver() {
    }

    public static synchronized void clear() {
        CACHE.clear();
    }

    public static final class Result {
        public final TemplateImage image;
        public final String sourceKey;

        Result(TemplateImage image, String sourceKey) {
            this.image = image;
            this.sourceKey = sourceKey;
        }
    }

    @Nullable
    public static Result resolve(TintContext context, List<BakedQuad> layerQuads) {
        ResourceLocation provided = TetraTintAPI.findTemplate(context);
        if (provided != null) {
            TemplateImage image = loadProvided(provided);
            if (image != null) {
                return new Result(image, "provider:" + provided);
            }
        }

        Path templateFile = templateFile(context.getPartId());
        if (templateFile != null && Files.isRegularFile(templateFile)) {
            TemplateImage image = loadFile(templateFile);
            if (image != null) {
                return new Result(image, "file:" + templateFile.toAbsolutePath());
            }
        }

        ResourceLocation metalLocation = metalTextureLocation(context);
        if (metalLocation != null) {
            TemplateImage image = loadAssetTexture(metalLocation);
            if (image != null) {
                return new Result(image, "metal:" + metalLocation);
            }
        }

        if (layerQuads != null && !layerQuads.isEmpty()) {
            BakedQuad quad = layerQuads.get(0);
            TextureAtlasSprite sprite = quad.m_173410_();
            if (sprite != null) {
                int tint = context.getOriginalTint();
                if ((tint & 0xFFFFFF) == 0) {
                    tint = context.getMaterialTextureTint();
                }
                if ((tint & 0xFFFFFF) == 0) {
                    tint = 0xFFFFFF;
                }
                ResourceLocation spriteName = sprite.m_245424_() == null
                        ? null
                        : sprite.m_245424_().m_246162_();
                String key = "derived:" + spriteName + ":" + Integer.toHexString(tint & 0xFFFFFF);
                TemplateImage cached = CACHE.get(key);
                if (cached != null) {
                    return new Result(cached, key);
                }
                try {
                    TemplateImage derived = TemplateImage.fromTintedSprite(sprite, tint & 0xFFFFFF);
                    CACHE.put(key, derived);
                    return new Result(derived, key);
                } catch (RuntimeException exception) {
                    TetraTintMod.LOGGER.warn("Failed to rasterize tinted sprite {}: {}",
                            spriteName, exception.toString());
                }
            }
        }
        return null;
    }

    @Nullable
    private static Path templateFile(String partId) {
        if (partId == null || partId.isEmpty()) {
            return null;
        }
        String namespace;
        String path;
        int colon = partId.indexOf(':');
        if (colon >= 0) {
            namespace = partId.substring(0, colon);
            path = partId.substring(colon + 1);
        } else {
            namespace = "tetra";
            path = partId;
        }
        if (namespace.isEmpty() || path.isEmpty()) {
            return null;
        }
        Path base = FMLPaths.CONFIGDIR.get().resolve("tetra_tint").resolve("templates")
                .resolve(namespace);
        Path target = base.resolve(path + ".png").normalize();
        if (!target.startsWith(base)) {
            return null;
        }
        return target;
    }

    @Nullable
    private static TemplateImage loadProvided(ResourceLocation location) {
        String key = "provider:" + location;
        TemplateImage cached = CACHE.get(key);
        if (cached != null) {
            return cached;
        }
        Minecraft minecraft = Minecraft.m_91087_();
        if (minecraft == null) {
            return null;
        }
        for (ResourceLocation candidate : providerCandidates(location)) {
            Optional<Resource> resource = minecraft.m_91098_().m_213713_(candidate);
            if (resource.isEmpty()) {
                continue;
            }
            try (InputStream stream = resource.get().m_215507_()) {
                TemplateImage image = TemplateImage.fromStream(stream);
                CACHE.put(key, image);
                return image;
            } catch (Exception exception) {
                TetraTintMod.LOGGER.warn("Failed to read template {}: {}",
                        candidate, exception.toString());
            }
        }
        return null;
    }

    private static java.util.List<ResourceLocation> providerCandidates(ResourceLocation location) {
        java.util.List<ResourceLocation> candidates = new java.util.ArrayList<>(3);
        candidates.add(location);
        String path = location.m_135815_();
        if (!path.startsWith("textures/")) {
            String withTextures = path.endsWith(".png")
                    ? "textures/" + path
                    : "textures/" + path + ".png";
            candidates.add(new ResourceLocation(location.m_135827_(), withTextures));
        } else if (!path.endsWith(".png")) {
            candidates.add(new ResourceLocation(location.m_135827_(), path + ".png"));
        }
        return candidates;
    }

    @Nullable
    private static TemplateImage loadFile(Path file) {
        String key = "file:" + file.toAbsolutePath() + ":" + fileModified(file);
        TemplateImage cached = CACHE.get(key);
        if (cached != null) {
            return cached;
        }
        try (InputStream stream = Files.newInputStream(file)) {
            TemplateImage image = TemplateImage.fromStream(stream);
            CACHE.put(key, image);
            return image;
        } catch (Exception exception) {
            TetraTintMod.LOGGER.warn("Failed to read template file {}: {}",
                    file, exception.toString());
            return null;
        }
    }

    private static long fileModified(Path file) {
        try {
            return Files.getLastModifiedTime(file).toMillis();
        } catch (Exception ignored) {
            return 0L;
        }
    }

    @Nullable
    private static ResourceLocation metalTextureLocation(TintContext context) {
        ResourceLocation base = context.getMaterialTextureLocation();
        if (base == null) {
            base = context.getOriginalTexture();
        }
        if (base == null) {
            return null;
        }
        String path = base.m_135815_();
        int slash = path.lastIndexOf('/');
        String prefix = slash >= 0 ? path.substring(0, slash + 1) : "";
        return new ResourceLocation(base.m_135827_(), prefix + "metal");
    }

    @Nullable
    private static TemplateImage loadAssetTexture(ResourceLocation textureLocation) {
        String key = "metal:" + textureLocation;
        TemplateImage cached = CACHE.get(key);
        if (cached != null) {
            return cached;
        }
        Minecraft minecraft = Minecraft.m_91087_();
        if (minecraft == null) {
            return null;
        }
        ResourceLocation asset = new ResourceLocation(textureLocation.m_135827_(),
                "textures/" + textureLocation.m_135815_() + ".png");
        Optional<Resource> resource = minecraft.m_91098_().m_213713_(asset);
        if (resource.isEmpty()) {
            return null;
        }
        try (InputStream stream = resource.get().m_215507_()) {
            TemplateImage image = TemplateImage.fromStream(stream);
            CACHE.put(key, image);
            return image;
        } catch (Exception exception) {
            TetraTintMod.LOGGER.warn("Failed to read metal template {}: {}",
                    asset, exception.toString());
            return null;
        }
    }
}
