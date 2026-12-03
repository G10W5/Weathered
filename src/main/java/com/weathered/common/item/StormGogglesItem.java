package com.weathered.common.item;

import net.minecraft.core.component.DataComponents;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.equipment.Equippable;

/**
 * Protective brass-framed goggles wearable in the head slot (or Curios/Trinkets)
 * that prevent Sandstorm and Blizzard visibility penalties.
 */
public class StormGogglesItem extends Item {
    public StormGogglesItem(Properties properties) {
        super(properties
                .stacksTo(1)
                .component(DataComponents.EQUIPPABLE, Equippable.builder(EquipmentSlot.HEAD).setSwappable(true).build()));
    }
}
