package com.pureneko.sfmwv.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.client.extensions.common.IClientFluidTypeExtensions;
import net.neoforged.neoforge.fluids.FluidStack;

final class FilterIcons {
    static Component draw(GuiGraphics g, int x, int y, String type, String id) {
        var key = ResourceLocation.parse(id);
        if (type.equals("sfm:item")) {
            var item = BuiltInRegistries.ITEM.getOptional(key);
            if (item.isPresent()) {
                var stack = new ItemStack(item.get());
                g.renderItem(stack, x, y);
                return stack.getHoverName();
            }
        } else if (type.equals("sfm:fluid")) {
            var fluid = BuiltInRegistries.FLUID.getOptional(key);
            if (fluid.isPresent()) {
                var stack = new FluidStack(fluid.get(), 1000);
                var style = IClientFluidTypeExtensions.of(fluid.get());
                sprite(g, x, y, style.getStillTexture(stack), style.getTintColor(stack));
                return stack.getHoverName();
            }
        } else if (ModList.get().isLoaded("mekanism")
                && switch (type) {
                    case "sfm:chemical", "sfm:gas", "sfm:slurry", "sfm:pigment", "sfm:infusion" ->
                            true;
                    default -> false;
                }) {
            var name = ChemicalIcon.draw(g, x, y, key);
            if (name != null) return name;
        }
        g.renderItem(
                new ItemStack(type.equals("sfm:redstone") ? Items.REDSTONE : Items.PAPER), x, y);
        return Component.literal(DisplayNames.type(type));
    }

    static void sprite(GuiGraphics g, int x, int y, ResourceLocation texture, int tint) {
        var sprite =
                Minecraft.getInstance()
                        .getTextureAtlas(TextureAtlas.LOCATION_BLOCKS)
                        .apply(texture);
        g.blit(
                x,
                y,
                0,
                16,
                16,
                sprite,
                ((tint >> 16) & 255) / 255f,
                ((tint >> 8) & 255) / 255f,
                (tint & 255) / 255f,
                1);
    }

    // Only resolved on clients where Mekanism has registered its chemical registry.
    private static final class ChemicalIcon {
        static Component draw(GuiGraphics g, int x, int y, ResourceLocation key) {
            var value = mekanism.api.MekanismAPI.CHEMICAL_REGISTRY.getOptional(key);
            if (value.isEmpty()) return null;
            var chemical = value.get();
            sprite(g, x, y, chemical.getIcon(), chemical.getTint());
            return chemical.getTextComponent();
        }
    }
}
