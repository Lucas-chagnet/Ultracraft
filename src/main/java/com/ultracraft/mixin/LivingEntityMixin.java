package com.ultracraft.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import com.ultracraft.flight.WingsFlight;

import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

/**
 * Le joueur qui plane avec les ailes d'Astrévore vole avec la physique du dragon au lieu de celle des
 * élytres (voir {@link WingsFlight}). Rien ne change pour toutes les autres créatures.
 */
@Mixin(LivingEntity.class)
public abstract class LivingEntityMixin {
    @Inject(method = "travel", at = @At("HEAD"), cancellable = true)
    private void ultracraft$wingsFlight(Vec3 input, CallbackInfo ci) {
        if (WingsFlight.travel((LivingEntity) (Object) this)) {
            ci.cancel();
        }
    }
}
