package com.weathered.common.compat;

import com.mojang.brigadier.arguments.ArgumentType;
import com.mojang.brigadier.arguments.DoubleArgumentType;
import com.mojang.brigadier.arguments.FloatArgumentType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.level.block.state.BlockBehaviour;

import java.lang.reflect.Field;
import java.lang.reflect.Method;

/**
 * Cross-version compatibility helpers spanning Minecraft 26.1.2 through 26.4 without
 * compile-time coupling to APIs changed in 26.4 (e.g., SoundType -> BlockSoundSets, SoundEvents fields).
 */
public final class WeatheredVersionCompat {
    private WeatheredVersionCompat() {
    }

    public static SoundEvent resolveSoundEvent(String path) {
        Identifier id = Identifier.withDefaultNamespace(path);
        SoundEvent reg = BuiltInRegistries.SOUND_EVENT.getValue(id);
        return reg != null ? reg : SoundEvent.createVariableRangeEvent(id);
    }

    public static SoundEvent resolveBlockStepSound(String path) {
        return resolveSoundEvent(path);
    }

    public static BlockBehaviour.Properties withBlockSound(BlockBehaviour.Properties props, String soundName) {
        try {
            Class<?> soundTypeCls = Class.forName("net.minecraft.world.level.block.SoundType");
            Field f = soundTypeCls.getField(soundName);
            Object soundType = f.get(null);
            Method m = BlockBehaviour.Properties.class.getMethod("sound", soundTypeCls);
            return (BlockBehaviour.Properties) m.invoke(props, soundType);
        } catch (Throwable ignored) {
        }

        try {
            Class<?> setsCls = Class.forName("net.minecraft.world.level.block.sounds.BlockSoundSets");
            String mapped = switch (soundName) {
                case "AMETHYST" -> "AMETHYST_BLOCK";
                default -> soundName;
            };
            Field f = setsCls.getField(mapped);
            Object soundSetKey = f.get(null);
            Method m = BlockBehaviour.Properties.class.getMethod("sound", ResourceKey.class);
            return (BlockBehaviour.Properties) m.invoke(props, soundSetKey);
        } catch (Throwable ignored) {
        }

        return props;
    }

    @SuppressWarnings("unchecked")
    public static ArgumentType<Float> floatArg(float min, float max) {
        try {
            Class<?> cls = Class.forName("net.minecraft.commands.arguments.FloatArgument");
            Method m = cls.getMethod("floatArg", float.class, float.class);
            return (ArgumentType<Float>) m.invoke(null, min, max);
        } catch (Throwable ignored) {
        }
        return FloatArgumentType.floatArg(min, max);
    }

    @SuppressWarnings("unchecked")
    public static ArgumentType<Double> doubleArg(double min, double max) {
        try {
            Class<?> cls = Class.forName("net.minecraft.commands.arguments.DoubleArgument");
            Method m = cls.getMethod("doubleArg", double.class, double.class);
            return (ArgumentType<Double>) m.invoke(null, min, max);
        } catch (Throwable ignored) {
        }
        return DoubleArgumentType.doubleArg(min, max);
    }
}
