package me.arnavpmr.lvc.litematica.gui;

import javax.annotation.Nullable;
import net.minecraft.client.gui.screens.Screen;

import fi.dy.masa.malilib.gui.GuiBase;
import fi.dy.masa.malilib.gui.GuiDialogBase;
import fi.dy.masa.malilib.util.GuiUtils;

public final class LvcScreens
{
    private LvcScreens()
    {
    }

    public static void open(GuiBase next)
    {
        openFrom(GuiUtils.getCurrentScreen(), next);
    }

    static void openFrom(@Nullable Screen opener, GuiBase next)
    {
        next.setParent(parentFor(next, opener));
        GuiBase.openGui(next);
    }

    // Going to a screen that is already further back returns to that level, so Esc never walks in circles.
    @Nullable
    private static Screen parentFor(GuiBase next, @Nullable Screen opener)
    {
        Screen parent = opener;

        while (parent instanceof GuiDialogBase dialog)
        {
            parent = dialog.getParent();
        }

        for (Screen screen = parent; screen instanceof GuiBase gui; screen = gui.getParent())
        {
            if (gui.getClass() == next.getClass())
            {
                return gui.getParent();
            }
        }

        return parent;
    }
}
