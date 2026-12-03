package com.pureneko.sfmwv.client;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.client.gui.widget.ExtendedButton;

/** Container textures keep their pixel borders when panels grow to the screen size. */
final class UiTheme {
    static final int TEXT = 0xff404040;
    static final int MUTED = 0xff606060;
    static final int ERROR = 0xffa32020;
    private static final ResourceLocation MANAGER =
            new ResourceLocation("sfm", "textures/gui/container/manager.png");
    private static final ResourceLocation INVENTORY =
            new ResourceLocation("textures/gui/container/inventory.png");

    static void manager(GuiGraphics g, int x, int y, int width, int height) {
        panel(g, MANAGER, x, y, width, height);
    }

    static void container(GuiGraphics g, int x, int y, int width, int height) {
        panel(g, INVENTORY, x, y, width, height);
    }

    private static void panel(GuiGraphics g, ResourceLocation texture, int x, int y, int w, int h) {
        // Sample the blank upper margin so inventory slots never stretch into the panel.
        g.blit(texture, x + 4, y + 4, w - 8, h - 8, 5, 5, 1, 1, 256, 256);
        g.blit(texture, x + 4, y, w - 8, 4, 5, 0, 1, 4, 256, 256);
        g.blit(texture, x + 4, y + h - 4, w - 8, 4, 5, 162, 1, 4, 256, 256);
        g.blit(texture, x, y + 4, 4, h - 8, 0, 5, 4, 1, 256, 256);
        g.blit(texture, x + w - 4, y + 4, 4, h - 8, 172, 5, 4, 1, 256, 256);
        g.blit(texture, x, y, 0, 0, 4, 4);
        g.blit(texture, x + w - 4, y, 172, 0, 4, 4);
        g.blit(texture, x, y + h - 4, 0, 162, 4, 4);
        g.blit(texture, x + w - 4, y + h - 4, 172, 162, 4, 4);
    }

    static void inset(GuiGraphics g, int x, int y, int w, int h, int color) {
        g.fill(x, y, x + w, y + h, 0xff373737);
        g.fill(x + 1, y + 1, x + w, y + h, 0xffffffff);
        g.fill(x + 1, y + 1, x + w - 1, y + h - 1, color);
    }

    static void slot(GuiGraphics g, int x, int y) {
        g.blit(INVENTORY, x, y, 7, 83, 18, 18);
    }

    static Button button(int x, int y, int w, int h, Component text, Button.OnPress action) {
        return new PanelButton(x, y, w, h, text, action);
    }

    static void select(Button button) {
        select(button, true);
    }

    static void select(Button button, boolean selected) {
        ((PanelButton) button).selected = selected;
        button.active = !selected;
        button.setFGColor(0xffffffff);
    }

    private static final class PanelButton extends ExtendedButton {
        private boolean selected;

        PanelButton(int x, int y, int w, int h, Component text, OnPress action) {
            super(x, y, w, h, text, action);
        }

        @Override
        public void renderWidget(GuiGraphics g, int x, int y, float dt) {
            if (!selected) {
                super.renderWidget(g, x, y, dt);
                return;
            }
            g.blitNineSliced(
                    WIDGETS_LOCATION,
                    getX(),
                    getY(),
                    getWidth(),
                    getHeight(),
                    20,
                    4,
                    200,
                    20,
                    0,
                    46);
            g.renderOutline(getX(), getY(), getWidth(), getHeight(), 0xff373737);
            var font = net.minecraft.client.Minecraft.getInstance().font;
            var text =
                    net.minecraft.locale.Language.getInstance()
                            .getVisualOrder(font.ellipsize(getMessage(), getWidth() - 6));
            g.drawString(
                    font,
                    text,
                    getX() + (getWidth() - font.width(text)) / 2,
                    getY() + (getHeight() - 8) / 2,
                    0xffeeeeee,
                    true);
        }
    }
}
