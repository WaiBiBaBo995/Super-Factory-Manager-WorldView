package com.pureneko.sfmwv.client;

import static com.pureneko.sfmwv.client.DisplayNames.ui;

import static com.pureneko.sfmwv.Design.*;

import ca.teamdman.sfm.client.screen.ManagerScreen;

import com.pureneko.sfmwv.*;

import net.minecraft.Util;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.*;
import net.minecraft.client.gui.screens.*;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.block.Block;

import org.lwjgl.glfw.GLFW;

import java.util.*;
import java.util.stream.Stream;

final class EditorScreen extends EditorPanel {
    final ManagerScreen parent;
    final Scene scene;
    final Design design;
    final ProgramEditor program;
    private final WorldCanvas canvas;
    private final List<Integer> levels;
    private SimulationOverlay simulation;
    private final String original;
    private EditBox input;
    private String label, info = "";
    private boolean revealLabel, showAll;
    private int sidebarWidth;

    String currentLabel() {
        return label;
    }

    private record Click(String label, WorldCanvas.Hit hit, double x, double y, long at) {}

    private Click pending;
    private WorldCanvas.Hit tooltipFace;
    private int tooltipFirst, tooltipMax;
    private boolean second;
    private static final long DOUBLE_MS = 250;

    private boolean member(WorldCanvas.Hit hit) {
        return hit != null
                && label != null
                && design.labels.getOrDefault(label, Set.of()).contains(hit.pos());
    }

    private void finishClick() {
        if (pending == null) return;
        var c = pending;
        pending = null;
        if (c.label != null && c.hit != null && scene.blocks().get(c.hit.pos()).editable()) {
            var members = design.labels.get(c.label);
            members.add(c.hit.pos());
            info = ui("label.count", c.label, members.size());
        }
    }

    private final Map<WorldCanvas.Hit, String> resource = new HashMap<>();
    private int tagStart, press = -1;
    private long pressedAt;
    private double ax, ay, mx, my;
    private boolean remove, batch;
    private WorldCanvas.Hit anchor;
    private String pressedIconType;
    private static final long LONG_PRESS = 320;

    EditorScreen(ManagerScreen parent, FactoryServer.View view) {
        super(Component.translatable("sfmwv.open"));
        this.parent = parent;
        scene = view.scene();
        design = scene.design();
        original = JSON.toJson(design);
        program =
                new ProgramEditor(
                        scene.errors().isEmpty() ? scene.program() : "",
                        view.diskLabels(),
                        new ProgramEditor.Archive(scene.program(), design, scene.owners()));
        canvas = new WorldCanvas(scene);
        levels = canvas.levels();
        label = design.labels.keySet().stream().findFirst().orElse(null);
    }

    static Component txt(String text) {
        return Component.literal(text);
    }

    private Button button(int x, int y, int w, String text, Runnable action) {
        return addRenderableWidget(UiTheme.button(x, y, w, 18, txt(text), b -> action.run()));
    }

    @Override
    protected void init() {
        String draft = input == null ? "" : input.getValue();
        input =
                addRenderableWidget(
                        new EditBox(font, 8, 6, Math.min(160, width - 100), 17, txt(ui("label.name"))));
        input.setHint(txt(ui("label.hint")));
        input.setMaxLength(120);
        input.setValue(draft);
        button(input.getX() + input.getWidth() + 4, 5, 48, ui("label.add"), this::addLabel);
        var names = new ArrayList<>(design.labels.keySet());
        var widths =
                names.stream()
                        .mapToInt(
                                name ->
                                        net.minecraft.util.Mth.clamp(
                                                font.width(name) + 16, 36, 140))
                        .toArray();
        boolean overflow =
                Arrays.stream(widths).sum() + 3 * Math.max(0, names.size() - 1) > width - 12;
        int x = overflow ? 27 : 6, edge = overflow ? width - 28 : width - 6;
        int lastStart = names.size();
        int remaining = edge - x;
        while (lastStart > 0 && widths[lastStart - 1] <= remaining) {
            remaining -= widths[--lastStart] + 3;
        }
        tagStart =
                overflow
                        ? net.minecraft.util.Mth.clamp(
                                tagStart, 0, Math.max(0, Math.min(lastStart, names.size() - 1)))
                        : 0;
        if (overflow && revealLabel) {
            int index = names.indexOf(label);
            if (index >= 0) {
                tagStart = Math.min(tagStart, index);
                int used =
                        Arrays.stream(widths, tagStart, index + 1).sum() + 3 * (index - tagStart);
                while (used > edge - x && tagStart < index) used -= widths[tagStart++] + 3;
            }
        }
        revealLabel = false;
        if (overflow)
            button(
                                    6,
                                    27,
                                    18,
                                    "‹",
                                    () -> {
                                        tagStart--;
                                        rebuildWidgets();
                                    })
                            .active =
                    tagStart > 0;
        int i = tagStart;
        for (; i < names.size() && x + widths[i] <= edge; i++) {
            String name = names.get(i);
            var tag =
                    button(
                            x,
                            27,
                            widths[i],
                            font.plainSubstrByWidth(name, widths[i] - 8),
                            () -> {
                                label = name;
                                rebuildWidgets();
                            });
            tag.setTooltip(Tooltip.create(txt(name + " · " + design.labels.get(name).size())));
            if (name.equals(label)) UiTheme.select(tag);
            x += widths[i] + 3;
        }
        if (overflow)
            button(
                                    width - 25,
                                    27,
                                    19,
                                    "›",
                                    () -> {
                                        tagStart++;
                                        rebuildWidgets();
                                    })
                            .active =
                    i < names.size();
        if (simulation != null)
            for (var child : children()) if (child instanceof AbstractWidget w) w.active = false;
        sidebarWidth = Stream.of("editor.all_layers", "editor.all_configs_active",
                        "simulation.inventory", "simulation.flow", "simulation.pulse")
                .mapToInt(key -> font.width(ui(key)) + 6)
                .max()
                .orElse(60);
        sidebarWidth = Math.max(60, sidebarWidth);
        int sidebar = width - sidebarWidth - 6;
        button(sidebar, 52, sidebarWidth, ui("editor.all_layers"), () -> canvas.layer(null));
        int halfSidebar = (sidebarWidth - 4) / 2;
        button(sidebar, 74, halfSidebar, "−", () -> stepLayer(-1));
        button(sidebar + halfSidebar + 4, 74, halfSidebar, "＋", () -> stepLayer(1));
        button(
                7,
                height - 23,
                62,
                ui("editor.wiring"),
                () -> {
                    design.autoPair(scene::intervalFor);
                    minecraft.setScreen(new RoutesScreen(this));
                });
        button(
                72,
                height - 23,
                62,
                ui("editor.disk_code"),
                () -> minecraft.setScreen(new ReviewScreen(this, false)));
        String savePreview = ui("editor.save_preview");
        int saveWidth = Math.max(66, font.width(savePreview) + 6);
        button(
                width - saveWidth - 7,
                height - 23,
                saveWidth,
                savePreview,
                () -> minecraft.setScreen(new ReviewScreen(this, true)));
        if (simulation != null)
            for (var child : children())
                if (child instanceof AbstractWidget w && w.getY() == height - 23) w.active = false;
        button(sidebar, 112, sidebarWidth, ui("simulation.flow"), () -> startSimulation(false)).active =
                simulation == null;
        button(sidebar, 132, sidebarWidth, ui("simulation.inventory"), () -> startSimulation(true)).active =
                simulation == null;
        button(
                        sidebar,
                        152,
                        sidebarWidth,
                        ui(showAll ? "editor.all_configs_active" : "editor.all_configs"),
                        () -> {
                            showAll = !showAll;
                            rebuildWidgets();
                        })
                .setTooltip(Tooltip.create(txt(ui("editor.all_configs_tip"))));
        if (simulation != null) {
            button(sidebar, 172, sidebarWidth, ui("simulation.pulse"), () -> simulation.pulses++).active =
                    !simulation.stopped;
            button(
                    sidebar,
                    192,
                    28,
                    simulation.paused ? "▶" : "| |",
                    () -> {
                        simulation.togglePause();
                        rebuildWidgets();
                    });
            button(width - 36, 192, 30, ui("simulation.stop"), this::stopSimulation);
        }
        canvas.viewport(5, 48, width - sidebarWidth - 17, height - 84);
        if (!scene.errors().isEmpty()) info = ui("editor.syntax_error");
    }

    private void startSimulation(boolean inventory) {
        if (!scene.errors().isEmpty()) {
            info = EditorError.decode(scene.errors()).getString();
            return;
        }
        // Match the save preview's automatic pairing without changing the player's draft.
        var preview = JSON.fromJson(JSON.toJson(design), Design.class);
        preview.autoPair(scene::intervalFor);
        simulation = new SimulationOverlay(scene, canvas);
        press = -1;
        simulation.command(inventory ? "inventory" : "flow", preview, false);
        rebuildWidgets();
    }

    void receive(SimulationFrame frame) {
        if (simulation != null) simulation.accept(frame);
    }

    private void stopSimulation() {
        simulation.command("stop", null, false);
        simulation = null;
        rebuildWidgets();
    }

    private void addLabel() {
        String value = input.getValue().strip();
        if (!validLabel(value) || scene.owners().containsKey(value)) {
            info = ui("label.invalid");
            return;
        }
        design.labels.computeIfAbsent(value, k -> new LinkedHashSet<>());
        label = value;
        revealLabel = true;
        input.setValue("");
        rebuildWidgets();
    }

    private void stepLayer(int delta) {
        int at =
                canvas.layer == null
                        ? levels.indexOf(BlockPos.of(scene.manager()).getY())
                        : levels.indexOf(canvas.layer);
        canvas.layer(
                levels.get(
                        net.minecraft.util.Mth.clamp(
                                at + (canvas.layer == null ? 0 : delta), 0, levels.size() - 1)));
    }

    private List<String> types(WorldCanvas.Hit hit) {
        if (hit == null) return List.of();
        var options =
                new LinkedHashSet<>(
                        scene.blocks().get(hit.pos()).types().getOrDefault(hit.side(), List.of()));
        options.addAll(design.sides(label, hit.pos()).getOrDefault(hit.side(), Map.of()).keySet());
        return List.copyOf(options);
    }

    private String type(WorldCanvas.Hit hit) {
        var values = types(hit);
        String selected = resource.get(hit);
        return selected != null && values.contains(selected)
                ? selected
                : values.isEmpty() ? ITEM : values.get(0);
    }

    @Override
    public void render(GuiGraphics g, int x, int y, float dt) {
        mx = x;
        my = y;
        UiTheme.manager(g, 0, 0, width, height);
        UiTheme.inset(g, 4, 47, width - sidebarWidth - 15, height - 82, 0xff20282f);
        tooltipMax = 0;
        var hit = canvas.hit(x, y);
        boolean boxing = press == 0 && Util.getMillis() - pressedAt >= LONG_PRESS;
        canvas.draw(
                g,
                design.labels.getOrDefault(label, Set.of()),
                boxing ? canvas.rectangle(ax, ay, x, y) : Set.of(),
                hit,
                design,
                label,
                showAll);
        if (boxing)
            g.renderOutline(
                    (int) Math.min(ax, x),
                    (int) Math.min(ay, y),
                    (int) Math.abs(ax - x) + 1,
                    (int) Math.abs(ay - y) + 1,
                    0xff94e7ae);
        if (simulation != null) simulation.render(g, font, x, y, dt, width);
        super.render(g, x, y, dt);
        String layerText = canvas.layer == null ? ui("editor.layer_all") : "Y " + canvas.layer;
        g.drawString(
                font, layerText, width - 6 - (sidebarWidth + font.width(layerText)) / 2, 99, UiTheme.TEXT, false);
        g.drawString(
                font,
                font.plainSubstrByWidth(
                        simulation != null
                                ? simulation.status()
                                : info.isEmpty() ? ui("editor.controls") : info,
                        width - 12),
                7,
                height - 34,
                UiTheme.TEXT,
                false);
        if (simulation != null) {
            if (simulation.tooltip(g, font, x, y)) return;
            if (y >= height - 34 && y < height - 24) {
                g.renderTooltip(font, txt(simulation.status()), x, y);
                return;
            }
            if (!showAll) return;
        }
        if (hit != null && press < 0) {
            var node = scene.blocks().get(hit.pos());
            var lines = new ArrayList<Component>();
            lines.add(Block.stateById(node.state()).getBlock().getName());
            lines.add(
                    txt(
                            BlockPos.of(hit.pos()).toShortString()
                                    + " · "
                                    + DisplayNames.side(hit.side())));
            if (node.editable()) {
                var icon = canvas.iconAt(hit, x, y);
                if (icon != null) {
                    lines.clear();
                    lines.add(txt(markName(icon)));
                    for (var dir : List.of(Flow.INPUT, Flow.OUTPUT))
                        if (icon.setting().flow().includes(dir)) {
                            var f = icon.setting().filter(dir);
                            lines.add(
                                    txt(
                                            flowText(dir)
                                                    + " · "
                                                    + switch (f.mode()) {
                                                        case ALL -> ui("filter.all");
                                                        case ALLOW -> ui("filter.allow");
                                                        case DENY -> ui("filter.deny");
                                                    }
                                                    + (f.ids().isEmpty()
                                                            ? ""
                                                            : " · "
                                                                    + String.join(
                                                                            ", ",
                                                                            f.ids().stream()
                                                                                    .limit(3)
                                                                                    .toList())
                                                                    + (f.ids().size() > 3
                                                                            ? " … ("
                                                                                    + f.ids().size()
                                                                                    + ")"
                                                                            : ""))));
                        }
                } else if (showAll || member(hit)) {
                    for (var m : canvas.marks(hit)) lines.add(txt(markName(m)));
                    for (var m : canvas.marks(new WorldCanvas.Hit(hit.pos(), "default")))
                        lines.add(txt(DisplayNames.side("default") + " · " + markName(m)));
                }
                if (member(hit)) lines.addAll(candidateLines(hit));
            }
            if (!Objects.equals(tooltipFace, hit)) {
                tooltipFace = hit;
                tooltipFirst = 0;
            }
            int rows = Math.max(3, (height - 36) / (font.lineHeight + 2) - 1);
            if (lines.size() > rows) {
                tooltipMax = lines.size() - rows;
                tooltipFirst = net.minecraft.util.Mth.clamp(tooltipFirst, 0, tooltipMax);
                var page = new ArrayList<>(lines.subList(tooltipFirst, tooltipFirst + rows));
                page.add(
                        txt(
                                ui(
                                        member(hit) && simulation == null
                                                ? "editor.shift_scroll_tip" : "editor.scroll_tip",
                                        tooltipFirst + 1, tooltipFirst + rows, lines.size())));
                g.renderComponentTooltip(font, page, x, y);
            } else g.renderComponentTooltip(font, lines, x, y);
        }
    }

    List<Component> candidateLines(WorldCanvas.Hit hit) {
        String selected = type(hit);
        var lines = new ArrayList<Component>();
        for (String candidate : types(hit)) {
            var setting = design.get(label, hit.pos(), hit.side(), candidate);
            lines.add(
                    txt(
                            (candidate.equals(selected) ? "▶ " : "   ")
                                    + DisplayNames.type(candidate)
                                    + " · "
                                    + flowText(setting.flow())));
        }
        return lines;
    }

    private static String markName(WorldCanvas.Mark m) {
        return m.label()
                + " · "
                + DisplayNames.type(m.type())
                + " · "
                + flowText(m.setting().flow());
    }

    static String flowText(Flow flow) {
        return Component.translatable("sfmwv.flow." + flow.name().toLowerCase(Locale.ROOT))
                .getString();
    }

    @Override
    public boolean mouseClicked(double x, double y, int button) {
        var hit = canvas.inside(x, y) ? canvas.hit(x, y) : null;
        second =
                pending != null
                        && button == 0
                        && canvas.inside(x, y)
                        && !hasControlDown()
                        && !hasShiftDown()
                        && Util.getMillis() - pending.at <= DOUBLE_MS
                        && Math.hypot(x - pending.x, y - pending.y) <= 4
                        && (hit == null
                                ? pending.hit == null
                                : pending.hit != null && hit.pos() == pending.hit.pos());
        if (!second) finishClick();
        if (super.mouseClicked(x, y, button)) return true;
        if (!canvas.inside(x, y) || button > 2) return false;
        if (simulation != null && button != 2) return true;
        setFocused(null);
        press = button;
        pressedAt = Util.getMillis();
        ax = mx = x;
        ay = my = y;
        anchor = canvas.hit(x, y);
        var icon = button == 1 && anchor != null ? canvas.iconAt(anchor, x, y) : null;
        pressedIconType = icon == null ? null : icon.type();
        remove = hasShiftDown();
        batch = hasControlDown();
        return true;
    }

    @Override
    public boolean mouseDragged(double x, double y, int button, double dx, double dy) {
        mx = x;
        my = y;
        if (press == 2) {
            canvas.drag(dx, dy, hasShiftDown());
            return true;
        }
        return press >= 0 || super.mouseDragged(x, y, button, dx, dy);
    }

    @Override
    public void tick() {
        if (minecraft.player == null || minecraft.player.containerMenu != parent.getMenu()) {
            onLostMenu();
            return;
        }
        if (pending != null && (!second || press != 0) && Util.getMillis() - pending.at > DOUBLE_MS)
            finishClick();
        if (simulation != null) simulation.step();
        if (press == 1 && Util.getMillis() - pressedAt >= LONG_PRESS) openFilter();
    }

    private void onLostMenu() {
        minecraft.setScreen(null);
    }

    private void openFilter() {
        press = -1;
        if (anchor == null || types(anchor).isEmpty()) {
            info = ui("editor.no_resources");
            return;
        }
        if (!member(anchor)) {
            info = ui("label.assign_first");
            return;
        }
        var candidates = types(anchor);
        String filterType =
                pressedIconType != null && candidates.contains(pressedIconType)
                        ? pressedIconType
                        : type(anchor);
        minecraft.setScreen(
                new FilterScreen(this, anchor.pos(), anchor.side(), candidates, filterType, batch));
    }

    @Override
    public boolean mouseReleased(double x, double y, int button) {
        if (press != button) return super.mouseReleased(x, y, button);
        if (button == 1 && Util.getMillis() - pressedAt >= LONG_PRESS) {
            openFilter();
            return true;
        }
        press = -1;
        if (button == 2) return true;
        if (button == 0) {
            if (!batch
                    && !remove
                    && Util.getMillis() - pressedAt < LONG_PRESS
                    && Math.hypot(x - ax, y - ay) <= 4) {
                if (second && pending != null) {
                    pending = null;
                    second = false;
                    if (canvas.focus != null) canvas.focus(null);
                    else if (anchor != null && scene.blocks().get(anchor.pos()).editable())
                        canvas.focus(anchor.pos());
                    info = ui(canvas.focus == null ? "editor.unfocused" : "editor.focused");
                    return true;
                }
                pending = new Click(label, anchor, x, y, Util.getMillis());
                return true;
            }
            finishClick();
            if (label == null) {
                info = ui("label.required");
                return true;
            }
            Set<Long> targets;
            if (Util.getMillis() - pressedAt >= LONG_PRESS && Math.hypot(x - ax, y - ay) > 1)
                targets = canvas.rectangle(ax, ay, x, y);
            else if (anchor == null || !scene.blocks().get(anchor.pos()).editable()) return true;
            else
                targets =
                        batch
                                ? Design.contiguous(scene, anchor.pos(), canvas.layer)
                                : Set.of(anchor.pos());
            var members = design.labels.get(label);
            if (remove) targets.forEach(p -> design.unassign(label, p));
            else members.addAll(targets);
            info = ui("label.count", label, members.size());
        } else if (anchor != null && !types(anchor).isEmpty()) {
            if (!member(anchor)) {
                info = ui("label.assign_first");
                return true;
            }
            String type = type(anchor);
            var s = design.get(label, anchor.pos(), anchor.side(), type);
            var next = Flow.values()[(s.flow().ordinal() + 1) % Flow.values().length];
            if (batch) {
                int applied = 0;
                var members = design.labels.get(label);
                for (long pos : members) {
                    if (!scene.supports(pos, anchor.side(), type)) continue;
                    var current = design.get(label, pos, anchor.side(), type);
                    design.set(label, pos, anchor.side(), type, current.withFlow(next));
                    applied++;
                }
                info = ui("editor.batch_result", flowText(next), applied, members.size() - applied);
            } else {
                boolean supported = scene.supports(anchor.pos(), anchor.side(), type);
                if (!supported) next = Flow.NONE;
                design.set(label, anchor.pos(), "default", type, Setting.NONE);
                design.set(
                        label,
                        anchor.pos(),
                        anchor.side(),
                        type,
                        supported ? s.withFlow(next) : Setting.NONE);
                info = DisplayNames.type(type) + " · " + flowText(next);
            }
        }
        return true;
    }

    @Override
    public boolean mouseScrolled(double x, double y, double dx, double dy) {
        if (!canvas.inside(x, y)) return super.mouseScrolled(x, y, dx, dy);
        var hit = canvas.hit(x, y);
        if (tooltipMax > 0
                && !hasControlDown()
                && (hasShiftDown() || !member(hit) || simulation != null)
                && Objects.equals(hit, tooltipFace)) {
            tooltipFirst =
                    net.minecraft.util.Mth.clamp(tooltipFirst + (dy > 0 ? -1 : 1), 0, tooltipMax);
            return true;
        }
        if (pending != null) finishClick();
        var options = types(hit);
        if (simulation == null
                && member(hit)
                && !hasControlDown()
                && options.size() > 1
                && dy != 0) {
            resource.put(
                    hit,
                    options.get(
                            Math.floorMod(
                                    options.indexOf(type(hit)) + (dy > 0 ? -1 : 1),
                                    options.size())));
        } else canvas.zoom(dy);
        return true;
    }

    @Override
    public boolean keyPressed(int key, int scan, int modifiers) {
        if (key == GLFW.GLFW_KEY_ESCAPE && press >= 0) {
            press = -1;
            return true;
        }
        if (key == GLFW.GLFW_KEY_ENTER && input.isFocused()) {
            addLabel();
            return true;
        }
        return super.keyPressed(key, scan, modifiers);
    }

    @Override
    public void onClose() {
        finishClick();
        if (simulation != null) {
            stopSimulation();
            return;
        }
        if (original.equals(JSON.toJson(design))) minecraft.setScreen(parent);
        else
            minecraft.setScreen(
                    new ConfirmScreen(
                            ok -> minecraft.setScreen(ok ? parent : this),
                            txt(ui("editor.discard")),
                            txt(ui("editor.discard_detail"))));
    }
}
