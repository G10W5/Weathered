package com.weathered.common.gameplay;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;

import java.lang.reflect.Method;

/**
 * Checks whether an entity is protected by Storm Goggles (head slot or optional Curios/Trinkets slot)
 * or a full helmet against sandstorm/blizzard visibility penalties and hail impact.
 */
public final class StormGogglesHelper {
    private static final Identifier STORM_GOGGLES_ID = Identifier.fromNamespaceAndPath("weathered", "storm_goggles");

    private StormGogglesHelper() {
    }

    public static boolean isStormGoggles(ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return false;
        }
        Identifier key = BuiltInRegistries.ITEM.getKey(stack.getItem());
        return STORM_GOGGLES_ID.equals(key);
    }

    public static boolean hasHelmetProtection(LivingEntity entity) {
        ItemStack head = entity.getItemBySlot(EquipmentSlot.HEAD);
        return !head.isEmpty() || hasCuriosOrTrinketsGoggles(entity);
    }

    public static boolean isWearingStormGoggles(LivingEntity entity) {
        ItemStack head = entity.getItemBySlot(EquipmentSlot.HEAD);
        if (isStormGoggles(head)) {
            return true;
        }
        return hasCuriosOrTrinketsGoggles(entity);
    }

    /**
     * Soft reflection integration for Curios (NeoForge) and Trinkets (Fabric) without hard dependencies.
     */
    private static boolean hasCuriosOrTrinketsGoggles(LivingEntity entity) {
        // Curios API soft check
        try {
            Class<?> curiosApi = Class.forName("top.theillusivec4.curios.api.CuriosApi");
            Method getInventory = curiosApi.getMethod("getCuriosInventory", LivingEntity.class);
            Object opt = getInventory.invoke(null, entity);
            if (opt instanceof java.util.Optional<?> optional && optional.isPresent()) {
                Object handler = optional.get();
                Method findFirst = handler.getClass().getMethod("findFirstCurio", java.util.function.Predicate.class);
                java.util.function.Predicate<ItemStack> pred = StormGogglesHelper::isStormGoggles;
                Object found = findFirst.invoke(handler, pred);
                if (found instanceof java.util.Optional<?> foundOpt && foundOpt.isPresent()) {
                    return true;
                }
            }
        } catch (Throwable ignored) {
        }

        // Trinkets API soft check
        try {
            Class<?> trinketsApi = Class.forName("dev.emi.trinkets.api.TrinketsApi");
            Method getComp = trinketsApi.getMethod("getTrinketComponent", LivingEntity.class);
            Object opt = getComp.invoke(null, entity);
            if (opt instanceof java.util.Optional<?> optional && optional.isPresent()) {
                Object comp = optional.get();
                Method isEquipped = comp.getClass().getMethod("isEquipped", java.util.function.Predicate.class);
                java.util.function.Predicate<ItemStack> pred = StormGogglesHelper::isStormGoggles;
                Object result = isEquipped.invoke(comp, pred);
                if (result instanceof Boolean b && b) {
                    return true;
                }
            }
        } catch (Throwable ignored) {
        }

        return false;
    }
}
