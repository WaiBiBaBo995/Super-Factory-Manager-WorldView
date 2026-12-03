package com.pureneko.sfmwv.client;

import static com.pureneko.sfmwv.client.DisplayNames.ui;

import static com.pureneko.sfmwv.client.EditorScreen.txt;

import ca.teamdman.sfm.common.registry.registration.SFMResourceTypes;
import ca.teamdman.sfm.common.resourcetype.ResourceType;

import com.pureneko.sfmwv.Design;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.renderer.Rect2i;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.capabilities.ItemCapability;

import java.util.*;

public final class FilterScreen extends EditorPanel {
    private final EditorScreen editor;
    private final String label;
    private Design.Flow tab = Design.Flow.INPUT;
    private final long pos;
    private final String side;
    private final List<String> types;
    private String type, info = "";
    private final boolean bulk;
    private final Map<Design.Flow, Design.Filter> drafts = new EnumMap<>(Design.Flow.class);
    private List<Long> changes = List.of();
    private int eligible;
    private Identifier backdrop;
    private int backdropWidth, backdropHeight, captureGeneration;
    private boolean capturePending, backdropPrimed, panelReady;

    public boolean showsPanel() {
        return panelReady;
    }

    private int offset;
    private static final int ROW_HEIGHT = 18;
    private List<String> choices = List.of();

    FilterScreen(EditorScreen editor, long pos, String side, List<String> types, String type) {
        this(editor, pos, side, types, type, false);
    }

    FilterScreen(
            EditorScreen editor,
            long pos,
            String side,
            List<String> types,
            String type,
            boolean bulk) {
        super(txt(ui(bulk ? "filter.batch" : "filter.face")));
        this.bulk = bulk;
        this.editor = editor;
        this.label = editor.currentLabel();
        this.pos = pos;
        this.side = side;
        this.types = types;
        this.type = type;
    }

    public int panelWidth() {
        return Math.min(bulk ? 246 : 196, Math.max(170, width - 84));
    }

    public int left() {
        return Math.max(3, (width - panelWidth()) / 2 - 24);
    }

    public int top() {
        return Math.max(3, (height - panelHeight()) / 2);
    }

    public int panelHeight() {
        return Math.min(bulk ? 244 : 220, height - 6);
    }

    private int inventoryY() {
        return top() + panelHeight() - 81;
    }

    public Rect2i dropArea() {
        return new Rect2i(
                left() + 4,
                top() + 45 + headerExtra() + tabHeight(),
                panelWidth() - 8,
                Math.max(17, inventoryY() - top() - 60 - headerExtra() - tabHeight()));
    }

    private Design.Setting config() {
        return editor.design.get(label, pos, side, type);
    }

    private int headerExtra() {
        return bulk ? 24 : 0;
    }

    private int tabHeight() {
        return config().flow() == Design.Flow.BOTH || bulk && config().flow() == Design.Flow.NONE
                ? 19
                : 0;
    }

    private Design.Flow direction() {
        return tabHeight() != 0
                ? tab
                : config().flow() == Design.Flow.OUTPUT ? Design.Flow.OUTPUT : Design.Flow.INPUT;
    }

    private Design.Filter setting() {
        return drafts.getOrDefault(direction(), config().filter(direction()));
    }

    private void setting(Design.Mode mode, List<String> ids) {
        var filter = new Design.Filter(mode, List.copyOf(ids));
        if (bulk) drafts.put(direction(), filter);
        else editor.design.set(label, pos, side, type, config().withFilter(direction(), filter));
    }

    private void countTargets() {
        var changed = new ArrayList<Long>();
        eligible = 0;
        var draft = setting();
        var ids = Set.copyOf(draft.ids());
        for (long target : editor.design.labels.get(label)) {
            var setting = editor.design.get(label, target, side, type);
            if (!editor.scene.supports(target, side, type) || !setting.flow().includes(direction()))
                continue;
            eligible++;
            var previous = setting.filter(direction());
            if (previous.mode() != draft.mode() || !ids.equals(Set.copyOf(previous.ids())))
                changed.add(target);
        }
        changes = List.copyOf(changed);
    }

    private void apply() {
        var draft = setting();
        for (long target : changes) {
            var current = editor.design.get(label, target, side, type);
            editor.design.set(label, target, side, type, current.withFilter(direction(), draft));
        }
        info = ui("filter.applied", changes.size());
        rebuildWidgets();
    }

    public boolean accepts(Object ingredient) {
        return id(ingredient) != null;
    }

    public void addGhost(Object ingredient) {
        String value = id(ingredient);
        if (value != null) add(value);
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    private String id(Object ingredient) {
        var resource =
                (ResourceType)
                        SFMResourceTypes.registry()
                                .get(Identifier.parse(type))
                                .map(net.minecraft.core.Holder::value)
                                .orElse(null);
        if (resource == null
                || !resource.matchesStackType(ingredient)
                || resource.isEmpty(ingredient)) return null;
        return resource.getRegistryKeyForStack(ingredient).toString();
    }

    private void add(String id) {
        var s = setting();
        var ids = new ArrayList<>(s.ids());
        if (!ids.contains(id)) ids.add(id);
        setting(s.mode() == Design.Mode.ALL ? Design.Mode.ALLOW : s.mode(), ids);
        choices = List.of();
        offset = Math.max(0, ids.size() - visibleRows());
        info = ui("filter.added", id);
        rebuildWidgets();
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private void fromInventory(ItemStack stack) {
        if (stack.isEmpty()) return;
        if (accepts(stack)) {
            addGhost(stack);
            return;
        }
        var resource =
                (ResourceType)
                        SFMResourceTypes.registry()
                                .get(Identifier.parse(type))
                                .map(net.minecraft.core.Holder::value)
                                .orElse(null);
        Set<String> options = new LinkedHashSet<>();
        var access = net.neoforged.neoforge.transfer.access.ItemAccess.forStack(stack.copy());
        for (var cap : ItemCapability.getAll()) {
            if (!cap.name().equals(resource.capabilityKind().capabilityKind().name())) continue;
            Object context =
                    cap.contextClass() == net.neoforged.neoforge.transfer.access.ItemAccess.class
                            ? access
                            : null;
            if (context == null && cap.contextClass() != void.class) continue;
            Object handler = ((ItemCapability) cap).getCapability(stack.copy(), context);
            if (handler == null || !resource.matchesCapabilityHandler(handler)) continue;
            for (int i = 0; i < resource.getSlots(handler); i++) {
                String key = id(resource.getStackInSlot(handler, i));
                if (key != null) options.add(key);
            }
        }
        if (options.size() == 1) add(options.iterator().next());
        else {
            choices = List.copyOf(options);
            offset = 0;
            info = ui(options.isEmpty() ? "filter.none_found" : "filter.choose_resource");
        }
    }

    private int visibleRows() {
        return Math.max(1, dropArea().getHeight() / ROW_HEIGHT);
    }

    private Button button(int x, int y, int w, String text, Runnable action) {
        return addRenderableWidget(UiTheme.button(x, y, w, 17, txt(text), b -> action.run()));
    }

    @Override
    protected void init() {
        int x = left(), y = top(), w = panelWidth();
        int controls = y + 22 + headerExtra();
        if (bulk) {
            countTargets();
            button(x + 4, controls, w / 2 - 5, ui("filter.apply_count", changes.size()), this::apply)
                            .active =
                    !changes.isEmpty();
        } else
            button(
                    x + 4,
                    controls,
                    w / 2 - 5,
                    DisplayNames.type(type),
                    () -> {
                        type = types.get((types.indexOf(type) + 1) % types.size());
                        offset = 0;
                        choices = List.of();
                        rebuildWidgets();
                    });
        button(
                x + w / 2 + 1,
                controls,
                w / 2 - 5,
                switch (setting().mode()) {
                    case ALL -> ui("filter.all");
                    case ALLOW -> ui("filter.allow");
                    case DENY -> ui("filter.deny");
                },
                () -> {
                    var s = setting();
                    setting(Design.Mode.values()[(s.mode().ordinal() + 1) % 3], s.ids());
                    rebuildWidgets();
                });
        if (tabHeight() > 0) {
            for (var dir : List.of(Design.Flow.INPUT, Design.Flow.OUTPUT)) {
                int left = x + 4 + (dir == Design.Flow.INPUT ? 0 : w / 2 - 1);
                var name = ui(dir == Design.Flow.INPUT ? "filter.extraction" : "filter.insertion");
                var button =
                        addRenderableWidget(
                                UiTheme.button(
                                        left,
                                        controls + 20,
                                        w / 2 - 5,
                                        17,
                                        txt(name),
                                        b -> {
                                            tab = dir;
                                            offset = 0;
                                            choices = List.of();
                                            rebuildWidgets();
                                        }));
                if (tab == dir) UiTheme.select(button);
            }
        }
        button(x + w - 39, y + 4, 35, ui(bulk ? "common.close" : "common.back"), this::onClose);
    }

    private String compactId(String id, int maxWidth) {
        if (font.width(id) <= maxWidth) return id;
        String prefix = id.substring(0, id.indexOf(':') + 1);
        String tail = id.substring(prefix.length());
        int prefixBudget = maxWidth - font.width("…") - Math.min(24, font.width(tail));
        if (font.width(prefix) > prefixBudget)
            prefix = font.plainSubstrByWidth(prefix, Math.max(0, prefixBudget));
        String start = prefix + "…";
        return start
                + font.plainSubstrByWidth(tail, Math.max(0, maxWidth - font.width(start)), true);
    }

    private List<String> entries() {
        return choices.isEmpty() ? setting().ids() : choices;
    }

    @Override
    public void render(GuiGraphicsExtractor g, int mx, int my, float dt) {
        if (!drawBackdrop(g)) return;
        g.fill(0, 0, width, height, 0x800e151a);
        int x = left(), y = top(), w = panelWidth(), iy = inventoryY();
        UiTheme.container(g, x, y, w, panelHeight());
        g.text(
                font,
                font.plainSubstrByWidth(
                        getTitle().getString() + " · " + DisplayNames.side(side), w - 48),
                x + 5,
                y + 7,
                UiTheme.TEXT,
                false);
        if (bulk) {
            g.text(
                    font,
                    font.plainSubstrByWidth(
                            label
                                    + " · "
                                    + DisplayNames.type(type)
                                    + " · "
                                    + EditorScreen.flowText(direction()),
                            w - 10),
                    x + 5,
                    y + 21,
                    UiTheme.TEXT,
                    false);
            g.text(
                    font,
                    ui("filter.batch_counts", eligible, changes.size(), editor.design.labels.get(label).size() - eligible),
                    x + 5,
                    y + 33,
                    UiTheme.MUTED,
                    false);
        }
        var area = dropArea();
        UiTheme.inset(
                g,
                area.getX() - 1,
                area.getY() - 1,
                area.getWidth() + 2,
                area.getHeight() + 2,
                0xff8b8b8b);
        var entries = entries();
        if (entries.isEmpty())
            g.textWithWordWrap(
                    font,
                    txt(ui("filter.pick_item")),
                    x + 7,
                    area.getY() + 3,
                    w - 14,
                    UiTheme.MUTED);
        List<net.minecraft.network.chat.Component> tooltip = List.of();
        for (int row = 0; row < visibleRows() && row + offset < entries.size(); row++) {
            String id = entries.get(row + offset);
            int ry = area.getY() + row * ROW_HEIGHT;
            boolean hot = area.contains(mx, my) && my >= ry && my < ry + ROW_HEIGHT;
            if (hot)
                g.fill(area.getX(), ry, area.getX() + area.getWidth(), ry + ROW_HEIGHT, 0xffb2b2b2);
            var name = FilterIcons.draw(g, area.getX() + 2, ry + 1, type, id);
            g.text(
                    font,
                    compactId(id, area.getWidth() - 33),
                    area.getX() + 21,
                    ry + 5,
                    UiTheme.TEXT,
                    false);
            g.text(
                    font,
                    choices.isEmpty() ? "×" : "＋",
                    area.getX() + area.getWidth() - 10,
                    ry + 5,
                    UiTheme.MUTED,
                    false);
            if (hot) tooltip = List.of(name, txt(id));
        }
        g.text(
                font,
                font.plainSubstrByWidth(info.isEmpty() ? ui("filter.inventory") : info, w - 8),
                x + 4,
                iy - 11,
                UiTheme.MUTED,
                false);
        ItemStack hover = ItemStack.EMPTY;
        int sx = x + (w - 162) / 2;
        for (int i = 0; i < 36; i++) {
            int px = sx + (i % 9) * 18, py = iy + (i / 9) * 18 + (i >= 27 ? 4 : 0);
            var stack = minecraft.player.getInventory().getItem((i + 9) % 36);
            UiTheme.slot(g, px, py);
            g.item(stack, px + 1, py + 1);
            if (mx >= px && mx < px + 17 && my >= py && my < py + 17) hover = stack;
        }
        super.render(g, mx, my, dt);
        if (!hover.isEmpty()) g.setTooltipForNextFrame(font, hover, mx, my);
        else if (!tooltip.isEmpty()) g.setComponentTooltipForNextFrame(font, tooltip, mx, my);
    }

    @Override
    public boolean mouseClicked(double mx, double my, int b) {
        if (!panelReady) return true;
        if (super.mouseClicked(mx, my, b)) return true;
        if (b != 0) return false;
        var area = dropArea();
        if (area.contains((int) mx, (int) my)) {
            int index = offset + ((int) my - area.getY()) / ROW_HEIGHT;
            if ((index - offset) < visibleRows() && index < entries().size()) {
                if (!choices.isEmpty()) add(choices.get(index));
                else {
                    var s = setting();
                    var ids = new ArrayList<>(s.ids());
                    ids.remove(index);
                    setting(s.mode(), ids);
                    offset = Math.min(offset, Math.max(0, ids.size() - visibleRows()));
                }
                rebuildWidgets();
            }
            return true;
        }
        int dx = (int) mx - left() - (panelWidth() - 162) / 2, dy = (int) my - inventoryY();
        if (dx >= 0 && dx < 162 && dy >= 0 && dy < 76 && (dy < 54 || dy >= 58)) {
            int row = dy >= 58 ? 3 : dy / 18;
            fromInventory(minecraft.player.getInventory().getItem((row * 9 + dx / 18 + 9) % 36));
            rebuildWidgets();
            return true;
        }
        return false;
    }

    @Override
    public boolean mouseScrolled(double x, double y, double dx, double dy) {
        if (!panelReady) return true;
        if (!dropArea().contains((int) x, (int) y)) return false;
        offset =
                Math.clamp(
                        offset + (dy > 0 ? -1 : 1),
                        0,
                        Math.max(0, entries().size() - visibleRows()));
        return true;
    }

    private boolean drawBackdrop(GuiGraphicsExtractor g) {
        var target = minecraft.getMainRenderTarget();
        if (backdropWidth != target.width
                || backdropHeight != target.height
                || editor.width != width
                || editor.height != height) {
            releaseBackdrop();
            backdropWidth = target.width;
            backdropHeight = target.height;
            if (editor.width != width || editor.height != height) editor.resize(width, height);
        }
        if (!panelReady) {
            editor.render(g, -10000, -10000, 0);
            backdropPrimed = true;
            return false;
        }
        if (backdrop == null && !capturePending) {
            capturePending = true;
            int generation = captureGeneration;
            net.minecraft.client.Screenshot.takeScreenshot(
                    target,
                    image ->
                            minecraft.execute(
                                    () -> {
                                        if (generation != captureGeneration) {
                                            image.close();
                                            return;
                                        }
                                        backdrop =
                                                Identifier.fromNamespaceAndPath(
                                                        "sfmwv",
                                                        "filter_backdrop/"
                                                                + Integer.toHexString(
                                                                        System.identityHashCode(
                                                                                this)));
                                        minecraft
                                                .getTextureManager()
                                                .register(
                                                        backdrop,
                                                        new net.minecraft.client.renderer.texture
                                                                .DynamicTexture(
                                                                () -> "WorldView filter backdrop",
                                                                image));
                                        capturePending = false;
                                    }));
        }
        if (backdrop == null) editor.render(g, -10000, -10000, 0);
        else
            g.blit(
                    net.minecraft.client.renderer.RenderPipelines.GUI_TEXTURED,
                    backdrop,
                    0,
                    0,
                    0,
                    0,
                    width,
                    height,
                    backdropWidth,
                    backdropHeight,
                    backdropWidth,
                    backdropHeight);
        g.nextStratum();
        return true;
    }

    private void releaseBackdrop() {
        captureGeneration++;
        capturePending = false;
        backdropPrimed = panelReady = false;
        if (backdrop != null) {
            minecraft.getTextureManager().release(backdrop);
            backdrop = null;
        }
    }

    @Override
    public void removed() {
        releaseBackdrop();
        super.removed();
    }

    @Override
    public void tick() {
        if (minecraft.player == null || minecraft.player.containerMenu != editor.parent.getMenu())
            minecraft.setScreen(null);
        else if (backdropPrimed) panelReady = true;
    }

    @Override
    public void onClose() {
        minecraft.setScreen(editor);
    }
}
