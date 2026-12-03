package com.pureneko.sfmwv.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.math.Axis;
import com.pureneko.sfmwv.Design;
import com.pureneko.sfmwv.FactoryServer;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.*;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.client.model.data.ModelData;

import java.util.*;

/** Orthographic world models and a GUI-pixel depth buffer share one camera transform. */
final class WorldCanvas {
    record Hit(long pos, String side) {}

    record Point(double x, double y, double z) {}

    private record Face(
            Hit hit, int id, Point origin, Point right, Point down, Point opposite, double area) {}

    private final List<Face> faces = new ArrayList<>();

    record Mark(String label, String type, Design.Setting setting) {}

    private record Glyph(Face face, double u, double v, double size, Mark mark) {}

    private final List<Glyph> glyphs = new ArrayList<>();
    private boolean glyphLayoutDirty = true;
    Long focus;

    void focus(Long pos) {
        focus = pos;
        dirty = true;
    }

    private final Map<Hit, Face> iconPlanes = new HashMap<>();
    private BitSet visibleFaces = new BitSet();
    private final Design.Scene scene;
    private final List<Long> positions;
    private final Map<Long, BlockState> models = new LinkedHashMap<>();
    private final Map<Long, MinerPreview.Part> minerParts = new HashMap<>();
    private final Map<Long, List<PreviewMesh.Quad>> fluids = new HashMap<>();
    private static final AABB CELL = new AABB(0, 0, 0, 1, 1, 1);

    List<Integer> levels() {
        return positions.stream().map(p -> BlockPos.of(p).getY()).distinct().sorted().toList();
    }

    private static final ResourceLocation CLOCHE =
            new ResourceLocation("immersiveengineering", "cloche");

    private static boolean cloche(BlockState state) {
        return CLOCHE.equals(BuiltInRegistries.BLOCK.getKey(state.getBlock()));
    }

    private void includeCloche(ClientLevel level, BlockPos part, BlockState state) {
        if (!(state.getBlock().getStateDefinition().getProperty("multiblockslave")
                instanceof BooleanProperty slave)) return;
        var base = part;
        for (int i = 0;
                i < 2
                        && level.getBlockState(base).is(state.getBlock())
                        && level.getBlockState(base).getValue(slave);
                i++) base = base.below();
        var root = level.getBlockState(base);
        if (!root.is(state.getBlock()) || root.getValue(slave)) return;
        models.putIfAbsent(base.asLong(), root);
        for (int i = 1; i <= 2; i++) {
            var pos = base.above(i);
            var other = level.getBlockState(pos);
            if (!other.is(state.getBlock()) || !other.getValue(slave)) break;
            models.putIfAbsent(pos.asLong(), other);
        }
    }

    private final Map<Long, List<AABB>> shapes = new HashMap<>();
    private static final Direction[] DIRS = Direction.values();
    private final double originX, originY, originZ, extent;
    private double yaw = .67, pitch = .48, scale = 18, panX, panY;
    private int x, y, w, h;
    private int[] pixels = new int[0];
    private double[] depth = new double[0];
    private boolean dirty = true;
    Integer layer;

    WorldCanvas(Design.Scene scene) {
        this.scene = scene;

        var statsX = new IntSummaryStatistics();
        var statsY = new IntSummaryStatistics();
        var statsZ = new IntSummaryStatistics();
        var level = Minecraft.getInstance().level;
        var miners = new HashSet<BlockPos>();
        boolean withMekanism = net.minecraftforge.fml.ModList.get().isLoaded("mekanism");
        scene.blocks()
                .forEach(
                        (packed, node) -> {
                            var state = Block.stateById(node.state());
                            models.put(packed, state);
                            if (withMekanism)
                                MinerPreview.collect(
                                        level,
                                        BlockPos.of(packed),
                                        state,
                                        miners,
                                        minerParts,
                                        models);
                            if (cloche(state)) includeCloche(level, BlockPos.of(packed), state);
                        });
        positions = List.copyOf(models.keySet());
        for (long packed : positions) {
            var pos = BlockPos.of(packed);
            statsX.accept(pos.getX());
            statsY.accept(pos.getY());
            statsZ.accept(pos.getZ());
            var state = models.get(packed);
            var shape = state.getShape(level, pos);
            if (minerParts.containsKey(packed)) {
                shapes.put(
                        packed,
                        shape.toAabbs().stream()
                                .filter(CELL::intersects)
                                .map(CELL::intersect)
                                .toList());
            } else if (state.getFluidState().isEmpty() || !shape.isEmpty()) {
                shapes.put(packed, shape.isEmpty() ? List.of(CELL) : shape.toAabbs());
            } else shapes.put(packed, List.of());
        }
        originX = (statsX.getMin() + statsX.getMax() + 1) * .5;
        originY = (statsY.getMin() + statsY.getMax() + 1) * .5;
        originZ = (statsZ.getMin() + statsZ.getMax() + 1) * .5;
        extent =
                Math.max(
                        1,
                        Math.max(
                                        statsY.getMax() - statsY.getMin(),
                                        Math.max(
                                                statsX.getMax() - statsX.getMin(),
                                                statsZ.getMax() - statsZ.getMin()))
                                + 1);
    }

    void viewport(int x, int y, int w, int h) {
        this.x = x;
        this.y = y;
        this.w = Math.max(1, w);
        this.h = Math.max(1, h);
        if (pixels.length == 0)
            scale = net.minecraft.util.Mth.clamp(Math.min(w, h) * .68 / extent, 2, 44);
        dirty = true;
    }

    void layer(Integer value) {
        if (!Objects.equals(layer, value)) fluids.clear();
        layer = value;
        if (focus != null && value != null && BlockPos.of(focus).getY() != value) focus(null);
        dirty = true;
    }

    void drag(double dx, double dy, boolean pan) {
        if (pan) {
            panX += dx;
            panY += dy;
        } else {
            yaw += dx * .012;
            pitch = net.minecraft.util.Mth.clamp(pitch + dy * .012, -1.56, 1.56);
        }
        dirty = true;
    }

    void zoom(double steps) {
        scale = net.minecraft.util.Mth.clamp(scale * Math.pow(1.16, steps), .5, 140);
        dirty = true;
    }

    boolean inside(double mx, double my) {
        return mx >= x && mx < x + w && my >= y && my < y + h;
    }

    Hit hit(double mx, double my) {
        rebuild();
        if (!inside(mx, my)) return null;
        int value = pixels[((int) my - y) * w + (int) mx - x];
        return value == 0 || !scene.blocks().containsKey(positions.get((value - 1) / 6))
                ? null
                : new Hit(
                        positions.get((value - 1) / 6), FactoryServer.side(DIRS[(value - 1) % 6]));
    }

    Set<Long> rectangle(double ax, double ay, double bx, double by) {
        rebuild();
        var selected = new HashSet<Long>();
        for (int j = Math.max(y, (int) Math.min(ay, by));
                j <= Math.min(y + h - 1, (int) Math.max(ay, by));
                j++)
            for (int i = Math.max(x, (int) Math.min(ax, bx));
                    i <= Math.min(x + w - 1, (int) Math.max(ax, bx));
                    i++) {
                int v = pixels[(j - y) * w + i - x];
                if (v != 0) {
                    long p = positions.get((v - 1) / 6);
                    if (scene.blocks().containsKey(p) && scene.blocks().get(p).editable())
                        selected.add(p);
                }
            }
        return selected;
    }

    Point screen(net.minecraft.world.phys.Vec3 v) {
        Point local = project(v.x, v.y, v.z);
        return new Point(local.x + x, local.y + y, local.z);
    }

    void clip(GuiGraphics g) {
        g.enableScissor(x, y, x + w, y + h);
    }

    private Point project(double px, double py, double pz) {
        double cx = px - originX, cy = py - originY, cz = pz - originZ;
        double horizontal = Math.cos(yaw) * cx - Math.sin(yaw) * cz,
                forward = Math.sin(yaw) * cx + Math.cos(yaw) * cz;
        return new Point(
                w * .5 + panX + scale * horizontal,
                h * .5 + panY - scale * (Math.cos(pitch) * cy - Math.sin(pitch) * forward),
                Math.sin(pitch) * cy + Math.cos(pitch) * forward);
    }

    private void rebuild() {
        if (!dirty) return;
        dirty = false;
        glyphLayoutDirty = true;
        faces.clear();
        iconPlanes.clear();
        visibleFaces.clear();
        int[] visiblePlane = new int[w * h];
        pixels = new int[w * h];
        depth = new double[w * h];
        Arrays.fill(depth, -Double.MAX_VALUE);
        for (int i = 0; i < positions.size(); i++) {
            var p = BlockPos.of(positions.get(i));
            if (layer != null && p.getY() != layer) continue;
            for (AABB b : shapes.get(positions.get(i)))
                for (Direction d : DIRS) {
                    double normal =
                            Math.sin(yaw) * Math.cos(pitch) * d.getStepX()
                                    + Math.sin(pitch) * d.getStepY()
                                    + Math.cos(yaw) * Math.cos(pitch) * d.getStepZ();
                    if (normal <= .00001) continue;
                    Point[] corners = new Point[4];
                    for (int n = 0; n < 4; n++) {
                        boolean a = (n == 1 || n == 2), c = n >= 2;
                        double bx, by, bz;
                        switch (d.getAxis()) {
                            case X -> {
                                bx = d == Direction.EAST ? b.maxX : b.minX;
                                by = a ? b.maxY : b.minY;
                                bz = c ? b.maxZ : b.minZ;
                            }
                            case Y -> {
                                bx = a ? b.maxX : b.minX;
                                by = d == Direction.UP ? b.maxY : b.minY;
                                bz = c ? b.maxZ : b.minZ;
                            }
                            default -> {
                                bx = a ? b.maxX : b.minX;
                                by = c ? b.maxY : b.minY;
                                bz = d == Direction.SOUTH ? b.maxZ : b.minZ;
                            }
                        }
                        corners[n] = project(p.getX() + bx, p.getY() + by, p.getZ() + bz);
                    }
                    int faceId = 1 + i * 6 + d.ordinal();
                    // Orient UVs so side icons stand upright and the top follows the block axes.
                    int origin, right, down;
                    switch (d) {
                        case EAST -> {
                            origin = 2;
                            right = 1;
                            down = 3;
                        }
                        case WEST -> {
                            origin = 1;
                            right = 2;
                            down = 0;
                        }
                        case UP -> {
                            origin = 0;
                            right = 1;
                            down = 3;
                        }
                        case NORTH -> {
                            origin = 2;
                            right = 3;
                            down = 1;
                        }
                        default -> {
                            origin = 3;
                            right = 2;
                            down = 0;
                        }
                    }
                    Point o = corners[origin], r = corners[right], v = corners[down];
                    double area = Math.abs((r.x - o.x) * (v.y - o.y) - (r.y - o.y) * (v.x - o.x));
                    var face =
                            new Face(
                                    new Hit(positions.get(i), FactoryServer.side(d)),
                                    faceId,
                                    o,
                                    r,
                                    v,
                                    corners[(origin + 2) % 4],
                                    area);
                    faces.add(face);
                    raster(o, r, v, faceId, visiblePlane, faces.size());
                }
            if (!models.get(p.asLong()).getFluidState().isEmpty())
                addFluidFaces(p, i, visiblePlane);
        }
        // Count the visible pixels of each projected shape, including viewport-clipped faces.
        int[] area = new int[faces.size() + 1];
        for (int index : visiblePlane) area[index]++;
        Map<Hit, Integer> best = new HashMap<>();
        for (int i = 0; i < faces.size(); i++) {
            int count = area[i + 1];
            if (count == 0) continue;
            Face face = faces.get(i);
            visibleFaces.set(face.id);
            if (count > best.getOrDefault(face.hit, 0)) {
                best.put(face.hit, count);
                iconPlanes.put(face.hit, face);
            }
        }
    }

    private List<PreviewMesh.Quad> fluidMesh(BlockPos pos) {
        return fluids.computeIfAbsent(
                pos.asLong(),
                id ->
                        new SceneFluids(Minecraft.getInstance().level, models, layer)
                                .mesh(pos, models.get(id)));
    }

    private void addFluidFaces(BlockPos pos, int index, int[] visiblePlane) {
        var seen = new HashSet<Set<net.minecraft.world.phys.Vec3>>();
        for (var quad : fluidMesh(pos)) {
            Direction dir = SceneFluids.side(quad);
            var vertices = quad.vertices();
            if (!seen.add(new HashSet<>(vertices.stream().map(v -> v.point).toList()))) continue;
            var corners = new Point[4];
            for (int n = 0; n < 4; n++) {
                var v = vertices.get(n).point;
                corners[n] = project(pos.getX() + v.x, pos.getY() + v.y, pos.getZ() + v.z);
            }
            // Orient using the visible winding in screen space, including sloping liquid tops.
            boolean outward = quad.winding() == dir;
            Point a = corners[0], b = corners[1], c = corners[2], d = corners[3];
            double cross = (b.x - a.x) * (c.y - a.y) - (b.y - a.y) * (c.x - a.x);
            if (outward ? cross >= 0 : cross <= 0) continue;
            int id = 1 + index * 6 + dir.ordinal();
            faces.add(
                    new Face(
                            new Hit(pos.asLong(), FactoryServer.side(dir)),
                            id,
                            a,
                            b,
                            d,
                            c,
                            Math.abs(cross)));
            triangle(a, b, c, id, visiblePlane, faces.size());
            triangle(a, c, d, id, visiblePlane, faces.size());
        }
    }

    private void triangle(Point a, Point b, Point c, int id, int[] visiblePlane, int plane) {
        double bx = b.x - a.x,
                by = b.y - a.y,
                cx = c.x - a.x,
                cy = c.y - a.y,
                det = bx * cy - by * cx;
        if (Math.abs(det) < 1e-8) return;
        double bias = focusBias(id);
        for (int j = Math.max(0, (int) Math.floor(Math.min(a.y, Math.min(b.y, c.y))));
                j <= Math.min(h - 1, (int) Math.ceil(Math.max(a.y, Math.max(b.y, c.y))));
                j++)
            for (int i = Math.max(0, (int) Math.floor(Math.min(a.x, Math.min(b.x, c.x))));
                    i <= Math.min(w - 1, (int) Math.ceil(Math.max(a.x, Math.max(b.x, c.x))));
                    i++) {
                double dx = i + .5 - a.x, dy = j + .5 - a.y;
                double s = (dx * cy - dy * cx) / det, t = (bx * dy - by * dx) / det;
                if (s < 0 || t < 0 || s + t > 1) continue;
                double z = a.z + s * (b.z - a.z) + t * (c.z - a.z) + bias;
                int at = j * w + i;
                if (z > depth[at]) {
                    depth[at] = z;
                    pixels[at] = id;
                    visiblePlane[at] = plane;
                }
            }
    }

    private double focusBias(int id) {
        return focus != null && focus.equals(positions.get((id - 1) / 6)) ? extent * 8 : 0;
    }

    private void raster(Point p, Point a, Point b, int id, int[] visiblePlane, int plane) {
        double ux = a.x - p.x,
                uy = a.y - p.y,
                vx = b.x - p.x,
                vy = b.y - p.y,
                det = ux * vy - uy * vx;
        if (Math.abs(det) < 1e-8) return;
        int left = Math.max(0, (int) Math.floor(p.x + Math.min(0, ux) + Math.min(0, vx)));
        int top = Math.max(0, (int) Math.floor(p.y + Math.min(0, uy) + Math.min(0, vy)));
        int right = Math.min(w, (int) Math.ceil(p.x + Math.max(0, ux) + Math.max(0, vx)));
        int bottom = Math.min(h, (int) Math.ceil(p.y + Math.max(0, uy) + Math.max(0, vy)));
        double bias = focusBias(id);
        for (int j = top; j < bottom; j++)
            for (int i = left; i < right; i++) {
                double dx = i + .5 - p.x, dy = j + .5 - p.y;
                double s = (dx * vy - dy * vx) / det, t = (ux * dy - uy * dx) / det;
                if (s < 0 || t < 0 || s > 1 || t > 1) continue;
                double z = p.z + s * (a.z - p.z) + t * (b.z - p.z) + bias;
                int at = j * w + i;
                if (z > depth[at]) {
                    depth[at] = z;
                    pixels[at] = id;
                    visiblePlane[at] = plane;
                }
            }
    }

    void draw(
            GuiGraphics g,
            Set<Long> selected,
            Set<Long> preview,
            Hit hovered,
            Design design,
            String label,
            boolean showAll) {
        rebuild();
        g.enableScissor(x, y, x + w, y + h);
        g.fill(x, y, x + w, y + h, 0xff20282f);
        g.flush();
        var pose = g.pose();
        var mc = Minecraft.getInstance();
        updateMarkers(design, label, showAll);
        layoutGlyphs();
        for (int pass = 0; pass < (focus == null ? 1 : 2); pass++) {
            boolean foreground = pass == 1;
            if (foreground) {
                g.fill(x, y, x + w, y + h, 250, 0xab20282f);
                g.flush();
                RenderSystem.clear(org.lwjgl.opengl.GL11.GL_DEPTH_BUFFER_BIT, Minecraft.ON_OSX);
            }
            pose.pushPose();
            pose.translate(x + w * .5 + panX, y + h * .5 + panY, 100);
            pose.scale((float) scale, (float) -scale, (float) Math.min(scale, 120 / extent));
            pose.mulPose(Axis.XP.rotation((float) pitch));
            pose.mulPose(Axis.YP.rotation((float) -yaw));
            RenderSystem.enableDepthTest();
            // GUI Y points down. Mirroring Y also reverses the model winding.
            RenderSystem.disableCull();
            for (long id : positions) {
                if (focus != null && (id == focus) != foreground) continue;
                var pos = BlockPos.of(id);
                if (layer != null && pos.getY() != layer) continue;
                pose.pushPose();
                pose.translate(pos.getX() - originX, pos.getY() - originY, pos.getZ() - originZ);
                var state = models.get(id);
                var part = minerParts.get(id);
                if (part != null) {
                    var offset = part.master().subtract(pos);
                    pose.pushPose();
                    pose.translate(offset.getX(), offset.getY(), offset.getZ());
                    for (var q : part.quads()) q.draw(pose.last(), g.bufferSource());
                    pose.popPose();
                } else {
                    var data = mc.level.getModelDataManager().getAt(pos);
                    var entity = state.hasBlockEntity() ? mc.level.getBlockEntity(pos) : null;
                    var modelData = data == null ? ModelData.EMPTY : data;
                    if (state.getRenderShape() == net.minecraft.world.level.block.RenderShape.MODEL
                            && mc.level.getBlockState(pos).is(state.getBlock()))
                        modelData =
                                mc.getBlockRenderer()
                                        .getBlockModel(state)
                                        .getModelData(mc.level, pos, state, modelData);
                    var renderer =
                            entity != null
                                            && entity.getBlockState().is(state.getBlock())
                                            && !(cloche(state)
                                                    && state.getBlock()
                                                                    .getStateDefinition()
                                                                    .getProperty("multiblockslave")
                                                            instanceof BooleanProperty slave
                                                    && state.getValue(slave))
                                    ? mc.getBlockEntityRenderDispatcher().getRenderer(entity)
                                    : null;
                    if (renderer == null
                            || state.getRenderShape()
                                    != net.minecraft.world.level.block.RenderShape
                                            .ENTITYBLOCK_ANIMATED) {
                        mc.getBlockRenderer()
                                .renderSingleBlock(
                                        state,
                                        pose,
                                        g.bufferSource(),
                                        LightTexture.FULL_BRIGHT,
                                        OverlayTexture.NO_OVERLAY,
                                        modelData,
                                        null);
                    }
                    if (renderer != null)
                        renderer.render(
                                entity,
                                0,
                                pose,
                                g.bufferSource(),
                                LightTexture.FULL_BRIGHT,
                                OverlayTexture.NO_OVERLAY);
                }
                if (!state.getFluidState().isEmpty())
                    for (var q : fluidMesh(pos)) q.draw(pose.last(), g.bufferSource());
                pose.popPose();
            }
            g.flush();
            pose.popPose();
            RenderSystem.enableCull();
            drawMarks(g, selected, preview, hovered, foreground);
        }
        g.disableScissor();
    }

    private final Map<Hit, List<Mark>> markers = new HashMap<>();
    private long markerRevision = -1;
    private boolean markerAll;
    private String markerLabel;

    void updateMarkers(Design design, String label, boolean all) {
        if (markerRevision == design.faceRevision
                && markerAll == all
                && Objects.equals(markerLabel, label)) return;
        glyphLayoutDirty = true;
        markerRevision = design.faceRevision;
        markerLabel = label;
        markerAll = all;
        markers.clear();
        Collection<String> names =
                all ? design.labels.keySet() : label == null ? List.of() : List.of(label);
        for (String name : names) {
            var members = design.labels.getOrDefault(name, Set.of());
            design.labelFaces
                    .getOrDefault(name, Map.of())
                    .forEach(
                            (pos, sides) -> {
                                if (!members.contains(pos)) return;
                                sides.forEach(
                                        (side, types) ->
                                                new TreeMap<>(types)
                                                        .forEach(
                                                                (type, s) -> {
                                                                    if (s.flow()
                                                                            != Design.Flow.NONE)
                                                                        markers.computeIfAbsent(
                                                                                        new Hit(
                                                                                                pos,
                                                                                                side),
                                                                                        k ->
                                                                                                new ArrayList<>())
                                                                                .add(
                                                                                        new Mark(
                                                                                                name,
                                                                                                type,
                                                                                                s));
                                                                }));
                            });
        }
    }

    List<Mark> marks(Hit hit) {
        return markers.getOrDefault(hit, List.of());
    }

    private void layoutGlyphs() {
        rebuild();
        if (!glyphLayoutDirty) return;
        glyphLayoutDirty = false;
        glyphs.clear();
        for (Face f : iconPlanes.values()) {
            var active = marks(f.hit);
            if (active.isEmpty()) continue;
            int columns = Math.max(1, (int) Math.ceil(Math.sqrt(active.size()))),
                    rows = (active.size() + columns - 1) / columns;
            double step = Math.min(.40, .90 / Math.max(columns, rows)), size = step * .92;
            for (int i = 0; i < active.size(); i++) {
                var e = active.get(i);
                int inRow = Math.min(columns, active.size() - (i / columns) * columns);
                double cx = .5 + (i % columns - (inRow - 1) * .5) * step,
                        cy = .5 + (i / columns - (rows - 1) * .5) * step;
                glyphs.add(new Glyph(f, cx - size / 2, cy - size / 2, size, e));
            }
        }
    }

    Mark iconAt(Hit hit, double mx, double my) {
        layoutGlyphs();
        for (var glyph : glyphs) {
            var f = glyph.face;
            if (!f.hit.equals(hit)) continue;
            double ax = f.right.x - f.origin.x,
                    ay = f.right.y - f.origin.y,
                    bx = f.down.x - f.origin.x,
                    by = f.down.y - f.origin.y;
            double dx = mx - x - f.origin.x, dy = my - y - f.origin.y, det = ax * by - ay * bx;
            if (Math.abs(det) < .0001
                    || Math.min(Math.hypot(ax, ay), Math.hypot(bx, by)) * glyph.size < 4) continue;
            double u = (dx * by - dy * bx) / det, v = (ax * dy - ay * dx) / det;
            if (u >= glyph.u
                    && u <= glyph.u + glyph.size
                    && v >= glyph.v
                    && v <= glyph.v + glyph.size) return glyph.mark;
        }
        return null;
    }

    private void drawMarks(
            GuiGraphics g, Set<Long> selected, Set<Long> preview, Hit hovered, boolean foreground) {
        var shader = FaceMarks.shader();
        if (shader == null) return;
        var mesh = com.mojang.blaze3d.vertex.Tesselator.getInstance().getBuilder();
        mesh.begin(
                com.mojang.blaze3d.vertex.VertexFormat.Mode.QUADS,
                com.mojang.blaze3d.vertex.DefaultVertexFormat.POSITION_TEX_COLOR);
        var matrix = g.pose().last().pose();
        for (Face f : faces) {
            if (!visibleFaces.get(f.id) || focus != null && (f.hit.pos == focus) != foreground)
                continue;
            int tint =
                    preview.contains(f.hit.pos)
                            ? 0x748fe8af
                            : f.hit.equals(hovered)
                                    ? 0x68fff0b4
                                    : selected.contains(f.hit.pos) ? 0x334f9cd9 : 0;
            if (tint != 0) quad(mesh, matrix, f, 0, 0, 1, 1, 0, tint);
        }
        for (Glyph glyph : glyphs) {
            Face f = glyph.face;
            if (focus != null && (f.hit.pos == focus) != foreground) continue;
            int color =
                    switch (glyph.mark.setting.flow()) {
                        case BOTH -> 0xff953cd0;
                        case INPUT -> 0xffd6323d;
                        default -> 0xff2469d2;
                    };
            quad(
                    mesh,
                    matrix,
                    f,
                    glyph.u,
                    glyph.v,
                    glyph.u + glyph.size,
                    glyph.v + glyph.size,
                    FaceMarks.glyph(glyph.mark.type),
                    color);
        }
        var batch = mesh.endOrDiscardIfEmpty();
        if (batch == null) return;
        RenderSystem.enableDepthTest();
        RenderSystem.depthMask(false);
        RenderSystem.disableCull();
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.setShader(() -> shader);
        try {
            com.mojang.blaze3d.vertex.BufferUploader.drawWithShader(batch);
        } finally {
            RenderSystem.depthMask(true);
            RenderSystem.enableCull();
            RenderSystem.disableBlend();
            RenderSystem.disableDepthTest();
        }
    }

    private void quad(
            com.mojang.blaze3d.vertex.BufferBuilder mesh,
            org.joml.Matrix4f matrix,
            Face f,
            double left,
            double top,
            double right,
            double bottom,
            int glyph,
            int color) {
        vertex(mesh, matrix, f, left, top, 0, 0, glyph, color);
        vertex(mesh, matrix, f, right, top, 1, 0, glyph, color);
        vertex(mesh, matrix, f, right, bottom, 1, 1, glyph, color);
        vertex(mesh, matrix, f, left, bottom, 0, 1, glyph, color);
    }

    private void vertex(
            com.mojang.blaze3d.vertex.BufferBuilder mesh,
            org.joml.Matrix4f matrix,
            Face f,
            double u,
            double v,
            float textureU,
            float textureV,
            int glyph,
            int color) {
        Point a = f.origin, b = f.right, c = f.down;
        Point d = f.opposite;
        double uv = u * v;
        double px = a.x + (b.x - a.x) * u + (c.x - a.x) * v + (d.x + a.x - b.x - c.x) * uv;
        double py = a.y + (b.y - a.y) * u + (c.y - a.y) * v + (d.y + a.y - b.y - c.y) * uv;
        double pz = a.z + (b.z - a.z) * u + (c.z - a.z) * v + (d.z + a.z - b.z - c.z) * uv;
        float z = (float) (100 + pz * Math.min(scale, 120 / extent) + (glyph == 0 ? .02 : .04));
        mesh.vertex(matrix, (float) (x + px), (float) (y + py), z)
                .uv(glyph * 2 + textureU, textureV)
                .color(color)
                .endVertex();
    }
}
