package me.arnavpmr.lvc.litematica.gui;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import me.arnavpmr.lvc.core.task.LvcOperationHandle;
import me.arnavpmr.lvc.core.task.LvcTaskRegistry;
import net.minecraft.client.gui.screens.Screen;

import fi.dy.masa.malilib.render.GuiContext;
import fi.dy.masa.malilib.util.StringUtils;

final class GuiLvcBusyDialog extends GuiLvcPanelDialog
{
    private static final int DIALOG_WIDTH = 300;
    private static final int PADDING = 10;
    private static final int TEXT_Y = 26;
    private static final int LINE_HEIGHT = 12;
    private static final int BUTTON_HEIGHT = 20;
    private static final int TEXT_COLOR = 0xFFE0E0E0;

    private final LvcOperationHandle blocking;
    private final Runnable retry;
    private final boolean canEnd;
    private boolean waiting;
    private List<String> lines = List.of();

    GuiLvcBusyDialog(Screen parent, LvcOperationHandle blocking, Runnable retry, boolean waitAtOnce)
    {
        super(parent, "gitmatica.gui.title.busy", DIALOG_WIDTH, 90, PADDING);
        this.blocking = blocking;
        this.retry = retry;
        this.canEnd = LvcTaskRegistry.endingOf(blocking).isPresent();
        this.waiting = waitAtOnce && !this.canEnd;
    }

    @Override
    public void initGui()
    {
        this.clearElements();
        String messageKey = this.waiting ? "gitmatica.gui.message.busy.waiting" :
                this.canEnd ? "gitmatica.gui.message.busy.end" : "gitmatica.gui.message.busy.wait";
        this.lines = LvcGuiText.wrapTextToWidth(StringUtils.translate(messageKey, describe(this.blocking)),
                DIALOG_WIDTH - PADDING * 2, this::getStringWidth);
        this.setWidthAndHeight(DIALOG_WIDTH, TEXT_Y + this.lines.size() * LINE_HEIGHT + 8 + BUTTON_HEIGHT + PADDING);
        this.centerOnScreen();

        LvcButtonRowLayout buttons = new LvcButtonRowLayout(this.dialogLeft + PADDING,
                this.dialogTop + this.dialogHeight - PADDING - BUTTON_HEIGHT, BUTTON_HEIGHT, 4, 60, 18, this::getStringWidth);

        if (!this.waiting)
        {
            String key = this.canEnd ? "gitmatica.gui.button.busy.end" : "gitmatica.gui.button.busy.wait";
            this.addButton(buttons.next(StringUtils.translate(key)), (button, mouseButton) -> { this.proceed(); return true; });
        }

        this.addButton(buttons.next(StringUtils.translate("malilib.gui.button.cancel")),
                (button, mouseButton) -> { this.closeGui(true); return true; });
    }

    @Override
    public void tick()
    {
        super.tick();

        if (this.waiting && !LvcTaskRegistry.hasActiveOperation())
        {
            this.closeGui(true);
            LvcBusyOperation.resume(this.retry);
        }
    }

    @Override
    protected void drawPanelContents(GuiContext ctx, int mouseX, int mouseY)
    {
        int y = this.dialogTop + TEXT_Y;

        for (String line : this.lines)
        {
            this.drawStringWithShadow(ctx, line, this.dialogLeft + PADDING, y, TEXT_COLOR);
            y += LINE_HEIGHT;
        }
    }

    private void proceed()
    {
        this.waiting = true;
        LvcTaskRegistry.endingOf(this.blocking).map(LvcTaskRegistry.Ending::action).ifPresent(Runnable::run);
        this.initGui();
    }

    private static String describe(LvcOperationHandle operation)
    {
        String name = operation.name().startsWith("LVC ") ? operation.name().substring(4) : operation.name();
        String key = "gitmatica.gui.label.operation." + name.toLowerCase(Locale.ROOT).replace(' ', '_');
        String translated = StringUtils.translate(key);
        String label = translated.equals(key) ? name : translated;
        Path directory = operation.repositoryDirectory();
        return Files.isDirectory(directory.resolve(".git")) ? label + " (" + directory.getFileName() + ")" : label;
    }
}
