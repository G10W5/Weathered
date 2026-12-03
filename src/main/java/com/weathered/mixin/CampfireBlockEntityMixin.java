package com.weathered.mixin;

import com.weathered.common.gameplay.ShelterDetector;
import com.weathered.common.weather.WeatherAccess;
import com.weathered.common.weather.WeatherSample;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.CampfireBlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * Tilts campfire smoke particles along the local wind vector when exposed to sky weather.
 */
@Mixin(CampfireBlockEntity.class)
public abstract class CampfireBlockEntityMixin {
    @Redirect(
            method = "particleTick",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/world/level/Level;addParticle(Lnet/minecraft/core/particles/ParticleOptions;DDDDDD)V"
            )
    )
    private static void weathered$tiltFoodSmokeWithWind(
            Level level,
            ParticleOptions particle,
            double x, double y, double z,
            double xd, double yd, double zd
    ) {
        WeatherSample sample = WeatherAccess.sample(level, x, y, z);
        if (sample.windSpeed() > 0.15f && ShelterDetector.isExposedToSkyWeather(level, BlockPos.containing(x, y, z))) {
            xd += sample.windX() * 0.085;
            zd += sample.windZ() * 0.085;
        }
        level.addParticle(particle, x, y, z, xd, yd, zd);
    }
}
