package com.pureneko.sfmwv.client;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.client.event.ScreenEvent;
import net.neoforged.neoforge.common.NeoForge;

/** The panel has already painted its contents when Screen.render draws its widgets. */
abstract class EditorPanel extends Screen {
    EditorPanel(Component title) {
        super(title);
    }

    @Override
    public final void renderBackground(
            GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        NeoForge.EVENT_BUS.post(new ScreenEvent.BackgroundRendered(this, graphics));
    }

    @Override
    public final boolean isPauseScreen() {
        return false;
    }
}
