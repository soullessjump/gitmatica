package me.arnavpmr.lvc.gui;

import java.nio.file.Path;
import java.util.Optional;
import javax.annotation.Nullable;
import me.arnavpmr.lvc.litematica.export.LvcExportFileChoice;
import me.arnavpmr.lvc.litematica.export.LvcExportOriginPolicy;
import me.arnavpmr.lvc.litematica.export.LvcVersionExportRequest;
import me.arnavpmr.lvc.litematica.export.LvcVersionExportTarget;
import me.arnavpmr.lvc.litematica.export.LvcVersionExportWorkflow;
import me.arnavpmr.lvc.litematica.semantic.LvcExportResult;
import me.arnavpmr.lvc.litematica.task.LvcSemanticExportTask;
import me.arnavpmr.lvc.core.task.LvcTaskCallbacks;
import me.arnavpmr.lvc.core.task.LvcTaskRegistry;
import me.arnavpmr.lvc.litematica.task.LvcTaskScheduling;
import net.minecraft.client.gui.screens.Screen;
import fi.dy.masa.litematica.data.DataManager;
import fi.dy.masa.litematica.gui.GuiSchematicSaveBase;
import fi.dy.masa.litematica.gui.Icons;
import fi.dy.masa.malilib.gui.GuiBase;
import fi.dy.masa.malilib.gui.Message.MessageType;
import fi.dy.masa.malilib.gui.button.IButtonActionListener;
import fi.dy.masa.malilib.gui.widgets.WidgetCheckBox;
import fi.dy.masa.malilib.util.GuiUtils;
import fi.dy.masa.malilib.util.StringUtils;

public class GuiLvcExportVersion extends GuiSchematicSaveBase
{
    private final LvcVersionExportTarget target;
    private boolean useManualOrigin;
    private boolean prefilled;
    private boolean exporting;

    public GuiLvcExportVersion(LvcVersionExportTarget target)
    {
        super(null);
        this.target = target;
        this.title = StringUtils.translate("gitmatica.gui.title.export_version", target.projectName(), target.shortId());
        this.defaultText = target.suggestedFileName();
    }

    public static void open(LvcVersionExportTarget target, @Nullable Screen parent)
    {
        GuiLvcExportVersion gui = new GuiLvcExportVersion(target);
        gui.setParent(parent);
        GuiBase.openGui(gui);
    }

    @Override
    public String getBrowserContext()
    {
        return "schematic_save";
    }

    @Override
    public Path getDefaultDirectory()
    {
        return DataManager.getSchematicsBaseDirectory();
    }

    @Override
    public void initGui()
    {
        super.initGui();

        this.removeWidget(this.checkboxIgnoreEntities);
        this.removeWidget(this.checkboxSaveFromSchematicWorld);
        this.removeWidget(this.checkboxVisibleOnly);
        this.removeWidget(this.checkboxIncludeSupportBlocks);

        if (!this.prefilled)
        {
            this.setTextFieldText(this.defaultText);
            this.prefilled = true;
        }

        int x = this.textField.getXWrapper() + this.textField.getWidthWrapper() + 4;
        WidgetCheckBox checkbox = new WidgetCheckBox(x, 28, Icons.CHECKBOX_UNSELECTED, Icons.CHECKBOX_SELECTED,
                StringUtils.translate("gitmatica.gui.label.export_version.manual_origin"),
                StringUtils.translate("gitmatica.gui.label.export_version.manual_origin.hover"));
        checkbox.setChecked(this.useManualOrigin, false);
        checkbox.setListener(widget -> this.useManualOrigin = widget.isChecked());
        this.addWidget(checkbox);
    }

    @Override
    protected IButtonActionListener createButtonListener(ButtonType type)
    {
        return (button, mouseButton) -> this.save();
    }

    private void save()
    {
        if (this.getListWidget() == null)
        {
            return;
        }

        if (this.exporting)
        {
            this.addMessage(MessageType.ERROR, "gitmatica.error.lvc_project.operation_running",
                    LvcVersionExportWorkflow.OPERATION_NAME);
            return;
        }

        Path directory = this.getListWidget().getCurrentDirectory();
        boolean overwrite = GuiBase.isShiftDown();
        LvcExportFileChoice choice = LvcExportFileChoice.resolve(directory, this.getTextFieldText(), overwrite);

        if (!choice.valid())
        {
            this.addMessage(MessageType.ERROR, choice.errorKey(), choice.errorArgument());
            return;
        }

        LvcVersionExportRequest request = new LvcVersionExportRequest(this.target, directory, choice.file(), overwrite,
                LvcExportOriginPolicy.of(this.useManualOrigin));
        Optional<LvcSemanticExportTask> task = LvcVersionExportWorkflow.start(request, LvcTaskCallbacks.of(
                this::onExported,
                e -> this.onFinished(MessageType.ERROR, "gitmatica.error.lvc_project.export_failed", e.getMessage()),
                () -> this.onFinished(MessageType.INFO, "gitmatica.message.lvc_project.task_aborted",
                        LvcVersionExportWorkflow.OPERATION_NAME)
        ), LvcTaskScheduling::scheduleClient);

        if (task.isEmpty())
        {
            this.addMessage(MessageType.ERROR, "gitmatica.error.lvc_project.operation_running",
                    LvcTaskRegistry.activeOperationName());
            return;
        }

        this.exporting = true;
        this.addMessage(MessageType.INFO, "gitmatica.message.lvc_project.task_started", LvcVersionExportWorkflow.OPERATION_NAME);
    }

    private void onExported(LvcExportResult result)
    {
        this.onFinished(MessageType.SUCCESS, "gitmatica.message.export_version.saved", result.fileName());
    }

    private void onFinished(MessageType type, String key, Object argument)
    {
        this.exporting = false;
        LvcGuiMessages.show(type, key, argument);

        if (GuiUtils.getCurrentScreen() == this && this.getListWidget() != null)
        {
            this.getListWidget().refreshEntries();
            this.getListWidget().clearSchematicMetadataCache();
        }
    }
}
