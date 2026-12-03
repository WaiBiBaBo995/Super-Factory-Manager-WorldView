package com.pureneko.sfmwv.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;

import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.Direction;
import net.minecraft.util.ARGB;
import net.minecraft.world.phys.Vec3;

import java.util.*;

/** Captures textured quads in block-local coordinates for both drawing and picking. */
final class PreviewMesh implements VertexConsumer {
    static final class Vertex {
        Vec3 point;
        Vec3 normal = new Vec3(0, 1, 0);
        int color = -1;
        float u, v;

        Vertex(Vec3 point) {
            this.point = point;
        }

        Vertex between(Vertex other, double fraction) {
            var out = new Vertex(point.lerp(other.point, fraction));
            out.normal = normal.lerp(other.normal, fraction);
            out.color = ARGB.srgbLerp((float) fraction, color, other.color);
            out.u = (float) (u + (other.u - u) * fraction);
            out.v = (float) (v + (other.v - v) * fraction);
            return out;
        }

        void emit(VertexConsumer sink, PoseStack.Pose pose, int tint) {
            sink.addVertex(pose, (float) point.x, (float) point.y, (float) point.z)
                    .setColor(ARGB.multiply(color, tint))
                    .setUv(u, v)
                    .setOverlay(OverlayTexture.NO_OVERLAY)
                    .setLight(15728880)
                    .setNormal(pose, (float) normal.x, (float) normal.y, (float) normal.z);
        }
    }

    record Quad(RenderType layer, Vertex a, Vertex b, Vertex c, Vertex d) {
        List<Vertex> vertices() {
            return List.of(a, b, c, d);
        }

        Direction winding() {
            var n = b.point.subtract(a.point).cross(c.point.subtract(a.point));
            return Direction.getApproximateNearest((float) n.x, (float) n.y, (float) n.z);
        }

        void draw(PoseStack.Pose pose, MultiBufferSource buffer) {
            draw(pose, buffer, -1);
        }

        void draw(PoseStack.Pose pose, MultiBufferSource buffer, int tint) {
            var sink = buffer.getBuffer(layer);
            a.emit(sink, pose, tint);
            b.emit(sink, pose, tint);
            c.emit(sink, pose, tint);
            d.emit(sink, pose, tint);
        }
    }

    private final RenderType layer;
    private final Vec3 origin;
    final List<Quad> quads = new ArrayList<>();
    private final Vertex[] pending = new Vertex[4];
    private int count;
    private Vertex current;

    PreviewMesh(RenderType layer, Vec3 origin) {
        this.layer = layer;
        this.origin = origin;
    }

    public VertexConsumer addVertex(float x, float y, float z) {
        current = new Vertex(new Vec3(x - origin.x, y - origin.y, z - origin.z));
        pending[count++] = current;
        if (count == 4) {
            quads.add(new Quad(layer, pending[0], pending[1], pending[2], pending[3]));
            count = 0;
        }
        return this;
    }

    public VertexConsumer setColor(int color) {
        current.color = color;
        return this;
    }

    public VertexConsumer setLineWidth(float width) {
        return this;
    }

    public VertexConsumer setColor(int r, int g, int b, int a) {
        current.color = ARGB.color(a, r, g, b);
        return this;
    }

    public VertexConsumer setUv(float u, float v) {
        current.u = u;
        current.v = v;
        return this;
    }

    public VertexConsumer setUv1(int u, int v) {
        return this;
    }

    public VertexConsumer setUv2(int u, int v) {
        return this;
    }

    public VertexConsumer setNormal(float x, float y, float z) {
        current.normal = new Vec3(x, y, z);
        return this;
    }
}
