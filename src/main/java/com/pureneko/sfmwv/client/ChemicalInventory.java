package com.pureneko.sfmwv.client;

import ca.teamdman.sfm.common.resourcetype.ResourceType;

import net.minecraft.world.item.ItemStack;

import java.util.Set;

final class ChemicalInventory {
    @SuppressWarnings({"rawtypes", "unchecked"})
    static void collect(ItemStack stack, ResourceType resource, Set<String> options) {
        var capability =
                switch (resource.displayAsCode()) {
                    case "sfm:gas" -> mekanism.common.capabilities.Capabilities.GAS_HANDLER;
                    case "sfm:infusion" ->
                            mekanism.common.capabilities.Capabilities.INFUSION_HANDLER;
                    case "sfm:pigment" -> mekanism.common.capabilities.Capabilities.PIGMENT_HANDLER;
                    case "sfm:slurry" -> mekanism.common.capabilities.Capabilities.SLURRY_HANDLER;
                    default -> null;
                };
        if (capability == null) return;
        Object handler = stack.getCapability(capability).orElse(null);
        if (handler == null || !resource.matchesCapabilityHandler(handler)) return;
        for (int i = 0; i < resource.getSlots(handler); i++) {
            Object value = resource.getStackInSlot(handler, i);
            if (!resource.isEmpty(value))
                options.add(resource.getRegistryKeyForStack(value).toString());
        }
    }
}
