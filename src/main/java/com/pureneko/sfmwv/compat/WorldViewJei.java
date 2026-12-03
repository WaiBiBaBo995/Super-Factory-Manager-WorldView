package com.pureneko.sfmwv.compat;

import com.pureneko.sfmwv.client.FilterScreen;

import mezz.jei.api.*;
import mezz.jei.api.gui.handlers.*;
import mezz.jei.api.ingredients.ITypedIngredient;
import mezz.jei.api.registration.IGuiHandlerRegistration;

import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.Rect2i;
import net.minecraft.resources.ResourceLocation;

import java.util.List;

@JeiPlugin
public final class WorldViewJei implements IModPlugin {
    @Override
    public ResourceLocation getPluginUid() {
        return new ResourceLocation("sfmwv", "filters");
    }

    private record Panel(
            Class<? extends Screen> screenClass,
            int guiLeft,
            int guiTop,
            int guiXSize,
            int guiYSize,
            int screenWidth,
            int screenHeight)
            implements IGuiProperties {
        public Class<? extends Screen> getScreenClass() {
            return screenClass;
        }

        public int getGuiLeft() {
            return guiLeft;
        }

        public int getGuiTop() {
            return guiTop;
        }

        public int getGuiXSize() {
            return guiXSize;
        }

        public int getGuiYSize() {
            return guiYSize;
        }

        public int getScreenWidth() {
            return screenWidth;
        }

        public int getScreenHeight() {
            return screenHeight;
        }
    }

    @Override
    public void registerGuiHandlers(IGuiHandlerRegistration reg) {
        reg.addGuiScreenHandler(
                FilterScreen.class,
                s ->
                        s.width <= 0 || s.height <= 0
                                ? null
                                : new Panel(
                                        FilterScreen.class,
                                        s.left(),
                                        s.top(),
                                        s.panelWidth(),
                                        s.panelHeight(),
                                        s.width,
                                        s.height));
        reg.addGhostIngredientHandler(
                FilterScreen.class,
                new IGhostIngredientHandler<FilterScreen>() {
                    @Override
                    public <I> List<Target<I>> getTargetsTyped(
                            FilterScreen screen, ITypedIngredient<I> ingredient, boolean start) {
                        if (!screen.accepts(ingredient.getIngredient())) return List.of();
                        return List.of(
                                new Target<I>() {
                                    @Override
                                    public Rect2i getArea() {
                                        return screen.dropArea();
                                    }

                                    @Override
                                    public void accept(I value) {
                                        screen.addGhost(value);
                                    }
                                });
                    }

                    @Override
                    public void onComplete() {}
                });
    }
}
