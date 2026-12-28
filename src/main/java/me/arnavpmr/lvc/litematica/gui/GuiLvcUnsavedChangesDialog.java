package me.arnavpmr.lvc.litematica.gui;

import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import me.arnavpmr.lvc.litematica.gui.widgets.ButtonLvcExplained;

import fi.dy.masa.malilib.gui.button.ButtonGeneric;
import fi.dy.masa.malilib.render.GuiContext;
import fi.dy.masa.malilib.util.StringUtils;
import fi.dy.masa.malilib.util.input.ScanCodes;

final class GuiLvcUnsavedChangesDialog extends GuiLvcPanelDialog
{
    private static final int DIALOG_WIDTH = 310;
    private static final int PADDING = 10;
    private static final int TEXT_Y = 26;
    private static final int LINE_HEIGHT = 12;
    private static final int PARAGRAPH_GAP = 5;
    private static final int BUTTON_HEIGHT = 20;
    private static final int BUTTON_GAP = 4;
    private static final int BUTTON_MIN_WIDTH = 60;
    private static final int BUTTON_TEXT_PADDING = 18;
    private static final int NEXT_STEP_COLOR = 0xFFFFFFFF;
    private static final int TEXT_COLOR = 0xFFB0B0B0;
    private static final int BLOCKED_COLOR = 0xFFFFAA00;

    private final String nextStep;
    @Nullable private final String saveBlockedKey;
    private final Runnable save;
    private final Runnable discard;
    private List<Paragraph> paragraphs = List.of();
    private boolean handled;

    GuiLvcUnsavedChangesDialog(Screen parent, String nextStep, @Nullable String saveBlockedKey, Runnable save, Runnable discard)
    {
        super(parent, "gitmatica.gui.title.lvc_project.unsaved_changes", DIALOG_WIDTH, 100, PADDING);
        this.nextStep = nextStep;
        this.saveBlockedKey = saveBlockedKey;
        this.save = save;
        this.discard = discard;
    }

    @Override
    public void initGui()
    {
        this.clearElements();
        Paragraph next = this.paragraph(StringUtils.translate("gitmatica.gui.message.lvc_project.unsaved_changes.next", this.nextStep), NEXT_STEP_COLOR);
        Paragraph explanation = this.paragraph(StringUtils.translate("gitmatica.gui.message.lvc_project.unsaved_changes"), TEXT_COLOR);
        this.paragraphs = this.saveBlockedKey == null ? List.of(next, explanation) :
                List.of(next, explanation, this.paragraph(StringUtils.translate(this.saveBlockedKey), BLOCKED_COLOR));
        int textHeight = this.paragraphs.stream().mapToInt(paragraph -> paragraph.lines().size() * LINE_HEIGHT + PARAGRAPH_GAP).sum();
        this.setWidthAndHeight(DIALOG_WIDTH, TEXT_Y + textHeight + 4 + BUTTON_HEIGHT + PADDING);
        this.centerOnScreen();
        this.createButtons();
    }

    @Override
    public boolean onKeyTyped(KeyEvent input)
    {
        if (input.key() == ScanCodes.SCAN_ESCAPE)
        {
            this.choose(() -> {});
            return true;
        }

        return super.onKeyTyped(input);
    }

    @Override
    protected void drawPanelContents(GuiContext ctx, int mouseX, int mouseY)
    {
        int y = this.dialogTop + TEXT_Y;

        for (Paragraph paragraph : this.paragraphs)
        {
            for (String line : paragraph.lines())
            {
                this.drawStringWithShadow(ctx, line, this.dialogLeft + PADDING, y, paragraph.color());
                y += LINE_HEIGHT;
            }

            y += PARAGRAPH_GAP;
        }
    }

    private void createButtons()
    {
        int x = this.dialogLeft + PADDING;
        x = this.createButton(x, "gitmatica.gui.button.lvc_project.unsaved_changes.save", this.save, this.saveBlockedKey);
        x = this.createButton(x, "gitmatica.gui.button.lvc_project.unsaved_changes.discard", this.discard, null);
        this.createButton(x, "malilib.gui.button.cancel", () -> {}, null);
    }

    private int createButton(int x, String labelKey, Runnable action, @Nullable String blockedKey)
    {
        String label = StringUtils.translate(labelKey);
        int width = Math.max(BUTTON_MIN_WIDTH, this.getStringWidth(label) + BUTTON_TEXT_PADDING);
        int y = this.dialogTop + this.dialogHeight - PADDING - BUTTON_HEIGHT;
        ButtonGeneric button = new ButtonLvcExplained(x, y, width, BUTTON_HEIGHT, label);

        if (blockedKey != null)
        {
            button.setEnabled(false);
            button.setHoverStrings(blockedKey);
        }

        this.addButton(button, (clicked, mouseButton) -> { this.choose(action); return true; });
        return x + width + BUTTON_GAP;
    }

    private void choose(Runnable action)
    {
        if (!this.handled)
        {
            this.handled = true;
            this.closeGui(true);
            action.run();
        }
    }

    private Paragraph paragraph(String text, int color)
    {
        return new Paragraph(LvcGuiText.wrapTextToWidth(text, DIALOG_WIDTH - PADDING * 2, this::getStringWidth), color);
    }

    private record Paragraph(List<String> lines, int color)
    {
    }
}
