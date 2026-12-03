package com.pureneko.sfmwv.client;

import static com.pureneko.sfmwv.client.DisplayNames.ui;

import static com.pureneko.sfmwv.SimulationFrame.*;

import com.pureneko.sfmwv.*;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.core.*;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.Vec3;

import java.util.*;

final class SimulationOverlay {
    private record Ends(Port source, Port target) {}

    private final Map<Ends, List<Vec3>> paths = new HashMap<>();
    private final Design.Scene scene;
    private final WorldCanvas canvas;
    final Deque<Line> history = new ArrayDeque<>(), queue = new ArrayDeque<>();
    final String id = UUID.randomUUID().toString();
    long tick, due = Long.MAX_VALUE, clock;
    boolean waiting = true, paused, stopped;
    int pulses;
    private static final double BLOCKS_PER_SECOND = 2.6;
    private long started, pausedAt;
    private double duration;
    private final Map<Route, Integer> colors = new LinkedHashMap<>();
    private final Map<Segment, List<Route>> lanes = new HashMap<>();

    private record Route(String from, String fromSide, String to, String toSide, String type) {
        static Route of(Move m) {
            return new Route(
                    m.sourceLabel(), m.from().side(), m.targetLabel(), m.to().side(), m.type());
        }
    }

    private record Segment(Vec3 a, Vec3 b) {
        static boolean forward(Vec3 a, Vec3 b) {
            return a.x != b.x ? a.x < b.x : a.y != b.y ? a.y < b.y : a.z < b.z;
        }

        static Segment of(Vec3 a, Vec3 b) {
            return forward(a, b) ? new Segment(a, b) : new Segment(b, a);
        }
    }

    private List<Vec3> path(Move move) {
        return paths.computeIfAbsent(new Ends(move.from(), move.to()), this::path);
    }

    private double seconds() {
        return ((paused ? pausedAt : System.nanoTime()) - started) * 1e-9;
    }

    void togglePause() {
        long now = System.nanoTime();
        if (paused) started += now - pausedAt;
        else pausedAt = now;
        paused = !paused;
    }

    private int routeColor(Route route) {
        int hash = route.hashCode();
        hash ^= hash >>> 16;
        hash *= 0x7feb352d;
        hash ^= hash >>> 15;
        hash *= 0x846ca68b;
        hash ^= hash >>> 16;
        double hue = Integer.toUnsignedLong(hash) * 0x1.0p-32;
        int color = 0;
        for (int attempt = 0; attempt < 32; attempt++, hue = (hue + .61803398875) % 1) {
            color = 0xff000000 | net.minecraft.util.Mth.hsvToRgb((float) hue, .70f, 1);
            boolean distinct = true;
            for (int used : colors.values()) {
                int r = (color >> 16 & 255) - (used >> 16 & 255),
                        g = (color >> 8 & 255) - (used >> 8 & 255),
                        b = (color & 255) - (used & 255);
                if (r * r + g * g + b * b < 1500) {
                    distinct = false;
                    break;
                }
            }
            if (distinct) break;
        }
        return color;
    }

    private record Offset(double x, double y) {}

    private Offset laneOffset(Vec3 a, Vec3 b, Route route) {
        var start = canvas.screen(a);
        var end = canvas.screen(b);
        var slots = lanes.get(Segment.of(a, b));
        double dx = end.x() - start.x(), dy = end.y() - start.y(), len = Math.hypot(dx, dy);
        double shift =
                (slots.indexOf(route) - (slots.size() - 1) * .5)
                        * 3.3
                        * (Segment.forward(a, b) ? 1 : -1);
        return len == 0 ? new Offset(0, 0) : new Offset(-dy / len * shift, dx / len * shift);
    }

    private void prepare(Line line) {
        lanes.clear();
        duration = .25;
        started = System.nanoTime();
        for (var m : line.moves()) {
            Route route = Route.of(m);
            colors.computeIfAbsent(route, this::routeColor);
            var nodes = path(m);
            double distance = 0;
            for (int i = 1; i < nodes.size(); i++) {
                var a = nodes.get(i - 1);
                var b = nodes.get(i);
                distance += a.distanceTo(b);
                var list = lanes.computeIfAbsent(Segment.of(a, b), k -> new ArrayList<>());
                if (!list.contains(route)) list.add(route);
            }
            duration = Math.max(duration, distance / BLOCKS_PER_SECOND);
        }
    }

    private String failure = "", status = ui("simulation.reading");

    SimulationOverlay(Design.Scene scene, WorldCanvas canvas) {
        this.scene = scene;
        this.canvas = canvas;
    }

    String status() {
        return status;
    }

    void command(String action, Design draft, boolean pulse) {
        Wire.request(
                action,
                Design.JSON.toJson(
                        new Command(scene.menu(), scene.token(), id, clock, pulse, draft)));
    }

    void accept(SimulationFrame frame) {
        if (!id.equals(frame.id())) return;
        waiting = false;
        tick = clock = frame.tick();
        due = frame.nextTick();
        queue.addAll(frame.lines());
        failure = EditorError.decode(frame.error()).getString();
        if (history.isEmpty())
            status = ui(due == Long.MAX_VALUE ? "simulation.wait_pulse" : "simulation.wait_trigger");
    }

    void step() {
        if (paused || waiting || stopped) return;
        if (seconds() < duration) return;
        if (!queue.isEmpty()) {
            Line line = queue.removeFirst();
            history.addLast(line);
            while (history.size() > 5) history.removeFirst();
            prepare(line);
            status = "t=" + tick + (line.note().isEmpty() ? "" : " · " + ui(line.note()));
            return;
        }
        if (!failure.isEmpty()) {
            status = failure;
            stopped = true;
            return;
        }
        clock++;
        if (clock >= due || pulses > 0) {
            waiting = true;
            command("advance", null, pulses > 0);
            if (pulses > 0) pulses--;
        }
    }

    private static Direction dir(String name) {
        return switch (name) {
            case "top" -> Direction.UP;
            case "bottom" -> Direction.DOWN;
            case "default" -> null;
            default -> Direction.byName(name);
        };
    }

    private static Vec3 point(Port p) {
        Vec3 center = Vec3.atCenterOf(BlockPos.of(p.pos()));
        Direction d = dir(p.side());
        return d == null
                ? center
                : center.add(new Vec3(d.getStepX(), d.getStepY(), d.getStepZ()).scale(.495));
    }

    private boolean cable(BlockPos p) {
        var n = scene.blocks().get(p.asLong());
        return n != null && !n.editable();
    }

    private List<BlockPos> adjacent(Port port) {
        List<BlockPos> nodes = new ArrayList<>();
        var pos = BlockPos.of(port.pos());
        Direction face = dir(port.side());
        if (face != null && cable(pos.relative(face))) nodes.add(pos.relative(face));
        for (Direction d : Direction.values())
            if (d != face && cable(pos.relative(d))) nodes.add(pos.relative(d));
        return nodes;
    }

    private List<Vec3> path(Ends ends) {
        var goals = new HashSet<>(adjacent(ends.target));
        var starts = adjacent(ends.source);
        var queue = new ArrayDeque<>(starts);
        Map<BlockPos, BlockPos> parent = new HashMap<>();
        for (var p : starts) parent.put(p, null);
        while (!queue.isEmpty()) {
            var p = queue.removeFirst();
            if (goals.contains(p)) {
                var path = new ArrayList<Vec3>();
                path.add(point(ends.target));
                for (var at = p; at != null; at = parent.get(at)) path.add(Vec3.atCenterOf(at));
                path.add(point(ends.source));
                Collections.reverse(path);
                return List.copyOf(path);
            }
            for (var d : Direction.values()) {
                var n = p.relative(d);
                if (!parent.containsKey(n) && cable(n)) {
                    queue.add(n);
                    parent.put(n, p);
                }
            }
        }
        return List.of();
    }

    private boolean visible(Vec3 p) {
        return canvas.layer == null || Math.floor(p.y) == canvas.layer;
    }

    private void dot(GuiGraphicsExtractor g, Vec3 p, int color, int radius) {
        if (!visible(p)) return;
        var q = canvas.screen(p);
        int x = (int) q.x(), y = (int) q.y();
        g.fill(x - radius, y - radius, x + radius + 1, y + radius + 1, color);
    }

    private List<Component> tooltip = List.of();

    void render(
            GuiGraphicsExtractor g, Font font, int mouseX, int mouseY, float partial, int width) {
        tooltip = List.of();
        canvas.clip(g);
        g.pose().pushMatrix();
        g.nextStratum();
        if (!history.isEmpty()) {
            Line active = history.getLast();
            for (Port p : active.highlights())
                dot(g, point(p), active.note().equals(Line.DESTINATION_FULL) ? 0xfff09a44 : 0xff75ef5e, 3);
            for (var move : active.moves()) {
                var nodes = path(move);
                if (nodes.size() < 2) continue;
                Route route = Route.of(move);
                int color = colors.get(route);
                double remaining = Math.max(0, seconds() * BLOCKS_PER_SECOND);
                double iconX = 0, iconY = 0;
                boolean located = false, visibleIcon = false;
                for (int i = 1; i < nodes.size(); i++) {
                    Vec3 a = nodes.get(i - 1), b = nodes.get(i);
                    var start = canvas.screen(a);
                    var end = canvas.screen(b);
                    var offset = laneOffset(a, b, route);
                    var prev = i == 1 ? offset : laneOffset(nodes.get(i - 2), a, route);
                    var next =
                            i == nodes.size() - 1 ? offset : laneOffset(b, nodes.get(i + 1), route);
                    double ox = (offset.x + prev.x) * .5, oy = (offset.y + prev.y) * .5;
                    double dx = end.x() + (offset.x + next.x) * .5 - start.x() - ox,
                            dy = end.y() + (offset.y + next.y) * .5 - start.y() - oy;
                    double distance = a.distanceTo(b);
                    if (!located && (remaining <= distance || i == nodes.size() - 1)) {
                        double f = distance == 0 ? 1 : Math.min(1, remaining / distance);
                        iconX = start.x() + dx * f + ox;
                        iconY = start.y() + dy * f + oy;
                        visibleIcon = visible(a.lerp(b, f));
                        located = true;
                    }
                    remaining -= distance;
                    double low = 0, high = 1;
                    if (canvas.layer != null) {
                        if (a.y == b.y) {
                            if (!visible(a)) continue;
                        } else {
                            double t0 = (canvas.layer - a.y) / (b.y - a.y),
                                    t1 = (canvas.layer + 1. - a.y) / (b.y - a.y);
                            low = Math.max(0, Math.min(t0, t1));
                            high = Math.min(1, Math.max(t0, t1));
                            if (low >= high) continue;
                            if (low > 0 || high < 1) {
                                double t = low > 0 ? low : high;
                                g.text(
                                        font,
                                        b.y > a.y ? "↑" : "↓",
                                        (int) (start.x() + dx * t + ox),
                                        (int) (start.y() + dy * t + oy),
                                        color);
                            }
                        }
                    }
                    arrow(
                            g,
                            start.x() + dx * low + ox,
                            start.y() + dy * low + oy,
                            dx * (high - low),
                            dy * (high - low),
                            color);
                }
                if (!visibleIcon) continue;
                double x = iconX - 8, y = iconY - 8;
                g.pose().pushMatrix();
                g.pose().translate((float) x, (float) y);
                Component title;
                if (move.type().equals("sfm:forge_energy")) {
                    title = Component.literal(DisplayNames.type(move.type()));
                    g.text(font, "⚡", 4, 3, 0xffffdb46);
                } else if (move.resource().isEmpty()) {
                    title = Component.literal(DisplayNames.type(move.type()));
                    drawTypeIcon(g, 0, 0, move.type());
                } else title = FilterIcons.draw(g, 0, 0, move.type(), move.resource());
                g.pose().popMatrix();
                if (mouseX >= x && mouseX < x + 16 && mouseY >= y && mouseY < y + 16)
                    tooltip =
                            List.of(
                                    title,
                                    Component.literal(
                                            move.amount() < 0
                                                    ? ui("simulation.possible_flow")
                                                    : DisplayNames.type(move.type())
                                                            + " × "
                                                            + move.amount()),
                                    Component.literal(
                                            move.sourceLabel()
                                                    + " "
                                                    + describe(move.from())
                                                    + " → "
                                                    + move.targetLabel()
                                                    + " "
                                                    + describe(move.to())));
            }
        }
        g.nextStratum();
        int y = 52;
        for (Line line : history) {
            boolean active = line == history.peekLast();
            String text = line.number() + "  " + line.text();
            g.text(
                    font,
                    font.plainSubstrByWidth(text, width - 90),
                    9,
                    y,
                    active ? 0xff63ff65 : 0x98dee3e6,
                    true);
            y += 10;
        }
        g.pose().popMatrix();
        g.disableScissor();
    }

    private void arrow(
            GuiGraphicsExtractor g, double x, double y, double dx, double dy, int color) {
        float length = (float) Math.hypot(dx, dy);
        if (length < .15) return;
        var pose = g.pose();
        pose.pushMatrix();
        pose.translate((float) x, (float) y);
        pose.rotate((float) Math.atan2(dy, dx));
        pose.pushMatrix();
        pose.scale(length, .95f);
        g.fill(0, -1, 1, 1, color);
        pose.popMatrix();
        if (length >= 5) {
            int count = Math.max(1, (int) (length / 22));
            float wing = Math.min(4, length * .3f);
            for (int i = 0; i < count; i++)
                for (int sign : new int[] {-1, 1}) {
                    pose.pushMatrix();
                    pose.translate((float) (length * (i + .65) / count), 0);
                    pose.rotate(sign * .55f);
                    pose.scale(wing, .8f);
                    g.fill(-1, -1, 0, 1, color);
                    pose.popMatrix();
                }
        }
        pose.popMatrix();
    }

    private static String describe(Port p) {
        return BlockPos.of(p.pos()).toShortString() + " " + DisplayNames.side(p.side());
    }

    boolean tooltip(GuiGraphicsExtractor g, Font f, int x, int y) {
        if (tooltip.isEmpty()) return false;
        g.setComponentTooltipForNextFrame(f, tooltip, x, y);
        return true;
    }

    private static void drawTypeIcon(GuiGraphicsExtractor g, int x, int y, String type) {
        var item =
                switch (type) {
                    case "sfm:item" -> net.minecraft.world.item.Items.CHEST;
                    case "sfm:fluid" -> net.minecraft.world.item.Items.BUCKET;
                    default -> net.minecraft.world.item.Items.GLASS_BOTTLE;
                };
        g.item(new net.minecraft.world.item.ItemStack(item), x, y);
    }
}
