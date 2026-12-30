package me.arnavpmr.lvc.litematica.gui;

import fi.dy.masa.malilib.render.GuiContext;

public final class LvcGuiMouse
{
    public static final int OFF_SCREEN = Integer.MIN_VALUE;

    private LvcGuiMouse()
    {
    }

    // MaLiLib widgets read hover state from the context, so a copy with a moved mouse keeps background widgets unhovered.
    public static GuiContext at(GuiContext ctx, int mouseX, int mouseY)
    {
        if (ctx.mouseX() == mouseX && ctx.mouseY() == mouseY)
        {
            return ctx;
        }

        return new MovedMouseContext(ctx, mouseX, mouseY);
    }

    public static GuiContext offScreen(GuiContext ctx)
    {
        return at(ctx, OFF_SCREEN, OFF_SCREEN);
    }

    private static final class MovedMouseContext extends GuiContext
    {
        private final int movedMouseX;
        private final int movedMouseY;

        private MovedMouseContext(GuiContext from, int mouseX, int mouseY)
        {
            super(from);
            this.movedMouseX = mouseX;
            this.movedMouseY = mouseY;
        }

        @Override
        public int mouseX()
        {
            return this.movedMouseX;
        }

        @Override
        public int mouseY()
        {
            return this.movedMouseY;
        }
    }
}
