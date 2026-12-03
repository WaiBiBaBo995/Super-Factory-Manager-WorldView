package com.pureneko.sfmwv.client;

import com.mojang.blaze3d.vertex.*;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.block.dispatch.BlockStateModelPart;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.core.*;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

import java.util.*;

final class BlockGeometry {
    static List<PreviewMesh.Quad> collect(ClientLevel level, BlockPos pos, BlockState state) {
        if (state.getRenderShape() != net.minecraft.world.level.block.RenderShape.MODEL)
            return List.of();
        var mc = Minecraft.getInstance();
        var model = mc.getModelManager().getBlockStateModelSet().get(state);
        var parts = new ArrayList<BlockStateModelPart>();
        model.collectParts(level, pos, state, RandomSource.create(state.getSeed(pos)), parts);
        var batches = new LinkedHashMap<RenderType, PreviewMesh>();
        var pose = new PoseStack();
        for (var part : parts) {
            for (int i = -1; i < 6; i++) {
                var side = i < 0 ? null : Direction.values()[i];
                for (var quad : part.getQuads(side)) {
                    var sink =
                            batches.computeIfAbsent(
                                    quad.materialInfo().itemRenderType(),
                                    k -> new PreviewMesh(k, Vec3.ZERO));
                    var instance = new QuadInstance();
                    if (quad.materialInfo().tintIndex() >= 0) {
                        var tint =
                                mc.getBlockColors()
                                        .getTintSource(state, quad.materialInfo().tintIndex());
                        if (tint != null)
                            instance.setColor(tint.colorInWorld(state, level, pos) | 0xff000000);
                    }
                    sink.putBakedQuad(pose.last(), quad, instance);
                }
            }
        }
        return batches.values().stream().flatMap(m -> m.quads.stream()).toList();
    }
}
