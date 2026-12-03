package com.pureneko.sfmwv.client;

import static com.pureneko.sfmwv.client.DisplayNames.ui;

import com.pureneko.sfmwv.Design;

import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;

import org.lwjgl.glfw.GLFW;

import java.util.*;

/** Exercises real modal input and mixed resource icons, rather than calling selection callbacks. */
final class ChoiceClientTest {
    private static int stage, age, tagBase;
    private static Design saved;
    private static RoutesScreen routes;
    private static EditorScreen editor;
    private static WorldCanvas canvas;
    private static BlockPos target;
    private static WorldCanvas.Hit hit;
    private static Map<WorldCanvas.Hit, String> resources, savedResources;
    private static String savedLabel;
    private static boolean savedAll;
    private static Integer savedLayer;
    private static double panX, panY;

    private static Object get(Object object, String name) throws Exception {
        var field = object.getClass().getDeclaredField(name);
        field.setAccessible(true);
        return field.get(object);
    }

    private static void set(Object object, String name, Object value) throws Exception {
        var field = object.getClass().getDeclaredField(name);
        field.setAccessible(true);
        field.set(object, value);
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }

    private static void click(EditorPanel screen, double x, double y) {
        screen.mouseClicked(x, y, 0);
        screen.mouseReleased(x, y, 0);
    }

    private static Button find(EditorPanel screen, String name) {
        return screen.children().stream()
                .filter(Button.class::isInstance)
                .map(Button.class::cast)
                .filter(b -> b.getMessage().getString().equals(name))
                .findFirst()
                .orElseThrow();
    }

    private static void button(EditorPanel screen, String name) {
        var button = find(screen, name);
        click(screen, button.getX() + button.getWidth() / 2., button.getY() + 7);
    }

    private static EditorPanel screen() {
        return (EditorPanel) Minecraft.getInstance().screen;
    }

    private static EditBox search() {
        return screen().children().stream()
                .filter(EditBox.class::isInstance)
                .map(EditBox.class::cast)
                .findFirst()
                .orElseThrow();
    }

    private static void open(int kind) throws Exception {
        var selector = ((Button[]) get(routes, "selectors"))[kind];
        click(screen(), selector.getX() + 8, selector.getY() + 6);
        require(screen() != routes, "selector must expand without cycling");
    }

    private static void query(String text) {
        search().setValue("");
        for (char c : text.toCharArray())
            screen().charTyped(new net.minecraft.client.input.CharacterEvent(c));
        require(search().getValue().equals(text), "search field did not receive keyboard input");
    }

    private static void capture(String name) {
        var mc = Minecraft.getInstance();
        Screenshot.grab(
                mc.gameDirectory,
                "worldview-1.0.0-" + name + ".png",
                mc.getMainRenderTarget(),
                1,
                msg -> {});
    }

    private static void next() {
        stage++;
        age = 0;
    }

    @SuppressWarnings("unchecked")
    static boolean exercise(EditorScreen s, BlockPos tank) throws Exception {
        var mc = Minecraft.getInstance();
        if (++age < 5 && stage > 0) return false;
        if (stage == 0) {
            mc.screen.onClose();
            editor = s;
            target = tank;
            saved = Design.JSON.fromJson(Design.JSON.toJson(s.design), Design.class);
            savedLabel = s.currentLabel();
            savedAll = (boolean) get(s, "showAll");
            canvas = (WorldCanvas) get(s, "canvas");
            savedLayer = canvas.layer;
            resources = (Map<WorldCanvas.Hit, String>) get(s, "resource");
            savedResources = new HashMap<>(resources);
            tagBase = s.design.labels.size();
            for (int i = 0; i < 30; i++) s.design.labels.put("列表测试" + i, new LinkedHashSet<>());
            button(s, ui("editor.wiring"));
            routes = (RoutesScreen) mc.screen;
            if (s.design.triggers.isEmpty()) button(routes, ui("routes.add_trigger"));
            int triggers = s.design.triggers.size();
            int lines = s.design.triggers.stream().mapToInt(t -> t.steps.size()).sum();
            int before = (int) get(routes, "from");
            open(0);
            require((int) get(routes, "from") == before, "opening changed source");
            query("列表测试29");
            button(screen(), "列表测试29");
            require(
                    screen() == routes && (int) get(routes, "from") == tagBase + 29,
                    "source selection did not commit original index");
            open(0);
            require(
                    screen().children().stream()
                            .anyMatch(
                                    w ->
                                            w instanceof Button b
                                                    && b.getMessage().getString().equals("列表测试29")),
                    "selected source must be visible on reopening");
            int first = (int) get(routes, "first"), offset = (int) get(screen(), "offset");
            screen().mouseScrolled(
                            (int) get(screen(), "left") + 10,
                            (int) get(screen(), "top") + 30,
                            0,
                            1);
            require(
                    (int) get(routes, "first") == first && (int) get(screen(), "offset") < offset,
                    "dropdown wheel scrolled underlying routes");
            query("no matching tag");
            require(
                    screen().children().stream().noneMatch(Button.class::isInstance),
                    "empty search should show no selectable rows");
            screen().keyPressed(GLFW.GLFW_KEY_ENTER, 0, 0);
            require(screen() != routes, "Enter on empty results closed list");
            screen().keyPressed(GLFW.GLFW_KEY_ESCAPE, 0, 0);
            require(
                    screen() == routes && (int) get(routes, "from") == 32,
                    "Escape changed selection or closed route page");
            open(0);
            click(screen(), 60, 25); // The background's add-trigger button.
            require(
                    screen() == routes && s.design.triggers.size() == triggers,
                    "dismissal clicked through the add-trigger button");
            open(0);
            query("列表测试");
            screen().keyPressed(GLFW.GLFW_KEY_DOWN, 0, 0);
            screen().keyPressed(GLFW.GLFW_KEY_DOWN, 0, 0);
            screen().keyPressed(GLFW.GLFW_KEY_ENTER, 0, 0);
            require((int) get(routes, "from") == tagBase + 2, "filtered keyboard selection index");
            open(0);
            var old = screen();
            var targetButton = ((Button[]) get(routes, "selectors"))[1];
            click(screen(), targetButton.getX() + 8, targetButton.getY() + 6);
            require(
                    screen() != routes && screen() != old && (int) get(screen(), "kind") == 1,
                    "switching selector must leave exactly one dropdown");
            query("仓库");
            button(screen(), "仓库");
            open(2);
            query("sfm:fluid");
            button(screen(), DisplayNames.type("sfm:fluid"));
            button(routes, ui("routes.add_route"));
            var added = s.design.triggers.get(0).steps;
            var route = added.get(added.size() - 1).route();
            require(
                    route.from().equals("列表测试2")
                            && route.to().equals("仓库")
                            && route.type().equals("sfm:fluid")
                            && s.design.triggers.stream().mapToInt(t -> t.steps.size()).sum()
                                    == lines + 1,
                    "dropdown choices did not reach the new route");
            open(0);
            next();
            return false;
        }
        if (stage == 1) {
            capture("route-choices");
            screen().onClose();
            routes.onClose();
            set(s, "label", "原料");
            set(s, "showAll", true);
            mc.setScreen(s);
            hit = new WorldCanvas.Hit(target.asLong(), "top");
            for (String label : List.of("原料", "标记")) {
                s.design.labels.get(label).add(target.asLong());
                for (String type : s.scene.blocks().get(target.asLong()).types().get("top"))
                    s.design.set(label, target.asLong(), "top", type, Design.Setting.NONE);
            }
            s.design.set(
                    "原料",
                    target.asLong(),
                    "top",
                    "sfm:item",
                    new Design.Setting(Design.Flow.OUTPUT, Design.Mode.ALL, List.of()));
            s.design.set(
                    "原料",
                    target.asLong(),
                    "top",
                    "sfm:fluid",
                    new Design.Setting(Design.Flow.INPUT, Design.Mode.ALL, List.of()));
            s.design.set(
                    "标记",
                    target.asLong(),
                    "top",
                    "sfm:forge_energy",
                    new Design.Setting(Design.Flow.OUTPUT, Design.Mode.ALL, List.of()));
            resources.put(hit, "sfm:item");
            canvas.layer(target.getY());
            canvas.zoom(5);
            var center = canvas.screen(Vec3.atCenterOf(target).add(0, .5, 0));
            panX = (s.width - 70) * .5 - center.x();
            panY = (s.height + 12) * .5 - center.y();
            canvas.drag(panX, panY, true);
            canvas.updateMarkers(s.design, "原料", true);
            next();
            return false;
        }
        if (stage == 2) {
            var point = point("原料", "sfm:fluid");
            s.mouseClicked(point[0], point[1], 1);
            s.mouseDragged(point[0] + 3, point[1] + 2, 1, 3, 2);
            expire(false);
            checkFilter("sfm:fluid", false);
            next();
            return false;
        }
        if (stage == 3) {
            var filter = (FilterScreen) mc.screen;
            if (!filter.showsPanel()) return false;
            capture("icon-type-filter");
            filter.addGhost(
                    new net.neoforged.neoforge.fluids.FluidStack(
                            net.minecraft.world.level.material.Fluids.WATER, 1000));
            require(
                    s.design
                            .get("原料", target.asLong(), "top", "sfm:fluid")
                            .input()
                            .ids()
                            .contains("minecraft:water"),
                    "icon filter edited the wrong resource type");
            filter.onClose();
            next();
            return false;
        }
        if (stage == 4) {
            canvas.updateMarkers(s.design, "原料", true);
            hold("标记", "sfm:forge_energy", false);
            checkFilter("sfm:forge_energy", false);
            mc.screen.onClose();
            hold("原料", "sfm:fluid", true);
            checkFilter("sfm:fluid", true);
            mc.screen.onClose();
            hold(null, null, false);
            checkFilter("sfm:item", false);
            mc.screen.onClose();
            var fluidBefore = s.design.get("原料", target.asLong(), "top", "sfm:fluid");
            int[] pt = point("原料", "sfm:fluid");
            s.mouseClicked(pt[0], pt[1], 1);
            s.mouseReleased(pt[0], pt[1], 1);
            require(
                    s.design.get("原料", target.asLong(), "top", "sfm:item").flow()
                                    == Design.Flow.BOTH
                            && s.design
                                    .get("原料", target.asLong(), "top", "sfm:fluid")
                                    .equals(fluidBefore),
                    "short click must retain wheel-selected type");
            s.design.labels.get("原料").remove(target.asLong());
            canvas.updateMarkers(s.design, "原料", true);
            hold("标记", "sfm:forge_energy", false);
            require(
                    mc.screen == s && s.currentLabel().equals("原料"),
                    "foreign icon bypassed selected-label membership");
            s.design.labels = saved.labels;
            s.design.labelFaces = saved.labelFaces;
            s.design.triggers = saved.triggers;
            s.design.routes = saved.routes;
            s.design.dismissedSuggestions = saved.dismissedSuggestions;
            s.design.faceRevision++;
            resources.clear();
            resources.putAll(savedResources);
            set(s, "label", savedLabel);
            set(s, "showAll", savedAll);
            canvas.drag(-panX, -panY, true);
            canvas.zoom(-5);
            canvas.layer(savedLayer);
            mc.setScreen(s);
            return true;
        }
        throw new AssertionError("unknown choice test stage");
    }

    private static int[] point(String label, String type) {
        for (int y = 49; y < editor.height - 36; y++)
            for (int x = 5; x < editor.width - 72; x++)
                if (hit.equals(canvas.hit(x, y))) {
                    var icon = canvas.iconAt(hit, x, y);
                    if (label == null
                            ? icon == null
                            : icon != null
                                    && icon.label().equals(label)
                                    && icon.type().equals(type)) return new int[] {x, y};
                }
        throw new AssertionError("no visible target icon " + label + " " + type);
    }

    private static void hold(String label, String type, boolean bulk) throws Exception {
        var pt = point(label, type);
        editor.mouseClicked(pt[0], pt[1], 1);
        expire(bulk);
    }

    private static void expire(boolean bulk) throws Exception {
        set(editor, "batch", bulk);
        set(editor, "pressedAt", net.minecraft.util.Util.getMillis() - 500);
        editor.tick();
    }

    private static void checkFilter(String type, boolean bulk) throws Exception {
        var filter = Minecraft.getInstance().screen;
        require(
                filter instanceof FilterScreen
                        && get(filter, "type").equals(type)
                        && get(filter, "label").equals("原料")
                        && get(filter, "bulk").equals(bulk)
                        && editor.currentLabel().equals("原料")
                        && resources.get(hit).equals("sfm:item"),
                "wrong icon-priority filter type, label, batch scope or wheel selection");
    }
}
