package com.palettetint;

import com.palettetint.command.TetraTintCommands;

import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

/** 调色改进：灰度图 + 颜色 + 调色规则动态生成物品贴图。 */
@Mod(TetraTintMod.MODID)
public final class TetraTintMod {
    public static final String MODID = "palette_tint";
    public static final String LEGACY_MODID = "tetra_tint";
    public static final Logger LOGGER = LogManager.getLogger("PaletteTint");

    public TetraTintMod() {
        MinecraftForge.EVENT_BUS.addListener(TetraTintCommands::register);
        LOGGER.info("Palette Tint loaded: palette-based item tinting enabled");
    }
}
