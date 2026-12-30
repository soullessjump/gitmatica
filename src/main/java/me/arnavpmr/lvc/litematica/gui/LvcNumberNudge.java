package me.arnavpmr.lvc.litematica.gui;

import java.util.OptionalInt;

import fi.dy.masa.malilib.gui.GuiBase;
import fi.dy.masa.malilib.util.input.ScanCodes;

/** The step rules shared by the plus/minus buttons and the mouse wheel. */
public final class LvcNumberNudge
{
    private LvcNumberNudge()
    {
    }

    public static int buttonAmount(int mouseButton)
    {
        return amount(mouseButton == ScanCodes.OFFSET_MOUSE_RIGHT ? -1 : 1);
    }

    // Some systems turn the wheel sideways while Shift is held.
    public static int wheelAmount(double horizontalAmount, double verticalAmount)
    {
        return amount((int) Math.signum(verticalAmount != 0.0 ? verticalAmount : horizontalAmount));
    }

    public static OptionalInt add(String text, int amount)
    {
        try
        {
            return OptionalInt.of(Math.clamp((long) Integer.parseInt(text.trim()) + amount, Integer.MIN_VALUE, Integer.MAX_VALUE));
        }
        catch (NumberFormatException e)
        {
            return OptionalInt.empty();
        }
    }

    static int multiplier(boolean ctrl, boolean shift, boolean alt)
    {
        return (ctrl ? 100 : 1) * (shift ? 10 : 1) * (alt ? 5 : 1);
    }

    private static int amount(int direction)
    {
        return direction * multiplier(GuiBase.isCtrlDown(), GuiBase.isShiftDown(), GuiBase.isAltDown());
    }
}
