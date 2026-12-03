package com.pureneko.sfmwv.client;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

/** Container textures keep their pixel borders when panels grow to the screen size. */
final class UiTheme {
    static final int TEXT = 0xff404040;
    static final int MUTED = 0xff606060;
    static final int ERROR = 0xffa32020;
    private static final Identifier MANAGER =
            Identifier.fromNamespaceAndPath("sfm", "textures/gui/container/manager.png");
    private static final Identifier INVENTORY =
            Identifier.withDefaultNamespace("textures/gui/container/inventory.png");

    static void manager(GuiGraphicsExtractor g, int x, int y, int width, int height) {
        panel(g, MANAGER, x, y, width, height);
    }

    static void container(GuiGraphicsExtractor g, int x, int y, int width, int height) {
        panel(g, INVENTORY, x, y, width, height);
    }

    private static void panel(
            GuiGraphicsExtractor g, Identifier texture, int x, int y, int w, int h) {
        g.blit(
                RenderPipelines.GUI_TEXTURED,
                texture,
                x + 4,
                y + 4,
                5,
                5,
                w - 8,
                h - 8,
                1,
                1,
                256,
                256);
        g.blit(RenderPipelines.GUI_TEXTURED, texture, x + 4, y, 5, 0, w - 8, 4, 1, 4, 256, 256);
        g.blit(
                RenderPipelines.GUI_TEXTURED,
                texture,
                x + 4,
                y + h - 4,
                5,
                162,
                w - 8,
                4,
                1,
                4,
                256,
                256);
        g.blit(RenderPipelines.GUI_TEXTURED, texture, x, y + 4, 0, 5, 4, h - 8, 4, 1, 256, 256);
        g.blit(
                RenderPipelines.GUI_TEXTURED,
                texture,
                x + w - 4,
                y + 4,
                172,
                5,
                4,
                h - 8,
                4,
                1,
                256,
                256);
        g.blit(RenderPipelines.GUI_TEXTURED, texture, x, y, 0, 0, 4, 4, 256, 256);
        g.blit(RenderPipelines.GUI_TEXTURED, texture, x + w - 4, y, 172, 0, 4, 4, 256, 256);
        g.blit(RenderPipelines.GUI_TEXTURED, texture, x, y + h - 4, 0, 162, 4, 4, 256, 256);
        g.blit(
                RenderPipelines.GUI_TEXTURED,
                texture,
                x + w - 4,
                y + h - 4,
                172,
                162,
                4,
                4,
                256,
                256);
    }

    static void inset(GuiGraphicsExtractor g, int x, int y, int w, int h, int color) {
        g.fill(x, y, x + w, y + h, 0xff373737);
        g.fill(x + 1, y + 1, x + w, y + h, 0xffffffff);
        g.fill(x + 1, y + 1, x + w - 1, y + h - 1, color);
    }

    static void slot(GuiGraphicsExtractor g, int x, int y) {
        g.blit(RenderPipelines.GUI_TEXTURED, INVENTORY, x, y, 7, 83, 18, 18, 256, 256);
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

    private static final class PanelButton extends Button {
        private boolean selected;

        PanelButton(int x, int y, int w, int h, Component text, OnPress action) {
            super(x, y, w, h, text, action, DEFAULT_NARRATION);
        }

        @Override
        protected void extractContents(GuiGraphicsExtractor g, int x, int y, float dt) {
            if (!selected) {
                extractDefaultSprite(g);
                extractDefaultLabel(
                        g.textRendererForWidget(
                                this, GuiGraphicsExtractor.HoveredTextEffects.NONE));
                return;
            }
            g.blitSprite(
                    RenderPipelines.GUI_TEXTURED,
                    SPRITES.get(false, false),
                    getX(),
                    getY(),
                    getWidth(),
                    getHeight());
            g.outline(getX(), getY(), getWidth(), getHeight(), 0xff373737);
            var font = net.minecraft.client.Minecraft.getInstance().font;
            var text =
                    net.minecraft.locale.Language.getInstance()
                            .getVisualOrder(font.ellipsize(getMessage(), getWidth() - 6));
            g.text(
                    font,
                    text,
                    getX() + (getWidth() - font.width(text)) / 2,
                    getY() + (getHeight() - 8) / 2,
                    0xffeeeeee,
                    true);
        }
    }
}
