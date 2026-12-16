package me.arnavpmr.lvc.litematica.export;

import java.nio.file.Files;
import java.nio.file.Path;
import javax.annotation.Nullable;
import me.arnavpmr.lvc.litematica.util.LvcLitematicExportFiles.LitematicExportFile;
import fi.dy.masa.litematica.schematic.LitematicaSchematic;
import fi.dy.masa.malilib.util.FileNameUtils;

public record LvcExportFileChoice(@Nullable LitematicExportFile file, @Nullable String errorKey, Object errorArgument)
{
    public static LvcExportFileChoice resolve(@Nullable Path directory, @Nullable String typedName, boolean overwrite)
    {
        String fileName = FileNameUtils.generateSimpleUnicodeSafeFileName(typedName == null ? "" : typedName.trim());

        if (FileNameUtils.doesFileNameContainIllegalCharacters(fileName))
        {
            fileName = FileNameUtils.generateSafeFileName(fileName);
        }

        if (directory == null || !Files.isDirectory(directory))
        {
            return error("litematica.error.schematic_save.invalid_directory",
                    directory == null ? "" : directory.toAbsolutePath());
        }

        if (fileName.isEmpty() || fileName.equals(LitematicaSchematic.FILE_EXTENSION))
        {
            return error("litematica.error.schematic_save.invalid_schematic_name", fileName);
        }

        if (!fileName.endsWith(LitematicaSchematic.FILE_EXTENSION))
        {
            fileName = fileName + LitematicaSchematic.FILE_EXTENSION;
        }

        Path path = directory.resolve(fileName).normalize();

        if (!directory.toAbsolutePath().normalize().equals(path.toAbsolutePath().getParent()))
        {
            return error("litematica.error.schematic_save.invalid_schematic_name", fileName);
        }

        if (Files.exists(path) && (!overwrite || !Files.isRegularFile(path)))
        {
            return error("litematica.error.schematic_write_to_file_failed.exists", fileName);
        }

        return new LvcExportFileChoice(new LitematicExportFile(path, fileName), null, "");
    }

    public boolean valid()
    {
        return this.file != null;
    }

    private static LvcExportFileChoice error(String key, Object argument)
    {
        return new LvcExportFileChoice(null, key, argument);
    }
}
