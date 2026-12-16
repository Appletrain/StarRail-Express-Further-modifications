package com.habitrain.core.client.gui.menu.ui;

import com.habitrain.core.client.gui.menu.MenuTheme;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;

/** 文本框定位渲染助手（统一应用 Nocturnal Sleeper 凹陷天鹅绒铜框输入槽）。 */
public final class EditRow {
    private EditRow() {}

    public static void render(GuiGraphics g, int mx, int my, float delta, EditBox box, int x, int y, int w) {
        if (box == null) {
            return;
        }
        if (box instanceof MenuTheme.NocturnalEditBox) {
            box.setX(x);
            box.setY(y);
            box.setWidth(w);
            box.render(g, mx, my, delta);
            return;
        }
        MenuTheme.styleEditBox(box);
        int h = box.getHeight();
        MenuTheme.drawEditBoxWell(g, x, y, w, h, box.isFocused(), box.active);
        int padX = MenuTheme.NocturnalEditBox.horizontalPad(w);
        int padY = MenuTheme.NocturnalEditBox.verticalPad(h);
        box.setX(x + padX);
        box.setY(y + padY);
        box.setWidth(Math.max(4, w - padX * 2));
        try {
            box.render(g, mx, my, delta);
        } finally {
            box.setX(x);
            box.setY(y);
            box.setWidth(w);
        }
    }
}
