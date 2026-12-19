package com.ultracraft.client;

import com.ultracraft.boss.Astrevore;

import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;

/**
 * Souffle du vent pour le cavalier de l'Astrévore : muet à l'arrêt, il monte avec la vitesse (plus
 * fort et plus aigu en piqué). S'arrête tout seul quand on descend du dragon.
 */
public class DragonWindSound extends AbstractTickableSoundInstance {
    private final LocalPlayer player;

    public DragonWindSound(LocalPlayer player) {
        super(SoundEvents.ELYTRA_FLYING, SoundSource.PLAYERS, SoundInstance.createUnseededRandom());
        this.player = player;
        looping = true;
        delay = 0;
        volume = 0F;
        relative = true; // collé à l'oreille du cavalier
        x = 0;
        y = 0;
        z = 0;
    }

    @Override
    public boolean canStartSilent() {
        return true;
    }

    @Override
    public void tick() {
        if (player.isRemoved() || !(player.getVehicle() instanceof Astrevore dragon)) {
            stop();
            return;
        }
        double speed = dragon.onGround() ? 0 : dragon.getDeltaMovement().length();
        float wanted = (float) Mth.clamp((speed - 0.5) / 3.0, 0.0, 1.0);
        volume += (wanted - volume) * 0.15F;
        pitch = (float) Mth.clamp(0.6 + speed * 0.15, 0.6, 1.6);
    }
}
