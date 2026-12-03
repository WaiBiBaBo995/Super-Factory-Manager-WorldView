package com.pureneko.sfmwv.client;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction.Axis;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.block.state.BlockState;

import java.util.*;

/** The miner has one baked model. Its proxies return the entire translated outline. */
final class MinerPreview {
    private static final Identifier MINER =
            Identifier.fromNamespaceAndPath("mekanism", "digital_miner");

    record Part(BlockPos master, List<PreviewMesh.Quad> quads) {}

    static void collect(
            ClientLevel level,
            BlockPos pos,
            BlockState state,
            Set<BlockPos> seen,
            Map<Long, Part> parts,
            Map<Long, BlockState> models) {
        var key = BuiltInRegistries.BLOCK.getKey(state.getBlock());
        if (!key.getNamespace().equals("mekanism")) return;
        if (!key.equals(MINER)) {
            pos = master(level.getBlockEntity(pos));
            if (pos == null || !level.hasChunkAt(pos)) return;
            state = level.getBlockState(pos);
            if (!BuiltInRegistries.BLOCK.getKey(state.getBlock()).equals(MINER)) return;
        }
        if (!seen.add(pos)) return;
        var quads = BlockGeometry.collect(level, pos, state);
        var shape = state.getShape(level, pos);
        if (shape.isEmpty()) return;
        var bounds = shape.bounds();
        // Integer planes belong to the cell on the inside of a surface.
        for (var cell :
                BlockPos.betweenClosed(
                        (int) Math.floor(bounds.minX),
                        (int) Math.floor(bounds.minY),
                        (int) Math.floor(bounds.minZ),
                        (int) Math.ceil(bounds.maxX) - 1,
                        (int) Math.ceil(bounds.maxY) - 1,
                        (int) Math.ceil(bounds.maxZ) - 1)) {
            var at = pos.offset(cell);
            if (!at.equals(pos) && !pos.equals(master(level.getBlockEntity(at)))) continue;
            var out = new ArrayList<PreviewMesh.Quad>();
            for (var quad : quads) clipToCell(quad, cell, out);
            parts.put(at.asLong(), new Part(pos, out));
            models.putIfAbsent(at.asLong(), level.getBlockState(at));
        }
    }

    private static BlockPos master(net.minecraft.world.level.block.entity.BlockEntity entity) {
        if (entity == null || !entity.getClass().getName().startsWith("mekanism.")) return null;
        try {
            return (BlockPos) entity.getClass().getMethod("getMainPos").invoke(entity);
        } catch (ReflectiveOperationException e) {
            return null;
        }
    }

    private static void clipToCell(
            PreviewMesh.Quad q, BlockPos cell, List<PreviewMesh.Quad> result) {
        var points = q.vertices();
        for (Axis axis : Axis.values()) {
            int lo = axis.choose(cell.getX(), cell.getY(), cell.getZ());
            double min = Double.POSITIVE_INFINITY, max = Double.NEGATIVE_INFINITY;
            for (var p : points) {
                double value = p.point.get(axis);
                min = Math.min(min, value);
                max = Math.max(max, value);
            }
            if (max - min < 1e-6) {
                double sample = (max + min) * .5 - 1e-5 * q.a().normal.get(axis);
                if (Math.floor(sample) != lo) return;
            } else {
                if (min >= lo + 1 || max <= lo) return;
                if (min < lo) points = halfSpace(points, axis, lo, 1);
                if (max > lo + 1) points = halfSpace(points, axis, lo + 1, -1);
                if (points.size() < 3) return;
            }
        }
        if (points.size() == 4)
            result.add(
                    new PreviewMesh.Quad(
                            q.layer(), points.get(0), points.get(1), points.get(2), points.get(3)));
        else
            for (int i = 2; i < points.size(); i++)
                result.add(
                        new PreviewMesh.Quad(
                                q.layer(),
                                points.getFirst(),
                                points.get(i - 1),
                                points.get(i),
                                points.get(i)));
    }

    private static List<PreviewMesh.Vertex> halfSpace(
            List<PreviewMesh.Vertex> input, Axis axis, int bound, int sign) {
        var output = new ArrayList<PreviewMesh.Vertex>();
        if (input.isEmpty()) return output;
        var prev = input.getLast();
        double a = (prev.point.get(axis) - bound) * sign;
        for (var point : input) {
            double b = (point.point.get(axis) - bound) * sign;
            if ((a < 0 && b > 0) || (a > 0 && b < 0)) output.add(prev.between(point, a / (a - b)));
            if (b >= 0) output.add(point);
            prev = point;
            a = b;
        }
        return output;
    }
}
