package com.palettetint.api;

/**
 * Preferred public API entry point for 调色改进 / Palette Tint.
 *
 * <p>The current implementation delegates to the stable provider and registry methods formerly
 * exposed by {@link TetraTintAPI}. The Java package intentionally remains
 * {@code com.palettetint} in the 1.1.x line to avoid breaking binary compatibility.</p>
 */
public final class PaletteTintAPI extends TetraTintAPI {
    private PaletteTintAPI() {
    }
}
