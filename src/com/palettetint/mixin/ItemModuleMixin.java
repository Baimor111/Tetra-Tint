package com.palettetint.mixin;

import com.palettetint.duck.TintedModelData;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import se.mickelus.tetra.module.ItemModule;
import se.mickelus.tetra.module.model.IModuleModel;
import se.mickelus.tetra.module.model.GridTextureModelData;

/** Tags models returned by a module with the module key and slot so takeover rules can match them. */
@Mixin(value = ItemModule.class, remap = false)
public abstract class ItemModuleMixin {
    @Inject(method = "getModels", at = @At("RETURN"), remap = false)
    private void tetraTint$tagModuleModels(ItemStack stack,
            CallbackInfoReturnable<IModuleModel[]> cir) {
        IModuleModel[] models = cir.getReturnValue();
        if (models == null) {
            return;
        }
        ItemModule self = (ItemModule) (Object) this;
        String key = self.getKey();
        String slot = self.getSlot();
        for (IModuleModel model : models) {
            if (model instanceof GridTextureModelData textureModel) {
                TintedModelData data = (TintedModelData) (Object) textureModel;
                data.tt_setPartKey(key);
                data.tt_setSlot(slot);
            }
        }
    }
}
