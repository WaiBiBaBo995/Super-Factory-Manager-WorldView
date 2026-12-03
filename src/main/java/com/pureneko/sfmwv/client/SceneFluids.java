package com.pureneko.sfmwv.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.client.renderer.block.FluidRenderer;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.ColorResolver;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.lighting.LevelLightEngine;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.Vec3;

import java.util.*;

/** Uses the game's fluid tessellator, including mod sprites, tints, flowing UVs and overlays. */
final class SceneFluids implements BlockAndTintGetter {
    private final ClientLevel level;
    private final Map<Long, BlockState> models;
    private final Integer layer;

    SceneFluids(ClientLevel level, Map<Long, BlockState> models, Integer layer) {
        this.level = level;
        this.models = models;
        this.layer = layer;
    }

    public BlockState getBlockState(BlockPos pos) {
        return layer == null || layer == pos.getY()
                ? models.getOrDefault(pos.asLong(), Blocks.AIR.defaultBlockState())
                : Blocks.AIR.defaultBlockState();
    }

    public FluidState getFluidState(BlockPos pos) {
        return level.getFluidState(pos);
    }

    public BlockEntity getBlockEntity(BlockPos pos) {
        return level.getBlockEntity(pos);
    }

    public int getHeight() {
        return level.getHeight();
    }

    public int getMinY() {
        return level.getMinY();
    }

    public int getBlockTint(BlockPos pos, ColorResolver resolver) {
        return level.getBlockTint(pos, resolver);
    }

    public net.minecraft.world.level.CardinalLighting cardinalLighting() {
        return level.cardinalLighting();
    }

    public LevelLightEngine getLightEngine() {
        return level.getLightEngine();
    }

    List<PreviewMesh.Quad> mesh(BlockPos pos, BlockState state) {
        var dispatcher =
                new FluidRenderer(
                        Minecraft.getInstance().getModelManager().getFluidStateModelSet());
        var fluid = state.getFluidState();
        var rt =
                RenderTypes.entityTranslucentCullItemTarget(
                        net.minecraft.client.renderer.texture.TextureAtlas.LOCATION_BLOCKS);
        var origin = new Vec3(pos.getX() & 15, pos.getY() & 15, pos.getZ() & 15);
        var world = new PreviewMesh(rt, origin);
        dispatcher.tesselate(level, pos, layer -> world, state, fluid);
        // Add cut faces where a neighbouring cell is hidden by the scan boundary or Y selection.
        boolean cut = false;
        for (var dir : Direction.values()) {
            var next = pos.relative(dir);
            if (level.getBlockState(next) != getBlockState(next)) {
                cut = true;
                break;
            }
        }
        if (!cut) return world.quads;
        var isolated = new PreviewMesh(rt, origin);
        dispatcher.tesselate(this, pos, layer -> isolated, state, fluid);
        var existing = EnumSet.noneOf(Direction.class);
        for (var q : world.quads) existing.add(side(q));
        boolean coveredAbove = fluid.getType().isSame(level.getFluidState(pos.above()).getType());
        var heights = new double[] {-1, -1, -1, -1};
        for (var q : world.quads)
            for (var vertex : q.vertices()) {
                var p = vertex.point;
                int i = corner(p);
                heights[i] = Math.max(heights[i], p.y);
            }
        for (var q : isolated.quads) {
            if (existing.contains(side(q))) continue;
            for (var vertex : q.vertices()) {
                var p = vertex.point;
                if (p.y > .002 && (coveredAbove || heights[corner(p)] > .002)) {
                    vertex.point = new Vec3(p.x, coveredAbove ? .999 : heights[corner(p)], p.z);
                }
            }
            world.quads.add(q);
        }
        return world.quads;
    }

    private static int corner(Vec3 p) {
        return (p.x > .5 ? 1 : 0) + (p.z > .5 ? 2 : 0);
    }

    static Direction side(PreviewMesh.Quad q) {
        // Vanilla emits both windings for some translucent surfaces.
        var a = q.a().point;
        var b = q.b().point;
        var c = q.c().point;
        var d = q.d().point;
        if (Math.max(Math.max(a.x, b.x), Math.max(c.x, d.x))
                        - Math.min(Math.min(a.x, b.x), Math.min(c.x, d.x))
                < .003) return a.x < .5 ? Direction.WEST : Direction.EAST;
        if (Math.max(Math.max(a.z, b.z), Math.max(c.z, d.z))
                        - Math.min(Math.min(a.z, b.z), Math.min(c.z, d.z))
                < .003) return a.z < .5 ? Direction.NORTH : Direction.SOUTH;
        return Math.max(Math.max(a.y, b.y), Math.max(c.y, d.y)) < .002
                ? Direction.DOWN
                : Direction.UP;
    }
}
