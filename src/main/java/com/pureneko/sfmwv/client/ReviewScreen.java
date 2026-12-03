package com.pureneko.sfmwv.client;

import static com.pureneko.sfmwv.client.DisplayNames.ui;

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
        super(txt(ui(saving ? "editor.save_preview" : "editor.disk_code")));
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
        String[] titles = {ui("review.result"), ui("review.current_disk"), ui("review.custom_code")};
        int x = 5;
        for (int i = 0; i < tabs.length; i++) {
            int index = i;
            int tabWidth = Math.max(64, font.width(titles[i]) + 6);
            tabs[i] = button(x, 23, tabWidth, titles[i], () -> switchTab(index));
            x += tabWidth + 3;
        }
        button(6, height - 23, 56, ui("common.back"), this::onClose);
        String copy = ui("review.copy_code");
        int copyWidth = Math.max(56, font.width(copy) + 6);
        button(
                (width - copyWidth) / 2,
                height - 23,
                copyWidth,
                copy,
                () -> minecraft.keyboardHandler.setClipboard(content()));
        if (saving) {
            save =
                    button(
                            width - 83,
                            height - 23,
                            78,
                            ui("review.write_disk"),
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
            return EditorError.decode(editor.scene.errors()).getString() + "\n\n" + editor.scene.program();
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
                                        ui("review.pending", pending.from(), pending.to(), DisplayNames.type(pending.type()))),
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
                ui("review.summary", getTitle().getString(), editor.design.routes.size() - output.pending().size(), output.pending().size()),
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
