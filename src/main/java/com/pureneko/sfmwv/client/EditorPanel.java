package com.pureneko.sfmwv.client;

import com.mojang.blaze3d.platform.InputConstants;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.*;
import net.minecraft.network.chat.Component;

import org.lwjgl.glfw.GLFW;

/** Keeps editor interaction methods together while translating modern input events. */
abstract class EditorPanel extends Screen {
    EditorPanel(Component title) {
        super(title);
    }

    @Override
    public final void extractBackground(GuiGraphicsExtractor g, int x, int y, float dt) {}

    @Override
    public final boolean isPauseScreen() {
        return false;
    }

    @Override
    public final void extractRenderState(GuiGraphicsExtractor g, int x, int y, float dt) {
        render(g, x, y, dt);
    }

    public void render(GuiGraphicsExtractor g, int x, int y, float dt) {
        super.extractRenderState(g, x, y, dt);
    }

    private MouseButtonEvent pointer(double x, double y, int button) {
        return new MouseButtonEvent(x, y, new MouseButtonInfo(button, 0));
    }

    @Override
    public final boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        return mouseClicked(event.x(), event.y(), event.button());
    }

    public boolean mouseClicked(double x, double y, int button) {
        return super.mouseClicked(pointer(x, y, button), false);
    }

    @Override
    public final boolean mouseReleased(MouseButtonEvent event) {
        return mouseReleased(event.x(), event.y(), event.button());
    }

    public boolean mouseReleased(double x, double y, int button) {
        return super.mouseReleased(pointer(x, y, button));
    }

    @Override
    public final boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
        return mouseDragged(event.x(), event.y(), event.button(), dx, dy);
    }

    public boolean mouseDragged(double x, double y, int button, double dx, double dy) {
        return super.mouseDragged(pointer(x, y, button), dx, dy);
    }

    @Override
    public final boolean keyPressed(KeyEvent event) {
        return keyPressed(event.key(), event.scancode(), event.modifiers());
    }

    public boolean keyPressed(int key, int scan, int modifiers) {
        return super.keyPressed(new KeyEvent(key, scan, modifiers));
    }

    static boolean hasControlDown() {
        var window = Minecraft.getInstance().getWindow();
        return InputConstants.isKeyDown(window, GLFW.GLFW_KEY_LEFT_CONTROL)
                || InputConstants.isKeyDown(window, GLFW.GLFW_KEY_RIGHT_CONTROL);
    }

    static boolean hasShiftDown() {
        var window = Minecraft.getInstance().getWindow();
        return InputConstants.isKeyDown(window, GLFW.GLFW_KEY_LEFT_SHIFT)
                || InputConstants.isKeyDown(window, GLFW.GLFW_KEY_RIGHT_SHIFT);
    }
}
