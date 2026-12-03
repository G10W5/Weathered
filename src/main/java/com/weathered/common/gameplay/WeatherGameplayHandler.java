package com.weathered.common.gameplay;

import com.weathered.common.compat.CompatBridge;
import com.weathered.common.config.WeatheredConfig;
import com.weathered.common.weather.ServerWeatherManager;
import com.weathered.common.weather.WeatherSample;
import com.weathered.common.weather.WeatherType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.ItemTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
import net.minecraft.world.entity.vehicle.boat.AbstractBoat;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.LayeredCauldronBlock;
import net.minecraft.world.level.block.SnowLayerBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Applies non-griefing dimensional weather gameplay effects and local wind physics on the server.
 */
public final class WeatherGameplayHandler {
    private static final Map<ResourceKey<Level>, Map<BlockPos, Long>> TEMP_SLUSH_EXPIRY = new ConcurrentHashMap<>();
    private static final int MAX_SLUSH_TRACKED_PER_DIM = 256;

    private WeatherGameplayHandler() {
    }

    public static void tickLevel(ServerLevel level) {
        WeatheredConfig config = WeatheredConfig.get();
        tickTemporarySlush(level);
        if (!config.hazardsActive() || level.players().isEmpty()) {
            return;
        }

        long gameTime = level.getGameTime();
        RandomSource random = level.getRandom();

        for (ServerPlayer player : level.players()) {
            WeatherSample sample = ServerWeatherManager.sampleAt(level, player.getX(), player.getY(), player.getZ());
            if (sample.type() != WeatherType.CLEAR && sample.intensity() > 0.08f) {
                applyPlayerWeather(level, player, sample, gameTime, random, config);
            }
            applyWindPhysicsToNearbyEntities(level, player, sample, gameTime, config);
        }
    }

    private static void applyPlayerWeather(
            ServerLevel level,
            ServerPlayer player,
            WeatherSample sample,
            long gameTime,
            RandomSource random,
            WeatheredConfig config
    ) {
        BlockPos pos = player.blockPosition();
        boolean exposed = ShelterDetector.isExposedToSkyWeather(level, pos);

        switch (sample.type()) {
            case DRIZZLE -> {
                if (gameTime % 25 == 0) {
                    boostNearbyCrops(level, pos, random);
                }
            }
            case DOWNPOUR -> {
                if (gameTime % 20 == 0) {
                    fillNearbyCauldrons(level, pos, random);
                    emitCampfireSteam(level, pos);
                }
            }
            case HAILSTORM -> {
                if (config.hailDamage && exposed && !player.isCreative() && !player.isSpectator()
                        && gameTime % 65 == 0 && !StormGogglesHelper.hasHelmetProtection(player)) {
                    player.hurtServer(level, level.damageSources().freeze(), 1.0f);
                    double kx = sample.windX() * 0.14;
                    double kz = sample.windZ() * 0.14;
                    player.push(kx, 0.04, kz);
                    markMotionChanged(player);
                }
                if (config.hailSlushLayers && gameTime % 18 == 0 && sample.intensity() > 0.45f) {
                    tryPlaceTemporarySlush(level, pos, random, gameTime);
                }
            }
            case SANDSTORM -> {
                if (config.sandstormWindPush && exposed && !player.isSpectator() && !player.getAbilities().flying) {
                    applyWindPush(player, sample, 0.018 * sample.intensity());
                }
            }
            case BLIZZARD -> {
                if (config.blizzardFreezing && exposed && !player.isCreative() && !player.isSpectator()
                        && gameTime % 4 == 0 && !hasWarmthProtection(level, player, pos)) {
                    int nextFreeze = Math.min(player.getTicksRequiredToFreeze() + 40, player.getTicksFrozen() + 5);
                    player.setTicksFrozen(nextFreeze);
                }
            }
            case PYROCLASTIC_SQUALL -> {
                if (config.pyroclasticIgnition && exposed && !player.isCreative() && !player.isSpectator()
                        && !player.fireImmune() && !player.hasEffect(MobEffects.FIRE_RESISTANCE)
                        && gameTime % 45 == 0 && sample.intensity() > 0.45f && random.nextFloat() < 0.42f) {
                    player.igniteForSeconds(2.0f);
                }
            }
            case SOUL_GALE -> {
                if (config.soulGalePush && exposed && !player.isSpectator() && !player.getAbilities().flying) {
                    applyWindPush(player, sample, 0.020 * sample.intensity());
                }
                if (gameTime % 15 == 0) {
                    emitSoulFlameWispsAroundFires(level, pos, random);
                }
            }
            case ABYSSAL_UPWELLING -> {
                if (config.abyssalThermalLift && player.isFallFlying() && isOverVoid(level, pos)) {
                    Vec3 v = player.getDeltaMovement();
                    double lift = 0.055 * sample.intensity();
                    double newY = Math.min(0.45, v.y + lift);
                    player.setDeltaMovement(v.x, newY, v.z);
                    markMotionChanged(player);
                }
            }
            case VOID_UPDRAFT -> {
                if (config.voidGravityShear && exposed && gameTime % 40 == 0) {
                    player.addEffect(new MobEffectInstance(MobEffects.JUMP_BOOST, 65, 0, true, false, false));
                    if (player.getDeltaMovement().y < -0.35 && isOverVoid(level, pos)) {
                        Vec3 v = player.getDeltaMovement();
                        player.setDeltaMovement(v.x, v.y * 0.85, v.z);
                        markMotionChanged(player);
                    }
                }
            }
            case ENDER_STORM -> {
                if (gameTime % 35 == 0) {
                    exciteNearbyEndermen(level, pos, random);
                }
            }
            case COSMIC_AURORA -> {
                if (gameTime % 40 == 0) {
                    player.addEffect(new MobEffectInstance(MobEffects.NIGHT_VISION, 240, 0, true, false, false));
                    attractNearbyXpOrbs(level, player);
                }
            }
            default -> {
            }
        }

        // Universal Elytra wind physics across any windy weather
        if (config.elytraWindPhysics && player.isFallFlying() && sample.windSpeed() > 0.35f) {
            Vec3 look = player.getLookAngle();
            double horizLen = Math.hypot(look.x, look.z);
            if (horizLen > 1.0e-3) {
                double lx = look.x / horizLen;
                double lz = look.z / horizLen;
                double alignment = (lx * sample.windX() + lz * sample.windZ()) / Math.max(0.01, sample.windSpeed());
                double force = alignment * sample.windSpeed() * 0.022;
                Vec3 v = player.getDeltaMovement();
                player.setDeltaMovement(v.x + lx * force, v.y, v.z + lz * force);
                markMotionChanged(player);
            }
        }
    }

    private static void applyWindPhysicsToNearbyEntities(
            ServerLevel level,
            ServerPlayer anchor,
            WeatherSample sample,
            long gameTime,
            WeatheredConfig config
    ) {
        if (sample.windSpeed() < 0.30f) {
            return;
        }
        AABB box = anchor.getBoundingBox().inflate(32.0);
        if (config.boatWindPhysics) {
            for (AbstractBoat boat : level.getEntitiesOfClass(AbstractBoat.class, box)) {
                if (boat.isInWater() && ShelterDetector.isExposedToSkyWeather(level, boat.blockPosition())) {
                    Vec3 forward = boat.getForward();
                    double alignment = (forward.x * sample.windX() + forward.z * sample.windZ()) / Math.max(0.01, sample.windSpeed());
                    double boost = 0.010 * sample.windSpeed() * alignment;
                    Vec3 v = boat.getDeltaMovement();
                    boat.setDeltaMovement(v.x + forward.x * boost, v.y, v.z + forward.z * boost);
                }
            }
        }
        if (config.arrowWindDeflection && gameTime % 2 == 0) {
            for (AbstractArrow arrow : level.getEntitiesOfClass(AbstractArrow.class, box)) {
                if (!arrow.isNoGravity() && arrow.tickCount > 0 && arrow.tickCount < 160) {
                    Vec3 v = arrow.getDeltaMovement();
                    if (v.lengthSqr() > 0.04 && ShelterDetector.isExposedToSkyWeather(level, arrow.blockPosition())) {
                        arrow.setDeltaMovement(v.x + sample.windX() * 0.008, v.y, v.z + sample.windZ() * 0.008);
                    }
                }
            }
        }
    }

    private static void applyWindPush(ServerPlayer player, WeatherSample sample, double scale) {
        if (player.isShiftKeyDown()) {
            scale *= 0.35;
        }
        Vec3 v = player.getDeltaMovement();
        player.setDeltaMovement(v.x + sample.windX() * scale, v.y, v.z + sample.windZ() * scale);
        markMotionChanged(player);
    }

    private static void markMotionChanged(ServerPlayer player) {
        CompatBridge.markMotionChanged(player);
    }

    private static boolean hasWarmthProtection(ServerLevel level, LivingEntity entity, BlockPos pos) {
        // Leather / freeze-immune armor check
        for (EquipmentSlot slot : new EquipmentSlot[]{EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET}) {
            ItemStack stack = entity.getItemBySlot(slot);
            if (!stack.isEmpty() && stack.is(ItemTags.FREEZE_IMMUNE_WEARABLES)) {
                return true;
            }
        }
        // Nearby heat source check (campfires, torches, lanterns, lava, furnaces)
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        for (int dx = -5; dx <= 5; dx++) {
            for (int dy = -2; dy <= 3; dy++) {
                for (int dz = -5; dz <= 5; dz++) {
                    cursor.set(pos.getX() + dx, pos.getY() + dy, pos.getZ() + dz);
                    BlockState state = level.getBlockState(cursor);
                    if (state.is(Blocks.CAMPFIRE) || state.is(Blocks.SOUL_CAMPFIRE)) {
                        if (state.getValue(CampfireBlock.LIT)) return true;
                    } else if (state.is(Blocks.TORCH) || state.is(Blocks.WALL_TORCH)
                            || state.is(Blocks.LANTERN) || state.is(Blocks.LAVA)
                            || state.is(Blocks.MAGMA_BLOCK) || state.is(Blocks.FIRE)) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    private static void boostNearbyCrops(ServerLevel level, BlockPos center, RandomSource random) {
        for (int i = 0; i < 4; i++) {
            BlockPos target = center.offset(random.nextInt(17) - 8, random.nextInt(5) - 2, random.nextInt(17) - 8);
            BlockState state = level.getBlockState(target);
            if (state.getBlock() instanceof CropBlock crop && !crop.isMaxAge(state) && level.canSeeSky(target.above())) {
                crop.growCrops(level, target, state);
            }
        }
    }

    private static void fillNearbyCauldrons(ServerLevel level, BlockPos center, RandomSource random) {
        for (int i = 0; i < 6; i++) {
            BlockPos target = center.offset(random.nextInt(17) - 8, random.nextInt(5) - 2, random.nextInt(17) - 8);
            if (!level.canSeeSky(target.above())) {
                continue;
            }
            BlockState state = level.getBlockState(target);
            if (state.is(Blocks.CAULDRON)) {
                level.setBlockAndUpdate(target, Blocks.WATER_CAULDRON.defaultBlockState());
            } else if (state.is(Blocks.WATER_CAULDRON)) {
                int lvl = state.getValue(LayeredCauldronBlock.LEVEL);
                if (lvl < LayeredCauldronBlock.MAX_FILL_LEVEL) {
                    level.setBlockAndUpdate(target, state.setValue(LayeredCauldronBlock.LEVEL, lvl + 1));
                }
            }
        }
    }

    private static void emitCampfireSteam(ServerLevel level, BlockPos center) {
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        for (int dx = -8; dx <= 8; dx++) {
            for (int dy = -3; dy <= 3; dy++) {
                for (int dz = -8; dz <= 8; dz++) {
                    cursor.set(center.getX() + dx, center.getY() + dy, center.getZ() + dz);
                    BlockState state = level.getBlockState(cursor);
                    if ((state.is(Blocks.CAMPFIRE) || state.is(Blocks.SOUL_CAMPFIRE))
                            && state.getValue(CampfireBlock.LIT) && level.canSeeSky(cursor.above())) {
                        level.sendParticles(ParticleTypes.CLOUD, cursor.getX() + 0.5, cursor.getY() + 0.85, cursor.getZ() + 0.5,
                                2, 0.25, 0.25, 0.25, 0.02);
                    }
                }
            }
        }
    }

    private static void emitSoulFlameWispsAroundFires(ServerLevel level, BlockPos center, RandomSource random) {
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        for (int i = 0; i < 10; i++) {
            cursor.set(center.getX() + random.nextInt(13) - 6, center.getY() + random.nextInt(5) - 2, center.getZ() + random.nextInt(13) - 6);
            BlockState state = level.getBlockState(cursor);
            if (state.is(Blocks.TORCH) || state.is(Blocks.WALL_TORCH) || state.is(Blocks.FIRE) || state.is(Blocks.CAMPFIRE)) {
                level.sendParticles(ParticleTypes.SOUL_FIRE_FLAME, cursor.getX() + 0.5, cursor.getY() + 0.7, cursor.getZ() + 0.5,
                        2, 0.15, 0.15, 0.15, 0.02);
            }
        }
    }

    private static void tryPlaceTemporarySlush(ServerLevel level, BlockPos center, RandomSource random, long gameTime) {
        Map<BlockPos, Long> tracked = TEMP_SLUSH_EXPIRY.computeIfAbsent(level.dimension(), k -> new LinkedHashMap<>());
        if (tracked.size() >= MAX_SLUSH_TRACKED_PER_DIM) {
            return;
        }
        int x = center.getX() + random.nextInt(25) - 12;
        int z = center.getZ() + random.nextInt(25) - 12;
        BlockPos top = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING, new BlockPos(x, center.getY(), z));
        BlockState existing = level.getBlockState(top);
        BlockState below = level.getBlockState(top.below());
        if (existing.isAir() && (below.is(Blocks.GRASS_BLOCK) || below.is(Blocks.DIRT) || below.is(Blocks.STONE)
                || below.is(Blocks.COBBLESTONE) || below.is(Blocks.GRAVEL))
                && Blocks.SNOW.defaultBlockState().canSurvive(level, top)) {
            level.setBlockAndUpdate(top, Blocks.SNOW.defaultBlockState().setValue(SnowLayerBlock.LAYERS, 1));
            tracked.put(top.immutable(), gameTime + 240); // melts in ~12 seconds
        }
    }

    private static void tickTemporarySlush(ServerLevel level) {
        Map<BlockPos, Long> tracked = TEMP_SLUSH_EXPIRY.get(level.dimension());
        if (tracked == null || tracked.isEmpty()) {
            return;
        }
        long now = level.getGameTime();
        Iterator<Map.Entry<BlockPos, Long>> it = tracked.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<BlockPos, Long> entry = it.next();
            if (now >= entry.getValue()) {
                BlockPos pos = entry.getKey();
                if (level.isLoaded(pos)) {
                    BlockState state = level.getBlockState(pos);
                    if (state.is(Blocks.SNOW) && state.getValue(SnowLayerBlock.LAYERS) == 1) {
                        level.removeBlock(pos, false);
                    }
                }
                it.remove();
            }
        }
    }

    private static boolean isOverVoid(ServerLevel level, BlockPos pos) {
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        int minY = level.getMinY();
        for (int dy = 1; dy <= 16; dy++) {
            int y = pos.getY() - dy;
            if (y < minY) {
                return true;
            }
            cursor.set(pos.getX(), y, pos.getZ());
            if (!level.getBlockState(cursor).isAir()) {
                return false;
            }
        }
        return true;
    }

    private static void exciteNearbyEndermen(ServerLevel level, BlockPos center, RandomSource random) {
        CompatBridge.exciteNearbyEndermen(level, center, random);
    }

    private static void attractNearbyXpOrbs(ServerLevel level, ServerPlayer player) {
        AABB box = player.getBoundingBox().inflate(12.0);
        for (ExperienceOrb orb : level.getEntitiesOfClass(ExperienceOrb.class, box)) {
            Vec3 delta = player.position().add(0, 0.6, 0).subtract(orb.position());
            double dist = delta.length();
            if (dist > 0.5 && dist < 12.0) {
                orb.setDeltaMovement(orb.getDeltaMovement().add(delta.normalize().scale(0.14)));
            }
        }
    }
}
