package me.arnavpmr.lvc.litematica.gui;

import java.util.List;
import java.util.function.Consumer;
import javax.annotation.Nullable;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import me.arnavpmr.lvc.litematica.gui.widgets.WidgetLvcActionMenu;

import fi.dy.masa.malilib.render.GuiContext;
import fi.dy.masa.malilib.util.input.ScanCodes;

final class LvcPopupMenuHost
{
    private static final int ANCHOR_OFFSET = 4;

    @Nullable private WidgetLvcActionMenu<?> menu;

    <T> void open(int mouseX, int mouseY, int screenWidth, int screenHeight,
                  List<WidgetLvcActionMenu.Entry<T>> entries, Consumer<T> handler)
    {
        if (entries.isEmpty())
        {
            return;
        }

        this.menu = new WidgetLvcActionMenu<>(mouseX, mouseY - ANCHOR_OFFSET, 0, 0, screenWidth, screenHeight, entries,
                value ->
                {
                    this.menu = null;
                    handler.accept(value);
                });
    }

    boolean isOpen()
    {
        return this.menu != null;
    }

    boolean handleClick(MouseButtonEvent click, boolean doubleClick)
    {
        WidgetLvcActionMenu<?> current = this.menu;

        if (current == null)
        {
            return false;
        }

        if (current.isMouseOver((int) click.x(), (int) click.y()))
        {
            return current.onMouseClicked(click, doubleClick);
        }

        this.menu = null;
        return true;
    }

    boolean handleKey(KeyEvent input)
    {
        if (this.menu == null || input.key() != ScanCodes.SCAN_ESCAPE)
        {
            return false;
        }

        this.menu = null;
        return true;
    }

    void render(GuiContext ctx, int mouseX, int mouseY)
    {
        if (this.menu != null)
        {
            this.menu.render(ctx, false);
        }
    }
}
