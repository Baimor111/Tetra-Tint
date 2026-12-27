package com.palettetint;

import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.palettetint.api.TetraTintAPI;
import com.palettetint.config.ItemRuleAssignments;
import com.palettetint.config.TakeoverConfig;
import com.palettetint.render.DynamicTextureCache;
import com.palettetint.render.PaletteRuleManager;
import com.palettetint.render.TemplateResolver;
import com.palettetint.render.template.TemplateProcessingManager;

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
        TetraTintAPI.setClientRefreshHook(() -> {
            TemplateResolver.clear();
            DynamicTextureCache.clear();
        });
    }

    @SubscribeEvent
    public static void onAddReloadListener(AddReloadListenerEvent event) {
        event.addListener(new RuleReloadListener("palette_tint/rules", false));
        event.addListener(new RuleReloadListener("tetra_tint/rules", true));
    }

    @SubscribeEvent
    public static void onTextureStitch(TextureStitchEvent.Post event) {
        TemplateResolver.clear();
        DynamicTextureCache.clear();
        TakeoverConfig.reload();
        ItemRuleAssignments.reload();
        TemplateProcessingManager.reload();
        PaletteRuleManager.get().reloadConfigRules();
    }

    /** Loads palette rules from the current or legacy data-pack directory. */
    private static final class RuleReloadListener extends SimpleJsonResourceReloadListener {
        private final boolean legacy;

        RuleReloadListener(String directory, boolean legacy) {
            super(GSON, directory);
            this.legacy = legacy;
        }

        @Override
        protected void m_5787_(Map<ResourceLocation, JsonElement> object,
                ResourceManager resourceManager, ProfilerFiller profiler) {
            if (legacy) {
                PaletteRuleManager.get().applyLegacyDataPackRules(object);
            } else {
                PaletteRuleManager.get().applyDataPackRules(object);
            }
        }
    }
}