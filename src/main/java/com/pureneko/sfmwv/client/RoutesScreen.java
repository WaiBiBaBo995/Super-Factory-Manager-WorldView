package com.pureneko.sfmwv.client;

import static com.pureneko.sfmwv.client.DisplayNames.ui;

import static com.pureneko.sfmwv.client.EditorScreen.txt;

import com.pureneko.sfmwv.Design.*;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;

import org.lwjgl.glfw.GLFW;

import java.util.*;

final class RoutesScreen extends EditorPanel {
    private final EditorScreen editor;
    private int group, first, from, to, type, selected = -1;
    private List<String> names, types;
    private String error = "";
    private EditBox interval;
    private final Button[] selectors = new Button[3];

    RoutesScreen(EditorScreen editor) {
        super(txt(ui("routes.title")));
        this.editor = editor;
    }

    private Button button(int x, int y, int w, String title, Runnable action) {
        return addRenderableWidget(UiTheme.button(x, y, w, 17, txt(title), b -> action.run()));
    }

    private List<Trigger> groups() {
        return editor.design.triggers;
    }

    private Trigger current() {
        return groups().get(group);
    }

    private String name(int index) {
        return names.isEmpty() ? ui("routes.choose_label") : names.get(index);
    }

    private void refresh() {
        editor.design.syncRoutes();
        rebuildWidgets();
    }

    private void openGroup(int index) {
        group = index;
        first = 0;
        selected = -1;
        error = "";
        refresh();
    }

    @Override
    protected void init() {
        names = List.copyOf(editor.design.labels.keySet());
        var options = new LinkedHashSet<>(editor.design.types());
        editor.scene.blocks().values().forEach(n -> n.types().values().forEach(options::addAll));
        types = List.copyOf(options);
        button(5, 22, 20, "‹", () -> openGroup(group - 1)).active = group > 0;
        button(28, 22, 20, "›", () -> openGroup(group + 1)).active = group + 1 < groups().size();
        button(
                51,
                22,
                55,
                ui("routes.add_trigger"),
                () -> {
                    var t = new Trigger();
                    t.ticks = editor.scene.interval();
                    groups().add(t);
                    openGroup(groups().size() - 1);
                });
        button(width - 50, height - 20, 45, ui("common.back"), this::onClose);
        if (groups().isEmpty()) return;
        var t = current();
        String triggerMode = ui(t.pulse ? "simulation.pulse" : "routes.timer");
        int triggerWidth = Math.max(76, font.width(triggerMode) + 6);
        button(
                109,
                22,
                triggerWidth,
                triggerMode,
                () -> {
                    t.pulse = !t.pulse;
                    error = "";
                    refresh();
                });
        if (!t.pulse) {
            interval = addRenderableWidget(new EditBox(font, 113 + triggerWidth, 22, 40, 16, txt(ui("routes.tick_interval"))));
            interval.setMaxLength(10);
            interval.setValue(Integer.toString(t.ticks));
            interval.setResponder(
                    v -> {
                        try {
                            int n = Integer.parseInt(v);
                            if (n < minimum()) throw new NumberFormatException();
                            t.ticks = n;
                            error = "";
                        } catch (NumberFormatException e) {
                            error = ui("routes.interval_error", minimum());
                        }
                    });
        }
        button(
                width - 62,
                22,
                57,
                ui("routes.remove_trigger"),
                () -> {
                    for (var row : t.steps) dismiss(row);
                    groups().remove(group);
                    openGroup(Math.max(0, group - 1));
                });
        int col = (width - 16) / 3;
        from = net.minecraft.util.Mth.clamp(from, 0, Math.max(0, names.size() - 1));
        to = net.minecraft.util.Mth.clamp(to, 0, Math.max(0, names.size() - 1));
        type = net.minecraft.util.Mth.clamp(type, 0, types.size() - 1);
        selectors[0] = button(5, 44, col, ui("routes.source", name(from)), () -> openChoices(0));
        selectors[1] = button(8 + col, 44, col, ui("routes.target", name(to)), () -> openChoices(1));
        selectors[2] =
                button(
                        11 + 2 * col,
                        44,
                        col,
                        ui("routes.type", DisplayNames.type(types.get(type))),
                        () -> openChoices(2));
        selectors[0].active = selectors[1].active = !names.isEmpty();
        button(
                                5,
                                64,
                                65,
                                ui("routes.add_route"),
                                () -> {
                                    var r =
                                            new Route(
                                                    name(from),
                                                    name(to),
                                                    types.get(type),
                                                    editor.scene.intervalFor(types.get(type)));
                                    t.steps.add(Step.line(r));
                                    editor.design.dismissedSuggestions.remove(r);
                                    selectLast();
                                })
                        .active =
                !names.isEmpty();
        button(
                73,
                64,
                75,
                "＋ FORGET",
                () -> {
                    t.steps.add(Step.forget(List.of()));
                    selectLast();
                });
        boolean picked = selected >= 0 && selected < t.steps.size();
        String forgetLabels = ui("routes.choose_forget_labels");
        button(
                                151,
                                64,
                                Math.max(76, font.width(forgetLabels) + 6),
                                forgetLabels,
                                () ->
                                        minecraft.setScreen(
                                                new ForgetLabels(t.steps.get(selected).forget())))
                        .active =
                picked && t.steps.get(selected).route() == null;
        int rows = Math.max(1, (height - 132) / 19);
        first = net.minecraft.util.Mth.clamp(first, 0, Math.max(0, t.steps.size() - rows));
        for (int i = first; i < Math.min(t.steps.size(), first + rows); i++) {
            int at = i;
            var row = t.steps.get(i);
            var r = row.route();
            String title =
                    r == null
                            ? "FORGET  "
                                    + (row.forget().isEmpty()
                                            ? ui("routes.all_sources")
                                            : String.join(", ", row.forget()))
                            : r.from() + " → " + r.to() + "  [" + DisplayNames.type(r.type()) + "]";
            var step =
                    button(
                            5,
                            84 + 19 * (i - first),
                            width - 10,
                            (i + 1) + ".  " + title,
                            () -> {
                                selected = at;
                                refresh();
                            });
            if (i == selected) UiTheme.select(step);
        }
        int y = height - 41;
        button(5, y, 40, ui("routes.up"), () -> move(-1)).active = picked && selected > 0;
        button(48, y, 40, ui("routes.down"), () -> move(1)).active = picked && selected + 1 < t.steps.size();
        button(91, y, 57, ui("routes.prev_trigger"), () -> transfer(-1)).active = picked && group > 0;
        button(151, y, 57, ui("routes.next_trigger"), () -> transfer(1)).active = picked && group + 1 < groups().size();
        button(
                                211,
                                y,
                                42,
                                ui("common.remove"),
                                () -> {
                                    dismiss(t.steps.remove(selected));
                                    selected = -1;
                                    refresh();
                                })
                        .active =
                picked;
    }

    private int minimum() {
        return editor.scene.minimumTicks(current());
    }

    private void dismiss(Step row) {
        if (row.route() != null) {
            Route r = row.route();
            editor.design.dismissedSuggestions.add(
                    new Route(r.from(), r.to(), r.type(), editor.scene.intervalFor(r.type())));
        }
    }

    private void selectLast() {
        selected = current().steps.size() - 1;
        first = Math.max(0, selected - Math.max(1, (height - 132) / 19) + 1);
        refresh();
    }

    private void move(int delta) {
        Collections.swap(current().steps, selected, selected + delta);
        selected += delta;
        first = Math.min(first, selected);
        if (selected >= first + Math.max(1, (height - 132) / 19)) first++;
        refresh();
    }

    private void transfer(int delta) {
        var row = current().steps.remove(selected);
        group += delta;
        current().steps.add(row);
        selectLast();
    }

    @Override
    public boolean mouseScrolled(double x, double y, double dx, double dy) {
        first += dy > 0 ? -1 : 1;
        refresh();
        return true;
    }

    @Override
    public void render(GuiGraphics g, int x, int y, float dt) {
        UiTheme.manager(g, 0, 0, width, height);
        g.drawString(
                font,
                groups().isEmpty()
                        ? ui("routes.empty")
                        : ui("routes.group", group + 1, groups().size()),
                7,
                7,
                UiTheme.TEXT,
                false);
        String warning = error;
        if (!groups().isEmpty() && !current().pulse && current().ticks < minimum())
            warning = ui("routes.interval_minimum", minimum());
        g.drawString(font, warning, 7, height - 16, UiTheme.ERROR, false);
        super.render(g, x, y, dt);
    }

    @Override
    public void onClose() {
        minecraft.setScreen(editor);
    }

    private void openChoices(int kind) {
        if (kind != 2 && names.isEmpty()) return;
        setFocused(null);
        minecraft.setScreen(new Choices(kind));
    }

    /** A modal dropdown keeps search, scrolling and dismissal away from the route controls. */
    private final class Choices extends EditorPanel {
        private static final int ROW = 18;
        private final int kind, chosen;
        private final List<String> values;
        private final List<Button> rows = new ArrayList<>();
        private List<Integer> matches;
        private EditBox search;
        private int left, top, panelWidth, panelHeight, count, offset, cursor;

        Choices(int kind) {
            super(txt(kind == 0 ? ui("routes.choose_source") : ui(kind == 1 ? "routes.choose_target" : "routes.choose_type")));
            this.kind = kind;
            values = kind == 2 ? types : names;
            chosen = kind == 0 ? from : kind == 1 ? to : type;
        }

        private String display(int index) {
            return kind == 2 ? DisplayNames.type(values.get(index)) : values.get(index);
        }

        @Override
        protected void init() {
            if (RoutesScreen.this.width != width || RoutesScreen.this.height != height)
                RoutesScreen.this.resize(minecraft, width, height);
            rows.clear();
            var anchor = selectors[kind];
            panelWidth = Math.min(width - 10, Math.max(160, anchor.getWidth()));
            left = net.minecraft.util.Mth.clamp(anchor.getX(), 5, width - panelWidth - 5);
            top = anchor.getY() + anchor.getHeight() + 1;
            count = Math.min(Math.min(8, values.size()), Math.max(1, (height - top - 32) / ROW));
            panelHeight = 28 + count * ROW;
            top = Math.max(5, Math.min(top, height - panelHeight - 5));
            matches = new ArrayList<>();
            for (int i = 0; i < values.size(); i++) matches.add(i);
            cursor = chosen;
            offset =
                    net.minecraft.util.Mth.clamp(
                            chosen - count / 2, 0, Math.max(0, matches.size() - count));
            search =
                    addRenderableWidget(
                            new EditBox(font, left + 5, top + 5, panelWidth - 10, 16, txt(ui("routes.search"))));
            search.setMaxLength(256);
            search.setHint(txt(ui("routes.search_hint")));
            search.setResponder(
                    query -> {
                        String needle = query.toLowerCase(Locale.ROOT);
                        matches = new ArrayList<>();
                        for (int i = 0; i < values.size(); i++)
                            if (display(i).toLowerCase(Locale.ROOT).contains(needle)
                                    || values.get(i).toLowerCase(Locale.ROOT).contains(needle))
                                matches.add(i);
                        offset = cursor = 0;
                        rebuildRows();
                    });
            setInitialFocus(search);
            rebuildRows();
        }

        private void rebuildRows() {
            rows.forEach(this::removeWidget);
            rows.clear();
            offset = net.minecraft.util.Mth.clamp(offset, 0, Math.max(0, matches.size() - count));
            for (int i = offset; i < Math.min(matches.size(), offset + count); i++) {
                int index = matches.get(i);
                var row =
                        addRenderableWidget(
                                UiTheme.button(
                                        left + 4,
                                        top + 24 + ROW * (i - offset),
                                        panelWidth - 10,
                                        ROW - 1,
                                        txt(display(index)),
                                        b -> choose(index)));
                if (index == chosen) {
                    UiTheme.select(row);
                    row.active = true;
                }
                rows.add(row);
            }
        }

        private void choose(int index) {
            if (kind == 0) from = index;
            else if (kind == 1) to = index;
            else type = index;
            editor.design.syncRoutes();
            onClose();
        }

        private boolean inside(double x, double y) {
            return x >= left && x < left + panelWidth && y >= top && y < top + panelHeight;
        }

        @Override
        public boolean mouseClicked(double x, double y, int button) {
            if (button == 0)
                for (int i = 0; i < selectors.length; i++)
                    if (selectors[i].active && selectors[i].isMouseOver(x, y)) {
                        if (i == kind) onClose();
                        else openChoices(i);
                        return true;
                    }
            if (!inside(x, y)) onClose();
            else super.mouseClicked(x, y, button);
            return true;
        }

        @Override
        public boolean mouseScrolled(double x, double y, double dx, double dy) {
            if (inside(x, y) && dy != 0) {
                offset += dy > 0 ? -1 : 1;
                rebuildRows();
            }
            return true;
        }

        @Override
        public boolean keyPressed(int key, int scan, int modifiers) {
            if (key == GLFW.GLFW_KEY_UP || key == GLFW.GLFW_KEY_DOWN) {
                if (!matches.isEmpty()) {
                    cursor =
                            net.minecraft.util.Mth.clamp(
                                    cursor + (key == GLFW.GLFW_KEY_DOWN ? 1 : -1),
                                    0,
                                    matches.size() - 1);
                    if (cursor < offset) offset = cursor;
                    if (cursor >= offset + count) offset = cursor - count + 1;
                    rebuildRows();
                }
                return true;
            }
            if (key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER) {
                if (!matches.isEmpty()) choose(matches.get(cursor));
                return true;
            }
            return super.keyPressed(key, scan, modifiers);
        }

        @Override
        public void render(GuiGraphics g, int x, int y, float dt) {
            RoutesScreen.this.render(g, -10000, -10000, dt);
            g.pose().pushPose();
            g.pose().translate(0, 0, 400);
            UiTheme.manager(g, left, top, panelWidth, panelHeight);
            super.render(g, x, y, dt);
            if (matches.isEmpty())
                g.drawString(font, ui("routes.no_matches"), left + 7, top + 28, UiTheme.MUTED, false);
            if (cursor >= offset && cursor < offset + rows.size())
                g.renderOutline(
                        left + 4,
                        top + 24 + ROW * (cursor - offset),
                        panelWidth - 10,
                        ROW - 1,
                        0xff838383);
            if (matches.size() > count) {
                int track = count * ROW;
                int thumb = Math.max(8, track * count / matches.size());
                int y0 = top + 24 + (track - thumb) * offset / (matches.size() - count);
                g.fill(
                        left + panelWidth - 5,
                        top + 24,
                        left + panelWidth - 3,
                        top + 24 + track,
                        0xff747474);
                g.fill(left + panelWidth - 5, y0, left + panelWidth - 3, y0 + thumb, 0xffdddddd);
            }
            for (int i = 0; i < rows.size(); i++) {
                int index = matches.get(offset + i);
                if (rows.get(i).isMouseOver(x, y)) {
                    var lines = new ArrayList<net.minecraft.network.chat.Component>();
                    lines.add(txt(display(index)));
                    if (kind == 2 && !display(index).equals(values.get(index)))
                        lines.add(txt(values.get(index)));
                    g.renderComponentTooltip(font, lines, x, y);
                    break;
                }
            }
            g.pose().popPose();
        }

        @Override
        public void onClose() {
            minecraft.setScreen(RoutesScreen.this);
        }
    }

    private final class ForgetLabels extends EditorPanel {
        private final Set<String> chosen;
        private int top;

        ForgetLabels(List<String> initial) {
            super(txt(ui("routes.forget")));
            chosen = new LinkedHashSet<>(initial);
        }

        @Override
        protected void init() {
            int count = Math.max(1, (height - 58) / 18);
            top = net.minecraft.util.Mth.clamp(top, 0, Math.max(0, names.size() - count));
            for (int i = top; i < Math.min(names.size(), top + count); i++) {
                String n = names.get(i);
                addRenderableWidget(
                        UiTheme.button(
                                6,
                                25 + 18 * (i - top),
                                width - 12,
                                17,
                                txt((chosen.contains(n) ? "☑ " : "□ ") + n),
                                b -> {
                                    if (!chosen.remove(n)) chosen.add(n);
                                    rebuildWidgets();
                                }));
            }
            addRenderableWidget(
                    UiTheme.button(
                            width - 64,
                            height - 22,
                            58,
                            18,
                            txt(ui("common.apply")),
                            b -> {
                                current().steps.set(selected, Step.forget(List.copyOf(chosen)));
                                onClose();
                            }));
        }

        @Override
        public void render(GuiGraphics g, int x, int y, float dt) {
            UiTheme.manager(g, 0, 0, width, height);
            g.drawString(font, ui("routes.forget_hint"), 6, 7, UiTheme.TEXT, false);
            super.render(g, x, y, dt);
        }

        @Override
        public boolean mouseScrolled(double x, double y, double dx, double dy) {
            top += dy > 0 ? -1 : 1;
            rebuildWidgets();
            return true;
        }

        @Override
        public void onClose() {
            minecraft.setScreen(RoutesScreen.this);
        }
    }
}
