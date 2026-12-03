package com.pureneko.sfmwv.client;

import com.pureneko.sfmwv.Design;
import com.pureneko.sfmwv.FactoryServer;

import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.*;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.client.model.data.ModelData;

import java.util.*;

final class ClocheClientTest {
    static boolean installed() {
        return ModList.get().isLoaded("immersiveengineering");
    }

    static void place(ServerLevel level, ServerPlayer player, BlockPos pos) {
        var block =
                BuiltInRegistries.BLOCK.get(ResourceLocation.parse("immersiveengineering:cloche"));
        var state = block.defaultBlockState();
        level.setBlockAndUpdate(pos, state);
        var context =
                new BlockPlaceContext(
                        level,
                        player,
                        InteractionHand.MAIN_HAND,
                        new ItemStack(block),
                        new BlockHitResult(pos.getCenter(), Direction.UP, pos, false));
        try {
            var entity = level.getBlockEntity(pos);
            entity.getClass()
                    .getMethod("placeDummies", BlockPlaceContext.class, BlockState.class)
                    .invoke(entity, context, state);
        } catch (ReflectiveOperationException ex) {
            throw new AssertionError(ex);
        }
    }

    static void show(Minecraft mc, EditorScreen original, BlockPos root) throws Exception {
        var top = root.above(2);
        var node = new Design.Node(Block.getId(mc.level.getBlockState(top)), true, Map.of());
        var scene =
                new Design.Scene(
                        top.asLong(),
                        Map.of(top.asLong(), node),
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
        var field = EditorScreen.class.getDeclaredField("canvas");
        field.setAccessible(true);
        var canvas = (WorldCanvas) field.get(screen);
        var models = WorldCanvas.class.getDeclaredField("models");
        models.setAccessible(true);
        if (!((Map<?, ?>) models.get(canvas))
                .keySet()
                .equals(Set.of(root.asLong(), root.above().asLong(), top.asLong())))
            throw new AssertionError("incomplete or repeated glass cloche");
        if (!canvas.rectangle(0, 0, screen.width, screen.height).equals(Set.of(top.asLong())))
            throw new AssertionError("decorative cloche sections became interactive");
        for (int i = 0; i < 3; i++) {
            var pos = root.above(i);
            var state = mc.level.getBlockState(pos);
            var model = mc.getBlockRenderer().getBlockModel(state);
            var data = model.getModelData(mc.level, pos, state, ModelData.EMPTY);
            var random = RandomSource.create(42);
            int quads = 0;
            for (var layer : model.getRenderTypes(state, random, data)) {
                var part = model.getQuads(state, null, random, data, layer);
                for (var quad : part) {
                    var vertices = quad.getVertices();
                    for (int v = 0; v < 4; v++) {
                        float y = Float.intBitsToFloat(vertices[v * (vertices.length / 4) + 1]);
                        if (y < -.01f || y > 1.01f)
                            throw new AssertionError("unsplit cloche model at " + pos + " y=" + y);
                    }
                }
                quads += part.size();
            }
            if (quads == 0) throw new AssertionError("empty cloche section " + i);
        }
    }
}
