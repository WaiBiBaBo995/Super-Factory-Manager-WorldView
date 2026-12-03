package com.pureneko.sfmwv.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.fluids.FluidStack;

final class FilterIcons {
    static Component draw(GuiGraphicsExtractor g, int x, int y, String type, String id) {
        var key = Identifier.parse(id);
        if (type.equals("sfm:item")) {
            var item = BuiltInRegistries.ITEM.getOptional(key);
            if (item.isPresent()) {
                var stack = new ItemStack(item.get());
                g.item(stack, x, y);
                return stack.getHoverName();
            }
        } else if (type.equals("sfm:fluid")) {
            var fluid = BuiltInRegistries.FLUID.getOptional(key);
            if (fluid.isPresent()) {
                var stack = new FluidStack(fluid.get(), 1000);
                var mc = Minecraft.getInstance();
                var state = fluid.get().defaultFluidState();
                var model = mc.getModelManager().getFluidStateModelSet().get(state);
                int tint =
                        model.fluidTintSource() == null
                                ? -1
                                : model.fluidTintSource()
                                        .colorInWorld(
                                                state,
                                                state.createLegacyBlock(),
                                                mc.level,
                                                mc.player.blockPosition());
                g.blitSprite(
                        RenderPipelines.GUI_TEXTURED,
                        model.stillMaterial().sprite(),
                        x,
                        y,
                        16,
                        16,
                        tint);
                return stack.getHoverName();
            }
        } else if (ModList.get().isLoaded("mekanism")
                && switch (type) {
                    case "sfm:chemical", "sfm:gas", "sfm:slurry", "sfm:pigment", "sfm:infusion" ->
                            true;
                    default -> false;
                }) {
            var name = ChemicalIcon.draw(g, x, y, type, key);
            if (name != null) return name;
        }
        g.item(new ItemStack(type.equals("sfm:redstone") ? Items.REDSTONE : Items.PAPER), x, y);
        return Component.literal(DisplayNames.type(type));
    }

    static void sprite(GuiGraphicsExtractor g, int x, int y, Identifier texture, int tint) {
        var sprite =
                Minecraft.getInstance()
                        .getAtlasManager()
                        .getAtlasOrThrow(TextureAtlas.LOCATION_BLOCKS)
                        .getSprite(texture);
        g.blitSprite(RenderPipelines.GUI_TEXTURED, sprite, x, y, 16, 16, tint);
    }

    // Only resolved on clients where Mekanism has registered its chemical registry.
    private static final class ChemicalIcon {
        @SuppressWarnings({"rawtypes", "unchecked"})
        static Component draw(GuiGraphicsExtractor g, int x, int y, String type, Identifier key) {
            ca.teamdman.sfm.common.resourcetype.ResourceType resource =
                    ca.teamdman.sfm.common.registry.registration.SFMResourceTypes.registry()
                            .get(Identifier.parse(type))
                            .map(net.minecraft.core.Holder::value)
                            .orElse(null);
            if (resource == null || !resource.registryKeyExists(key)) return null;
            Object chemical = resource.getItemFromRegistryKey(key);
            try {
                var icon = (Identifier) chemical.getClass().getMethod("getIcon").invoke(chemical);
                int tint =
                        ((Number) chemical.getClass().getMethod("getTint").invoke(chemical))
                                .intValue();
                sprite(g, x, y, icon, tint);
                return (Component)
                        chemical.getClass().getMethod("getTextComponent").invoke(chemical);
            } catch (ReflectiveOperationException e) {
                return Component.literal(key.toString());
            }
        }
    }
}
