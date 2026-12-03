package com.pureneko.sfmwv;

import com.pureneko.sfmwv.client.ClientBridge;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.function.Consumer;

public final class Wire {
    private static final int PART = 24000, MAX = 8 * 1024 * 1024;
    private static final SimpleChannel CHANNEL =
            NetworkRegistry.newSimpleChannel(
                    new ResourceLocation("sfmwv", "editor"), () -> "3", "3"::equals, "3"::equals);

    public record Frame(String action, UUID transfer, int index, int count, byte[] bytes) {}

    static void register() {
        CHANNEL.registerMessage(
                0,
                Frame.class,
                (p, b) -> {
                    b.writeUtf(p.action, 12);
                    b.writeUUID(p.transfer);
                    b.writeVarInt(p.index);
                    b.writeVarInt(p.count);
                    b.writeByteArray(p.bytes);
                },
                b ->
                        new Frame(
                                b.readUtf(12),
                                b.readUUID(),
                                b.readVarInt(),
                                b.readVarInt(),
                                b.readByteArray(PART)),
                (frame, supplier) -> {
                    var ctx = supplier.get();
                    boolean server = ctx.getDirection().getReceptionSide().isServer();
                    ctx.enqueueWork(
                            () -> {
                                if (server
                                                && !Set.of(
                                                                "open",
                                                                "save",
                                                                "flow",
                                                                "inventory",
                                                                "advance",
                                                                "stop")
                                                        .contains(frame.action)
                                        || !server
                                                && !Set.of("scene", "saved", "error", "frame")
                                                        .contains(frame.action)) return;
                                String json = receive(server ? ctx.getSender() : CLIENT, frame);
                                if (json == null) return;
                                if (server && ctx.getSender() != null)
                                    FactoryServer.handle(ctx.getSender(), frame.action, json);
                                else if (!server) ClientBridge.receive(frame.action, json);
                            });
                    ctx.setPacketHandled(true);
                });
    }

    private record Buffer(UUID id, String action, int count, ByteArrayOutputStream bytes) {}

    private static final Map<Object, Buffer> pending = new WeakHashMap<>();
    private static final Object CLIENT = new Object();

    private static synchronized String receive(Object key, Frame p) {
        if (p.count < 1 || p.count > (MAX + PART - 1) / PART || p.index < 0 || p.index >= p.count)
            return null;
        if (p.index == 0)
            pending.put(
                    key, new Buffer(p.transfer, p.action, p.count, new ByteArrayOutputStream()));
        var b = pending.get(key);
        if (b == null
                || !b.id.equals(p.transfer)
                || !b.action.equals(p.action)
                || b.count != p.count
                || b.bytes.size() != p.index * PART
                || b.bytes.size() + p.bytes.length > MAX) {
            pending.remove(key);
            return null;
        }
        b.bytes.writeBytes(p.bytes);
        if (p.index + 1 < p.count) return null;
        pending.remove(key);
        return b.bytes.toString(StandardCharsets.UTF_8);
    }

    private static void send(String action, String text, Consumer<Frame> sender) {
        byte[] bytes = text.getBytes(StandardCharsets.UTF_8);
        if (bytes.length > MAX) throw new IllegalArgumentException("编辑数据超过传输上限");
        UUID id = UUID.randomUUID();
        int count = Math.max(1, (bytes.length + PART - 1) / PART);
        for (int i = 0; i < count; i++)
            sender.accept(
                    new Frame(
                            action,
                            id,
                            i,
                            count,
                            Arrays.copyOfRange(
                                    bytes, i * PART, Math.min((i + 1) * PART, bytes.length))));
    }

    public static void request(String action, String json) {
        send(action, json, CHANNEL::sendToServer);
    }

    static void reply(ServerPlayer player, String action, String json) {
        send(action, json, p -> CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), p));
    }
}
