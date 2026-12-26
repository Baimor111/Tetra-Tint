package com.tetratint;

import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.tetratint.config.TakeoverConfig;
import com.tetratint.render.DynamicTextureCache;
import com.tetratint.render.PaletteRuleManager;
import com.tetratint.render.TemplateResolver;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimpleJsonResourceReloadListener;
import net.minecraft.util.profiling.ProfilerFiller;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.TextureStitchEvent;
import net.minecraftforge.event.AddReloadListenerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.Map;

/** Client-side reload hooks: config/template/rule reload and dynamic texture cache clearing. */
@Mod.EventBusSubscriber(modid = TetraTintMod.MODID, value = Dist.CLIENT)
public final class TetraTintClient {
    private static final Gson GSON = new Gson();

    private TetraTintClient() {
    }

    @SubscribeEvent
    public static void onAddReloadListener(AddReloadListenerEvent event) {
        event.addListener(new RuleReloadListener());
    }

    @SubscribeEvent
    public static void onTextureStitch(TextureStitchEvent.Post event) {
        TemplateResolver.clear();
        DynamicTextureCache.clear();
        TakeoverConfig.reload();
        PaletteRuleManager.get().reloadConfigRules();
    }

    /** Loads data/<namespace>/tetra_tint/rules/*.json from data packs. */
    private static final class RuleReloadListener extends SimpleJsonResourceReloadListener {
        RuleReloadListener() {
            super(GSON, "tetra_tint/rules");
        }

        @Override
        protected void m_5787_(Map<ResourceLocation, JsonElement> object,
                ResourceManager resourceManager, ProfilerFiller profiler) {
            PaletteRuleManager.get().applyDataPackRules(object);
        }
    }
}