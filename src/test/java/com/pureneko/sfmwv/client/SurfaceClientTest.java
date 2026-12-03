package com.pureneko.sfmwv.client;

import ca.teamdman.sfm.common.blockentity.ManagerBlockEntity;
import ca.teamdman.sfm.common.registry.registration.SFMBlocks;

import com.pureneko.sfmwv.Design;
import com.pureneko.sfmwv.FactoryServer;

import net.minecraft.client.Minecraft;
import net.minecraft.core.*;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.*;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.fml.ModList;

import java.util.*;

final class SurfaceClientTest {
    private static final BlockPos MINER = new BlockPos(10, 75, 5);
    private static volatile Map<Long, Design.Node> connected = Map.of();

    static boolean withMiner() {
        return ModList.get().isLoaded("mekanism");
    }

    static void place(ServerLevel world, ServerPlayer player) {
        if (!withMiner()) return;
        var state =
                BuiltInRegistries.BLOCK
                        .get(new ResourceLocation("mekanism:digital_miner"))
                        .defaultBlockState();
        world.setBlockAndUpdate(MINER, state);
        state.getBlock().setPlacedBy(world, MINER, state, player, new ItemStack(state.getBlock()));
        var cable = MINER.above(2);
        world.setBlockAndUpdate(cable, SFMBlocks.CABLE.get().defaultBlockState());
        world.setBlockAndUpdate(cable.east(), SFMBlocks.MANAGER.get().defaultBlockState());
    }

    @SuppressWarnings("unchecked")
    static void scan(ServerLevel world) {
        if (!withMiner()) return;
        try {
            var method = FactoryServer.class.getDeclaredMethod("scan", ManagerBlockEntity.class);
            method.setAccessible(true);
            connected =
                    (Map<Long, Design.Node>)
                            method.invoke(null, world.getBlockEntity(MINER.above(2).east()));
        } catch (ReflectiveOperationException e) {
            throw new AssertionError(e);
        }
    }

    private static <T> T field(Object target, String name, Class<T> clazz) throws Exception {
        var f = target.getClass().getDeclaredField(name);
        f.setAccessible(true);
        return clazz.cast(f.get(target));
    }

    static WorldCanvas show(Minecraft mc, EditorScreen original) throws Exception {
        var nodes = new LinkedHashMap<Long, Design.Node>(connected);
        var water = MINER.west(4);
        var flow = water.west(2);
        var host = flow.west(2);
        var lava = host.west(2);
        addFluid(mc, nodes, water, Blocks.WATER.defaultBlockState());
        addFluid(mc, nodes, flow, Blocks.WATER.defaultBlockState().setValue(LiquidBlock.LEVEL, 7));
        addFluid(
                mc,
                nodes,
                host,
                Blocks.OAK_FENCE
                        .defaultBlockState()
                        .setValue(BlockStateProperties.WATERLOGGED, true));
        addFluid(mc, nodes, lava, Blocks.LAVA.defaultBlockState());
        if (withMiner()) {
            if (nodes.containsKey(MINER.asLong()) || !nodes.containsKey(MINER.above().asLong()))
                throw new AssertionError("test must connect only to miner proxy: " + nodes);
            var fluid =
                    BuiltInRegistries.BLOCK
                            .get(new ResourceLocation("mekanism:heavy_water"))
                            .defaultBlockState();
            if (fluid.getFluidState().isEmpty()) throw new AssertionError("Mekanism fluid fixture");
            addFluid(mc, nodes, lava.west(2), fluid);
        }
        var scene =
                new Design.Scene(
                        water.asLong(),
                        nodes,
                        20,
                        1,
                        "",
                        "",
                        new Design(),
                        Map.of(),
                        "",
                        original.scene.menu());
        var screen = new EditorScreen(original.parent, new FactoryServer.View(scene, Map.of()));
        mc.setScreen(screen);
        var canvas = field(screen, "canvas", WorldCanvas.class);
        if (withMiner()) checkMiner(canvas);
        canvas.layer(flow.getY());
        canvas.drag(0, -.48 / .012, false);
        canvas.zoom(2);

        // Look straight at the side, with enough zoom for one shallow pixel.
        canvas.zoom(4);
        var centre = canvas.screen(Vec3.atBottomCenterOf(flow));
        canvas.drag(
                (screen.width - 70) * .5 - centre.x(),
                (screen.height + 12) * .5 - centre.y(),
                true);
        var inside = canvas.screen(Vec3.atBottomCenterOf(flow).add(0, .012, 0));
        var above = canvas.screen(Vec3.atBottomCenterOf(flow).add(0, .6, 0));
        var low = canvas.hit(inside.x(), inside.y());
        var high = canvas.hit(above.x(), above.y());
        if (low == null
                || low.pos() != flow.asLong()
                || high != null && high.pos() == flow.asLong())
            throw new AssertionError("shallow liquid picking " + low + " / " + high);
        var meshes = field(canvas, "fluids", Map.class);
        for (var p : List.of(water, flow, host, lava))
            if (!(meshes.get(p.asLong()) instanceof List<?> list) || list.isEmpty())
                throw new AssertionError("fluid geometry missing " + p);
        // Return to a fitted camera for the saved capture.
        screen = new EditorScreen(original.parent, new FactoryServer.View(scene, Map.of()));
        mc.setScreen(screen);
        var fitted = field(screen, "canvas", WorldCanvas.class);
        fitted.zoom(5);
        return fitted;
    }

    @SuppressWarnings("unchecked")
    private static void checkMiner(WorldCanvas canvas) throws Exception {
        Map<Long, MinerPreview.Part> parts = field(canvas, "minerParts", Map.class);
        for (int dy = 0; dy <= 1; dy++) {
            boolean any = false;
            for (var entry : parts.entrySet()) {
                var pos = BlockPos.of(entry.getKey());
                if (pos.getY() != MINER.getY() + dy) continue;
                for (var q : entry.getValue().quads()) {
                    any = true;
                    for (var v : q.vertices())
                        if (v.point.y < dy - .00001 || v.point.y > dy + 1.00001)
                            throw new AssertionError("geometry escaped slice");
                }
            }
            if (!any) throw new AssertionError("empty miner slice " + dy + " : " + parts.keySet());
        }
        canvas.layer(MINER.getY() + 1);
        var selected = canvas.rectangle(0, 0, 10000, 10000);
        if (!selected.contains(MINER.above().asLong()) || selected.contains(MINER.asLong()))
            throw new AssertionError("proxy picking " + selected);
    }

    private static void addFluid(
            Minecraft mc, Map<Long, Design.Node> nodes, BlockPos p, BlockState state) {
        mc.level.setBlock(p, state, 2);
        nodes.put(p.asLong(), new Design.Node(Block.getId(state), true, Map.of()));
    }
}
