package com.pureneko.sfmwv.client;

import static com.pureneko.sfmwv.client.EditorScreen.txt;

import com.pureneko.sfmwv.*;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.util.FormattedCharSequence;

import java.util.*;

public final class ReviewScreen extends EditorPanel {
    final EditorScreen editor;
    private final boolean saving;
    private int first, tab;
    private String error = "";
    private Button save;
    private final Button[] tabs = new Button[3];
    private ProgramEditor.Output output;
    private final List<FormattedCharSequence> lines = new ArrayList<>();

    ReviewScreen(EditorScreen editor, boolean saving) {
        super(txt(saving ? "保存预览" : "磁盘代码"));
        this.editor = editor;
        this.saving = saving;
    }

    private Button button(int x, int y, int w, String title, Runnable action) {
        return addRenderableWidget(UiTheme.button(x, y, w, 18, txt(title), b -> action.run()));
    }

    @Override
    protected void init() {
        if (saving) editor.design.autoPair(editor.scene::intervalFor);
        output = editor.program.compile(editor.design);
        tabs[0] = button(5, 23, 64, "保存结果", () -> switchTab(0));
        tabs[1] = button(72, 23, 64, "当前磁盘", () -> switchTab(1));
        tabs[2] = button(139, 23, 70, "自定义代码", () -> switchTab(2));
        button(6, height - 23, 56, "返回", this::onClose);
        button(
                width / 2 - 28,
                height - 23,
                56,
                "复制代码",
                () -> minecraft.keyboardHandler.setClipboard(content()));
        if (saving) {
            save =
                    button(
                            width - 83,
                            height - 23,
                            78,
                            "写入磁盘",
                            () -> {
                                save.active = false;
                                Wire.request(
                                        "save",
                                        Design.JSON.toJson(
                                                new FactoryServer.Save(
                                                        editor.scene.menu(),
                                                        editor.scene.token(),
                                                        editor.design)));
                            });
            save.active = editor.scene.errors().isEmpty();
        }
        refresh();
    }

    private void switchTab(int i) {
        tab = i;
        first = 0;
        refresh();
    }

    private String content() {
        if (!editor.scene.errors().isEmpty())
            return editor.scene.errors() + "\n\n" + editor.scene.program();
        return switch (tab) {
            case 1 -> editor.scene.program();
            case 2 -> editor.program.customCode();
            default -> output.program();
        };
    }

    private void refresh() {
        for (int i = 0; i < tabs.length; i++) UiTheme.select(tabs[i], i == tab);
        lines.clear();
        if (tab == 0)
            for (var pending : output.pending())
                lines.addAll(
                        font.split(
                                txt(
                                        "缺少可用端点 · "
                                                + pending.from()
                                                + " → "
                                                + pending.to()
                                                + " ["
                                                + DisplayNames.type(pending.type())
                                                + "]"),
                                width - 18));
        for (String line : content().split("\\R", -1))
            lines.addAll(font.split(txt(line.isEmpty() ? " " : line), width - 18));
        if (!error.isEmpty()) {
            lines.addAll(0, font.split(txt(error), width - 18));
            first = 0;
        }
    }

    void failed(String message) {
        error = message;
        if (save != null) save.active = true;
        refresh();
    }

    @Override
    public void render(GuiGraphics g, int x, int y, float dt) {
        UiTheme.manager(g, 0, 0, width, height);
        UiTheme.inset(g, 5, 44, width - 10, height - 74, 0xffeeeeee);
        g.drawString(
                font,
                getTitle().getString()
                        + " · "
                        + (editor.design.routes.size() - output.pending().size())
                        + " 条可运行，"
                        + output.pending().size()
                        + " 条未完成",
                7,
                9,
                UiTheme.TEXT,
                false);
        for (int i = first; i < lines.size() && 46 + (i - first) * 11 < height - 32; i++)
            g.drawString(font, lines.get(i), 8, 46 + (i - first) * 11, UiTheme.TEXT, false);
        super.render(g, x, y, dt);
    }

    @Override
    public boolean mouseScrolled(double x, double y, double dx, double dy) {
        first =
                net.minecraft.util.Mth.clamp(
                        first + (dy > 0 ? -3 : 3),
                        0,
                        Math.max(0, lines.size() - Math.max(1, (height - 77) / 11)));
        return true;
    }

    @Override
    public void onClose() {
        minecraft.setScreen(editor);
    }
}
