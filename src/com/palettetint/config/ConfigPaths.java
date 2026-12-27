package com.palettetint.config;

import com.palettetint.TetraTintMod;

import net.minecraftforge.fml.loading.FMLPaths;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.stream.Stream;

/**
 * Central configuration paths. Version 1.1 uses {@code config/palette_tint}; an older
 * {@code config/tetra_tint} directory is copied once when the new directory is first created.
 */
public final class ConfigPaths {
    public static final String DIRECTORY = "palette_tint";
    public static final String LEGACY_DIRECTORY = "tetra_tint";

    private static volatile Path root;

    private ConfigPaths() {
    }

    public static Path root() {
        Path current = root;
        if (current == null) {
            synchronized (ConfigPaths.class) {
                current = root;
                if (current == null) {
                    current = initialize();
                    root = current;
                }
            }
        }
        return current;
    }

    public static Path templates() {
        return root().resolve("templates");
    }

    public static Path rules() {
        return root().resolve("rules");
    }

    private static Path initialize() {
        Path configDir = FMLPaths.CONFIGDIR.get();
        Path target = configDir.resolve(DIRECTORY);
        Path legacy = configDir.resolve(LEGACY_DIRECTORY);

        boolean freshDirectory = !Files.isDirectory(target);
        try {
            Files.createDirectories(target);
            Files.createDirectories(target.resolve("templates"));
            Files.createDirectories(target.resolve("rules"));
        } catch (IOException exception) {
            TetraTintMod.LOGGER.error("Failed to create config directory {}", target, exception);
        }

        if (freshDirectory && Files.isDirectory(legacy)) {
            copyLegacy(legacy, target);
        }
        return target;
    }

    private static void copyLegacy(Path source, Path target) {
        try (Stream<Path> stream = Files.walk(source)) {
            stream.forEach(sourcePath -> {
                try {
                    Path relative = source.relativize(sourcePath);
                    Path targetPath = target.resolve(relative).normalize();
                    if (!targetPath.startsWith(target)) {
                        return;
                    }
                    if (Files.isDirectory(sourcePath)) {
                        Files.createDirectories(targetPath);
                    } else if (!Files.exists(targetPath)) {
                        Files.createDirectories(targetPath.getParent());
                        Files.copy(sourcePath, targetPath, StandardCopyOption.COPY_ATTRIBUTES);
                    }
                } catch (IOException exception) {
                    TetraTintMod.LOGGER.warn("Failed to migrate old config file {}", sourcePath,
                            exception);
                }
            });
            TetraTintMod.LOGGER.info("Migrated configuration from {} to {}", source, target);
        } catch (IOException exception) {
            TetraTintMod.LOGGER.warn("Failed to scan legacy config directory {}", source, exception);
        }
    }
}
