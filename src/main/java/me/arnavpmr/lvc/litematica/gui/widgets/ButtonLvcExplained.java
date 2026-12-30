package me.arnavpmr.lvc.litematica.gui.widgets;

import net.minecraft.client.input.MouseButtonEvent;

import fi.dy.masa.malilib.gui.GuiBase;
import fi.dy.masa.malilib.gui.button.ButtonGeneric;

// MaLiLib hides the hover text of disabled buttons; this one keeps it so it can say why it is disabled.
public class ButtonLvcExplained extends ButtonGeneric
{
    public ButtonLvcExplained(int x, int y, int width, int height, String text)
    {
        super(x, y, width, height, text);
    }

    @Override
    public boolean isMouseOver(int mouseX, int mouseY)
    {
        return this.visible && GuiBase.isMouseOver(mouseX, mouseY, this.x, this.y, this.width, this.height);
    }

    @Override
    protected boolean onMouseClickedImpl(MouseButtonEvent click, boolean doubleClick)
    {
        return !this.enabled || super.onMouseClickedImpl(click, doubleClick);
    }
}
