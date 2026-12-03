package com.weathered.common.compat;

import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.phys.AABB;
import org.jetbrains.annotations.Nullable;

import java.lang.reflect.Field;
import java.lang.reflect.Method;

/**
 * Runtime compatibility bridge enabling a single compiled binary to run cleanly across
 * Minecraft 26.1.2, 26.2, and 26.3 without version-specific bytecode references.
 */
public final class CompatBridge {
    private static volatile boolean motionFieldResolved = false;
    private static Field motionSyncField;

    private static volatile boolean endermanResolved = false;
    @SuppressWarnings("rawtypes")
    private static Class endermanClass;
    private static Method endermanTeleportMethod;
    private static boolean teleportTakesFourArgs;

    private CompatBridge() {
    }

    /**
     * Marks an entity's motion as dirty for client sync across 26.1.2/26.2 ({@code hurtMarked})
     * and 26.3 ({@code needsSync}).
     */
    public static void markMotionChanged(Entity entity) {
        if (!motionFieldResolved) {
            motionFieldResolved = true;
            try {
                motionSyncField = Entity.class.getField("needsSync");
            } catch (NoSuchFieldException ignored) {
                try {
                    motionSyncField = Entity.class.getField("hurtMarked");
                } catch (NoSuchFieldException ignored2) {
                    motionSyncField = null;
                }
            }
        }
        if (motionSyncField != null) {
            try {
                motionSyncField.setBoolean(entity, true);
            } catch (IllegalAccessException ignored) {
            }
        }
    }

    /**
     * Energizes nearby Endermen during Ender Storms across 26.1.2/26.2 ({@code EnderMan#randomTeleport})
     * and 26.3 ({@code Enderman#teleport}).
     */
    @SuppressWarnings("unchecked")
    public static void exciteNearbyEndermen(ServerLevel level, BlockPos center, RandomSource random) {
        if (!endermanResolved) {
            endermanResolved = true;
            try {
                endermanClass = Class.forName("net.minecraft.world.entity.monster.Enderman");
            } catch (ClassNotFoundException ignored) {
                try {
                    endermanClass = Class.forName("net.minecraft.world.entity.monster.EnderMan");
                } catch (ClassNotFoundException ignored2) {
                    endermanClass = null;
                }
            }
            if (endermanClass != null) {
                try {
                    endermanTeleportMethod = endermanClass.getMethod("teleport", double.class, double.class, double.class);
                    teleportTakesFourArgs = false;
                } catch (NoSuchMethodException ignored) {
                    try {
                        endermanTeleportMethod = endermanClass.getMethod("randomTeleport", double.class, double.class, double.class, boolean.class);
                        teleportTakesFourArgs = true;
                    } catch (NoSuchMethodException ignored2) {
                        endermanTeleportMethod = null;
                    }
                }
            }
        }

        if (endermanClass == null || endermanTeleportMethod == null) {
            return;
        }

        AABB box = new AABB(center).inflate(28.0);
        for (Object obj : level.getEntitiesOfClass((Class<? extends Entity>) endermanClass, box)) {
            if (obj instanceof Entity enderman && random.nextFloat() < 0.35f) {
                double tx = enderman.getX() + (random.nextDouble() - 0.5) * 16.0;
                double ty = enderman.getY() + random.nextInt(7) - 3;
                double tz = enderman.getZ() + (random.nextDouble() - 0.5) * 16.0;
                try {
                    if (teleportTakesFourArgs) {
                        endermanTeleportMethod.invoke(enderman, tx, ty, tz, true);
                    } else {
                        endermanTeleportMethod.invoke(enderman, tx, ty, tz);
                    }
                } catch (Throwable ignored) {
                }
                level.sendParticles(ParticleTypes.PORTAL, enderman.getX(), enderman.getY() + 1.2, enderman.getZ(),
                        10, 0.4, 0.8, 0.4, 0.05);
            }
        }
    }

    @Nullable
    @SuppressWarnings("unchecked")
    public static <E extends BlockEntity, A extends BlockEntity> BlockEntityTicker<A> createTickerHelper(
            BlockEntityType<A> givenType,
            BlockEntityType<E> expectedType,
            BlockEntityTicker<? super E> ticker
    ) {
        return expectedType == givenType ? (BlockEntityTicker<A>) ticker : null;
    }
}
