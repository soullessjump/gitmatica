package me.arnavpmr.lvc.litematica.gui;

import net.minecraft.client.gui.screens.Screen;
import me.arnavpmr.lvc.core.git.LvcRemoteProgress;

import fi.dy.masa.malilib.gui.button.ButtonGeneric;
import fi.dy.masa.malilib.render.GuiContext;
import fi.dy.masa.malilib.render.RenderUtils;
import fi.dy.masa.malilib.util.StringUtils;

class GuiLvcRemoteProgressDialog extends GuiLvcPanelDialog
{
    private static final int DIALOG_WIDTH = 300;
    private static final int DIALOG_HEIGHT = 110;
    private static final int PADDING = 10;
    private static final int BUTTON_HEIGHT = 20;
    private static final int BAR_HEIGHT = 8;
    private static final int TEXT_COLOR = 0xFFE0E0E0;
    private static final int HINT_COLOR = 0xFF909090;
    private static final int BAR_BACKGROUND = 0xFF303030;
    private static final int BAR_FILL = 0xFF55CC55;

    private final LvcRemoteProgress progress;
    private ButtonGeneric cancelButton;

    GuiLvcRemoteProgressDialog(Screen parent, String titleKey, LvcRemoteProgress progress)
    {
        super(parent, titleKey, DIALOG_WIDTH, DIALOG_HEIGHT, PADDING);
        this.progress = progress;
    }

    @Override
    public void initGui()
    {
        this.clearElements();
        this.setWidthAndHeight(DIALOG_WIDTH, DIALOG_HEIGHT);
        this.centerOnScreen();

        int y = this.dialogTop + this.dialogHeight - PADDING - BUTTON_HEIGHT;
        LvcButtonRowLayout buttons = new LvcButtonRowLayout(
                this.dialogLeft + PADDING, y, BUTTON_HEIGHT, 4, 60, 18, this::getStringWidth);
        this.cancelButton = this.addButton(buttons.next(StringUtils.translate("gitmatica.gui.button.remote_progress.cancel")),
                (button, mouseButton) -> this.progress.cancel());
    }

    @Override
    protected void drawPanelContents(GuiContext ctx, int mouseX, int mouseY, float partialTicks)
    {
        LvcRemoteProgress.Snapshot snapshot = this.progress.snapshot();
        boolean cancelling = this.progress.isCancelled();
        this.cancelButton.setEnabled(!cancelling);

        int x = this.dialogLeft + PADDING;
        int y = this.dialogTop + 28;
        int width = this.dialogWidth - PADDING * 2;
        this.drawStringWithShadow(ctx, this.statusLine(snapshot, cancelling), x, y, TEXT_COLOR);
        y += 14;

        RenderUtils.drawRect(ctx, x, y, width, BAR_HEIGHT, BAR_BACKGROUND);
        int percent = snapshot.percent();

        if (percent > 0)
        {
            RenderUtils.drawRect(ctx, x, y, width * percent / 100, BAR_HEIGHT, BAR_FILL);
        }

        y += BAR_HEIGHT + 6;
        this.drawStringWithShadow(ctx, StringUtils.translate("gitmatica.gui.label.remote_progress.background_hint"), x, y, HINT_COLOR);
    }

    private String statusLine(LvcRemoteProgress.Snapshot snapshot, boolean cancelling)
    {
        if (cancelling)
        {
            return StringUtils.translate("gitmatica.gui.label.remote_progress.cancelling");
        }

        if (snapshot.task() == null)
        {
            return StringUtils.translate("gitmatica.gui.label.remote_progress.connecting");
        }

        if (snapshot.percent() >= 0)
        {
            return snapshot.task() + " " + snapshot.percent() + "% (" + snapshot.done() + "/" + snapshot.total() + ")";
        }

        return snapshot.task() + " " + snapshot.done();
    }
}
