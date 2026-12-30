package me.arnavpmr.lvc.litematica.gui;

import java.util.List;
import java.util.function.Consumer;
import net.minecraft.client.gui.screens.Screen;
import me.arnavpmr.lvc.core.git.LvcCommitInfo;
import me.arnavpmr.lvc.litematica.gui.widgets.WidgetLvcVersionDropdown;

import fi.dy.masa.malilib.render.GuiContext;
import fi.dy.masa.malilib.util.StringUtils;

class GuiLvcCompareVersionDialog extends GuiLvcPanelDialog
{
    private static final int DIALOG_WIDTH = 280;
    private static final int DIALOG_HEIGHT = 98;
    private static final int PADDING = 10;
    private static final int BUTTON_HEIGHT = 20;
    private static final int VISIBLE_ROWS = 6;

    private final List<LvcCommitInfo> versions;
    private final Consumer<LvcCommitInfo> onChosen;
    private LvcCommitInfo selected;

    GuiLvcCompareVersionDialog(Screen parent, List<LvcCommitInfo> versions, Consumer<LvcCommitInfo> onChosen)
    {
        super(parent, "gitmatica.gui.title.version_compare.choose", DIALOG_WIDTH, DIALOG_HEIGHT, PADDING);
        this.versions = versions;
        this.onChosen = onChosen;
        this.selected = versions.get(0);
    }

    @Override
    public void initGui()
    {
        this.clearElements();
        this.setWidthAndHeight(DIALOG_WIDTH, DIALOG_HEIGHT);
        this.centerOnScreen();
        this.addPopup(new WidgetLvcVersionDropdown(this.dialogLeft + PADDING, this.dialogTop + 38, this.dialogWidth - PADDING * 2,
                BUTTON_HEIGHT, VISIBLE_ROWS, this.versions, this.selected, version -> this.selected = version));

        LvcButtonRowLayout buttons = new LvcButtonRowLayout(this.dialogLeft + PADDING,
                this.dialogTop + this.dialogHeight - PADDING - BUTTON_HEIGHT, BUTTON_HEIGHT, 4, 60, 18, this::getStringWidth);
        this.addButton(buttons.next(StringUtils.translate("gitmatica.gui.button.version_compare.compare")),
                (button, mouseButton) -> { this.closeGui(true); this.onChosen.accept(this.selected); return true; });
        this.addButton(buttons.next(StringUtils.translate("malilib.gui.button.cancel")),
                (button, mouseButton) -> { this.closeGui(true); return true; });
    }

    @Override
    protected void drawPanelContents(GuiContext ctx, int mouseX, int mouseY)
    {
        this.drawStringWithShadow(ctx, StringUtils.translate("gitmatica.gui.label.version_compare.choose"),
                this.dialogLeft + PADDING, this.dialogTop + 24, COLOR_WHITE);
    }
}
