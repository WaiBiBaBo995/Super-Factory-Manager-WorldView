package com.pureneko.sfmwv.client;

import mezz.jei.api.*;
import mezz.jei.api.ingredients.IIngredientType;
import mezz.jei.api.runtime.IJeiRuntime;

import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.*;
import net.neoforged.fml.ModList;

import java.util.List;

@JeiPlugin
public final class FilterJeiTest implements IModPlugin {
    private static IJeiRuntime runtime;

    @Override
    public ResourceLocation getPluginUid() {
        return ResourceLocation.fromNamespaceAndPath("sfmwv", "test");
    }

    @Override
    public void onRuntimeAvailable(IJeiRuntime r) {
        runtime = r;
    }

    static void exercise(EditorScreen editor, FilterScreen item, long tank) {
        drop(item, new ItemStack(Items.COPPER_INGOT));
        var mc = Minecraft.getInstance();
        List<String> types = editor.scene.blocks().get(tank).types().get("top");
        var fluid = new FilterScreen(editor, tank, "top", types, "sfm:fluid");
        mc.setScreen(fluid);
        int x = fluid.left() + (fluid.panelWidth() - 162) / 2 + 21,
                y = fluid.top() + fluid.panelHeight() - 72;
        fluid.mouseClicked(x, y, 0);
        if (!editor.design
                .get(editor.currentLabel(), tank, "top", "sfm:fluid")
                .input()
                .ids()
                .contains("minecraft:water")) throw new AssertionError("water bucket contents");
        drop(
                fluid,
                new net.neoforged.neoforge.fluids.FluidStack(
                        net.minecraft.world.level.material.Fluids.LAVA, 1000));
        if (!editor.design
                .get(editor.currentLabel(), tank, "top", "sfm:fluid")
                .input()
                .ids()
                .contains("minecraft:lava")) throw new AssertionError("JEI lava");
        if (ModList.get().isLoaded("mekanism")) {
            var chemical = new FilterScreen(editor, tank, "top", types, "sfm:chemical");
            mc.setScreen(chemical);
            if (!types.contains("sfm:chemical"))
                throw new AssertionError("SFM chemical capability");
            boolean found = false;
            for (var kind : runtime.getIngredientManager().getRegisteredIngredientTypes())
                if (dropExample(chemical, kind)) {
                    found = true;
                    break;
                }
            if (!found
                    || editor.design
                            .get(editor.currentLabel(), tank, "top", "sfm:chemical")
                            .input()
                            .ids()
                            .isEmpty()) throw new AssertionError("Mekanism ghost");
        }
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
