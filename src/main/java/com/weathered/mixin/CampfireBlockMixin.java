package com.weathered.mixin;

import com.weathered.common.gameplay.ShelterDetector;
import com.weathered.common.weather.WeatherAccess;
import com.weathered.common.weather.WeatherSample;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.CampfireBlock;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * Tilts campfire smoke plumes with the local wind vector when exposed to weather.
 */
@Mixin(CampfireBlock.class)
public abstract class CampfireBlockMixin {
    @Redirect(
            method = "makeParticles",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/world/level/Level;addAlwaysVisibleParticle(Lnet/minecraft/core/particles/ParticleOptions;ZDDDDDD)V"
            )
    )
    private static void weathered$tiltCampfireSmoke(
            Level level,
            ParticleOptions particle,
            boolean overrideLimiter,
            double x, double y, double z,
            double xd, double yd, double zd
    ) {
        WeatherSample sample = WeatherAccess.sample(level, x, y, z);
        if (sample.windSpeed() > 0.15f && ShelterDetector.isExposedToSkyWeather(level, BlockPos.containing(x, y, z))) {
            xd += sample.windX() * 0.11;
            zd += sample.windZ() * 0.11;
        }
        level.addAlwaysVisibleParticle(particle, overrideLimiter, x, y, z, xd, yd, zd);
    }
}
