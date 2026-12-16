package me.arnavpmr.lvc.litematica.gui;

import java.nio.file.Files;
import java.nio.file.Path;
import javax.annotation.Nullable;
import net.minecraft.client.gui.screens.Screen;

import fi.dy.masa.litematica.data.DataManager;
import fi.dy.masa.litematica.gui.GuiSchematicBrowserBase;
import fi.dy.masa.litematica.schematic.LitematicaSchematic;
import fi.dy.masa.litematica.util.FileType;
import fi.dy.masa.malilib.gui.GuiBase;
import fi.dy.masa.malilib.gui.Message.MessageType;
import fi.dy.masa.malilib.gui.button.ButtonGeneric;
import fi.dy.masa.malilib.gui.widgets.WidgetFileBrowserBase.DirectoryEntry;
import fi.dy.masa.malilib.gui.widgets.WidgetFileBrowserBase.DirectoryEntryType;
import fi.dy.masa.malilib.util.StringUtils;

public class GuiLvcImportLitematic extends GuiSchematicBrowserBase
{
    public GuiLvcImportLitematic()
    {
        super(12, 24);
        this.title = StringUtils.translate("gitmatica.gui.title.import_litematic");
    }

    public static void open(@Nullable Screen parent)
    {
        GuiLvcImportLitematic gui = new GuiLvcImportLitematic();
        gui.setParent(parent);
        GuiBase.openGui(gui);
    }

    @Override
    public String getBrowserContext()
    {
        return "schematic_load";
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
        ButtonGeneric button = new ButtonGeneric(10, this.height - 26, -1, 20,
                StringUtils.translate("gitmatica.gui.button.loaded_schematics.lvc_create_project"));
        this.addButton(button, (pressed, mouseButton) -> { this.createFromSelectedFile(); return true; });
    }

    private void createFromSelectedFile()
    {
        DirectoryEntry entry = this.getListWidget().getLastSelectedEntry();

        if (entry == null || entry.getType() != DirectoryEntryType.FILE)
        {
            this.addMessage(MessageType.ERROR, "litematica.error.schematic_load.no_schematic_selected");
            return;
        }

        Path file = entry.getFullPath();

        if (FileType.fromFile(file) != FileType.LITEMATICA_SCHEMATIC)
        {
            this.addMessage(MessageType.ERROR, "gitmatica.error.lvc_project.import_not_litematic");
            return;
        }

        if (!Files.isReadable(file))
        {
            this.addMessage(MessageType.ERROR, "litematica.error.schematic_load.cant_read_file", entry.name());
            return;
        }

        LitematicaSchematic schematic = LitematicaSchematic.createFromFile(entry.getDirectory(), entry.name());

        if (schematic == null)
        {
            this.addMessage(MessageType.ERROR, "litematica.error.schematic_load.cant_read_file", entry.name());
            return;
        }

        LvcImportProjectAction.prompt(schematic, null, this);
    }
}
