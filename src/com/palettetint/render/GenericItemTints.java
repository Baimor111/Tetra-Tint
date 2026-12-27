package com.palettetint.render;

import com.palettetint.TetraTintMod;

import net.minecraft.client.Minecraft;
import net.minecraft.client.color.item.ItemColors;
import net.minecraft.client.renderer.entity.ItemRenderer;
import net.minecraft.world.item.ItemStack;

import javax.annotation.Nullable;
import java.lang.reflect.Field;

/**
 * Reads vanilla {@link ItemColors} for ordinary item quads.
 *
 * <p>The production SRG Minecraft class does not expose a named getter used by this project's
 * lightweight classpath, so the singleton is located by field type once.</p>
 */
final class GenericItemTints {
    private static volatile boolean lookedUp;
    @Nullable
    private static volatile ItemColors itemColors;

    private GenericItemTints() {
    }

    /**
     * Returns an effective RGB tint for a quad tint index.
     *
     * @return RGB color, including black; {@code null} when the quad has no tint index, no
     * ItemColor provider, or the provider only returns the default white/no-color value.
     */
    @Nullable
    static Integer getQuadTint(ItemStack stack, int tintIndex) {
        if (stack == null || stack.m_41619_() || tintIndex < 0) {
            return null;
        }
        ItemColors colors = itemColors();
        if (colors == null) {
            return null;
        }
        try {
            int argb = colors.m_92676_(stack, tintIndex);
            int rgb = argb & 0xFFFFFF;
            if ((argb >>> 24) == 0 || rgb == 0xFFFFFF) {
                return null;
            }
            return rgb;
        } catch (RuntimeException exception) {
            TetraTintMod.LOGGER.warn("Failed to query vanilla item tint for {}", stack.m_41720_(),
                    exception);
            return null;
        }
    }

    static String describe(ItemStack stack, int tintIndex) {
        if (stack == null || stack.m_41619_()) {
            return "stack=empty";
        }
        if (tintIndex < 0) {
            return "tintIndex=" + tintIndex + " (quad has no tint index)";
        }
        ItemColors colors = itemColors();
        if (colors == null) {
            return "tintIndex=" + tintIndex + ", ItemColors=null";
        }
        try {
            int argb = colors.m_92676_(stack, tintIndex);
            int rgb = argb & 0xFFFFFF;
            String reason;
            if ((argb >>> 24) == 0) {
                reason = "transparent alpha";
            } else if (rgb == 0xFFFFFF) {
                reason = "default white";
            } else {
                reason = "usable";
            }
            return "tintIndex=" + tintIndex + ", argb=0x" + Integer.toHexString(argb)
                    + ", rgb=#" + String.format("%06X", rgb) + ", " + reason;
        } catch (RuntimeException exception) {
            return "tintIndex=" + tintIndex + ", query failed: " + exception;
        }
    }

    @Nullable
    private static ItemColors itemColors() {
        if (!lookedUp) {
            synchronized (GenericItemTints.class) {
                if (!lookedUp) {
                    itemColors = findItemColors();
                    lookedUp = true;
                }
            }
        }
        return itemColors;
    }

    @Nullable
    private static ItemColors findItemColors() {
        Minecraft minecraft = Minecraft.m_91087_();

        // 1.20.1 stores ItemColors on ItemRenderer; keep a Minecraft-field scan as a fallback.
        ItemRenderer itemRenderer = minecraft.m_91291_();
        if (itemRenderer != null) {
            ItemColors colors = findFieldValue(itemRenderer, ItemColors.class);
            if (colors != null) {
                return colors;
            }
        }

        ItemColors fallback = findFieldValue(minecraft, ItemColors.class);
        if (fallback != null) {
            return fallback;
        }

        TetraTintMod.LOGGER.warn("Failed to locate ItemColors on ItemRenderer or Minecraft");
        return null;
    }

    @Nullable
    private static <T> T findFieldValue(Object owner, Class<T> fieldType) {
        if (owner == null) {
            return null;
        }
        try {
            for (Field field : owner.getClass().getDeclaredFields()) {
                if (fieldType.isAssignableFrom(field.getType())) {
                    field.setAccessible(true);
                    Object value = field.get(owner);
                    if (fieldType.isInstance(value)) {
                        return fieldType.cast(value);
                    }
                }
            }
        } catch (ReflectiveOperationException | RuntimeException exception) {
            TetraTintMod.LOGGER.warn("Failed to read {} field from {}",
                    fieldType.getSimpleName(), owner.getClass().getName(), exception);
        }
        return null;
    }
}
