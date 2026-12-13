package com.ultracraft.weapon;

import java.util.function.Supplier;

import com.ultracraft.Ultracraft;

import net.minecraft.core.registries.Registries;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.neoforged.neoforge.registries.DeferredRegister;

/** Entités du mod. */
public final class ModEntities {
    public static final DeferredRegister<EntityType<?>> ENTITY_TYPES =
            DeferredRegister.create(Registries.ENTITY_TYPE, Ultracraft.MODID);

    /** Balle du revolver de V1. */
    public static final Supplier<EntityType<RevolverBullet>> REVOLVER_BULLET = ENTITY_TYPES.register(
            "revolver_bullet",
            () -> EntityType.Builder.<RevolverBullet>of(RevolverBullet::new, MobCategory.MISC)
                    .sized(0.2F, 0.2F)
                    .noSave()
                    .clientTrackingRange(8)
                    .updateInterval(1)
                    .build("revolver_bullet"));

    /** Pièce lancée par la variante Marksman du revolver. */
    public static final Supplier<EntityType<Coin>> COIN = ENTITY_TYPES.register(
            "coin",
            () -> EntityType.Builder.<Coin>of(Coin::new, MobCategory.MISC)
                    .sized(0.35F, 0.35F)
                    .noSave()
                    .clientTrackingRange(8)
                    .updateInterval(1)
                    .build("coin"));

    /** Roquette du lance-roquette de V1. */
    public static final Supplier<EntityType<Rocket>> ROCKET = ENTITY_TYPES.register(
            "rocket",
            () -> EntityType.Builder.<Rocket>of(Rocket::new, MobCategory.MISC)
                    .sized(0.4F, 0.4F)
                    .noSave()
                    .clientTrackingRange(8)
                    .updateInterval(1)
                    .build("rocket"));

    /** Boulet du lance-roquette vert (S.R.S.). */
    public static final Supplier<EntityType<Cannonball>> CANNONBALL = ENTITY_TYPES.register(
            "cannonball",
            () -> EntityType.Builder.<Cannonball>of(Cannonball::new, MobCategory.MISC)
                    .sized(0.5F, 0.5F)
                    .noSave()
                    .clientTrackingRange(8)
                    .updateInterval(1)
                    .build("cannonball"));

    /** Jet d'essence du lance-roquette rouge (Firestarter). */
    public static final Supplier<EntityType<Gasoline>> GASOLINE = ENTITY_TYPES.register(
            "gasoline",
            () -> EntityType.Builder.<Gasoline>of(Gasoline::new, MobCategory.MISC)
                    .sized(0.25F, 0.25F)
                    .noSave()
                    .clientTrackingRange(6)
                    .updateInterval(2)
                    .build("gasoline"));

    private ModEntities() {
    }
}
