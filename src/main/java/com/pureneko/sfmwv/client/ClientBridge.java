package com.pureneko.sfmwv.client;

import ca.teamdman.sfm.client.screen.ManagerScreen;
import ca.teamdman.sfm.common.item.DiskItem;

import com.pureneko.sfmwv.*;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ScreenEvent;

@EventBusSubscriber(modid = "sfmwv", value = Dist.CLIENT)
public final class ClientBridge {
    private static java.lang.ref.WeakReference<Button> worldButton =
            new java.lang.ref.WeakReference<>(null);

    @SubscribeEvent
    public static void clientPayloads(
            net.neoforged.neoforge.client.network.event.RegisterClientPayloadHandlersEvent event) {
        event.register(Wire.Frame.TYPE, (frame, ctx) -> Wire.handleClient(frame));
    }

    @SubscribeEvent
    public static void syncDisk(ScreenEvent.Render.Pre event) {
        Button button = worldButton.get();
        if (button != null && event.getScreen() instanceof ManagerScreen manager) {
            button.visible = button.active = hasDisk(manager);
        }
    }

    private static boolean hasDisk(ManagerScreen manager) {
        return !manager.isReadOnly() && manager.getMenu().getDisk().getItem() instanceof DiskItem;
    }

    @SubscribeEvent
    public static void init(ScreenEvent.Init.Post event) {
        if (!(event.getScreen() instanceof ManagerScreen manager) || manager.isReadOnly()) return;
        int x = Math.max(0, manager.getGuiLeft() - 120);
        int width = Math.max(48, Math.min(120, manager.getGuiLeft()));
        Button button =
                Button.builder(
                                Component.translatable("sfmwv.open"),
                                b -> {
                                    Wire.request(
                                            "open",
                                            Integer.toString(manager.getMenu().containerId));
                                })
                        .bounds(x, manager.getGuiTop() + 34, width, 16)
                        .build();
        button.visible = button.active = hasDisk(manager);
        worldButton = new java.lang.ref.WeakReference<>(button);
        event.addListener(button);
    }

    public static void send(Wire.Frame frame) {
        var connection = Minecraft.getInstance().getConnection();
        if (connection != null)
            connection.send(
                    new net.minecraft.network.protocol.common.ServerboundCustomPayloadPacket(
                            frame));
    }

    public static void receive(String action, String json) {
        var mc = Minecraft.getInstance();
        if (action.equals("scene") && mc.screen instanceof ManagerScreen manager) {
            var view = Design.JSON.fromJson(json, FactoryServer.View.class);
            if (manager.getMenu().containerId == view.scene().menu())
                mc.setScreen(new EditorScreen(manager, view));
        } else if (action.equals("frame") && mc.screen instanceof EditorScreen editor) {
            editor.receive(Design.JSON.fromJson(json, SimulationFrame.class));
        } else if (action.equals("error")) {
            if (mc.screen instanceof ReviewScreen review) review.failed(EditorError.decode(json).getString());
            else if (mc.player != null)
                mc.gui.getChat().addClientSystemMessage(EditorError.decode(json));
        } else if (action.equals("saved")
                && mc.screen instanceof ReviewScreen review
                && review.editor.scene.token().equals(json)) {
            mc.setScreen(review.editor.parent);
            if (mc.player != null)
                mc.gui.setOverlayMessage(Component.translatable("sfmwv.saved"), false);
        }
    }
}
