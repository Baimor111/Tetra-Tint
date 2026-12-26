package com.tetratint;

import net.minecraftforge.fml.common.Mod;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

/** Tetra 调色改进：灰度图 + 颜色 + 调色规则动态生成模块化物品贴图。 */
@Mod(TetraTintMod.MODID)
public final class TetraTintMod {
    public static final String MODID = "tetra_tint";
    public static final Logger LOGGER = LogManager.getLogger("TetraTint");

    public TetraTintMod() {
        LOGGER.info("Tetra Tint loaded: palette-based modular item tinting enabled");
    }
}