package com.pureneko.sfmwv.client;

import mezz.jei.api.*;
import mezz.jei.api.ingredients.IIngredientType;
import mezz.jei.api.runtime.IJeiRuntime;

import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.*;
import net.neoforged.fml.ModList;

import java.util.List;

@JeiPlugin
public final class FilterJeiTest implements IModPlugin {
    private static IJeiRuntime runtime;

    @Override
    public Identifier getPluginUid() {
        return Identifier.fromNamespaceAndPath("sfmwv", "test");
    }

    @Override
    public void onRuntimeAvailable(IJeiRuntime r) {
        runtime = r;
    }

    private static int phase;
    private static FilterScreen resourceScreen;

    static boolean exercise(EditorScreen editor, FilterScreen item, long tank) {
        var mc = Minecraft.getInstance();
        List<String> types = editor.scene.blocks().get(tank).types().get("top");
        if (phase == 0) {
            drop(item, new ItemStack(Items.COPPER_INGOT));
            resourceScreen = new FilterScreen(editor, tank, "top", types, "sfm:fluid");
            mc.setScreen(resourceScreen);
            phase = 1;
            return false;
        }
        if (!resourceScreen.showsPanel()) return false;
        if (phase == 1) {
            int x = resourceScreen.left() + (resourceScreen.panelWidth() - 162) / 2 + 21;
            int y = resourceScreen.top() + resourceScreen.panelHeight() - 72;
            resourceScreen.mouseClicked(x, y, 0);
            if (!editor.design
                    .get(editor.currentLabel(), tank, "top", "sfm:fluid")
                    .input()
                    .ids()
                    .contains("minecraft:water")) throw new AssertionError("water bucket contents");
            drop(
                    resourceScreen,
                    new net.neoforged.neoforge.fluids.FluidStack(
                            net.minecraft.world.level.material.Fluids.LAVA, 1000));
            if (!editor.design
                    .get(editor.currentLabel(), tank, "top", "sfm:fluid")
                    .input()
                    .ids()
                    .contains("minecraft:lava")) throw new AssertionError("JEI lava");
            if (ModList.get().isLoaded("mekanism")) {
                if (!types.contains("sfm:chemical"))
                    throw new AssertionError("SFM chemical capability");
                resourceScreen = new FilterScreen(editor, tank, "top", types, "sfm:chemical");
                mc.setScreen(resourceScreen);
                phase = 2;
                return false;
            }
            phase = 3;
        }
        if (phase == 2) {
            boolean found = false;
            for (var kind : runtime.getIngredientManager().getRegisteredIngredientTypes())
                if (dropExample(resourceScreen, kind)) {
                    found = true;
                    break;
                }
            if (!found
                    || editor.design
                            .get(editor.currentLabel(), tank, "top", "sfm:chemical")
                            .input()
                            .ids()
                            .isEmpty()) throw new AssertionError("Mekanism ghost");
            phase = 3;
        }
        return true;
    }

    private static <T> boolean dropExample(FilterScreen screen, IIngredientType<T> kind) {
        for (T value : runtime.getIngredientManager().getAllIngredients(kind))
            if (screen.accepts(value)) {
                drop(screen, value);
                return true;
            }
        return false;
    }

    private static <T> void drop(FilterScreen screen, T ingredient) {
        var helper = runtime.getScreenHelper();
        if (helper.getGuiProperties(screen).isEmpty())
            throw new AssertionError("JEI overlay bounds");
        var typed = runtime.getIngredientManager().createTypedIngredient(ingredient).orElseThrow();
        for (var handler : helper.getGhostIngredientHandlers(screen)) {
            var targets = handler.getTargetsTyped(screen, typed, true);
            if (!targets.isEmpty()) {
                targets.getFirst().accept(ingredient);
                handler.onComplete();
                return;
            }
        }
        throw new AssertionError("No JEI ghost target for " + ingredient);
    }
}
