package com.pureneko.sfmwv.client;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraftforge.client.event.ScreenEvent;
import net.minecraftforge.common.MinecraftForge;

/** The panel has already painted its contents when Screen.render draws its widgets. */
abstract class EditorPanel extends Screen {
    EditorPanel(Component title) {
        super(title);
    }

    @Override
    public final void renderBackground(GuiGraphics graphics) {
        MinecraftForge.EVENT_BUS.post(new ScreenEvent.BackgroundRendered(this, graphics));
    }

    @Override
    public final boolean mouseScrolled(double x, double y, double dy) {
        return mouseScrolled(x, y, 0, dy);
    }

    public boolean mouseScrolled(double x, double y, double dx, double dy) {
        return super.mouseScrolled(x, y, dy);
    }

    @Override
    public final boolean isPauseScreen() {
        return false;
    }
}
