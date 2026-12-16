package me.arnavpmr.lvc.litematica.importer;

import me.arnavpmr.lvc.core.importer.LvcLitematicImportException;
import java.io.IOException;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Stream;
import net.minecraft.core.BlockPos;
import me.arnavpmr.lvc.core.LvcPlayerIdentity;
import me.arnavpmr.lvc.core.model.LvcIntPosition;
import me.arnavpmr.lvc.core.model.LvcManifest;
import me.arnavpmr.lvc.core.model.LvcSitePlacement;
import me.arnavpmr.lvc.litematica.project.LvcProjectPaths;
import me.arnavpmr.lvc.litematica.project.LvcProjectSelectionStorage;
import me.arnavpmr.lvc.core.semantic.LvcProjectCreationResult;
import me.arnavpmr.lvc.core.storage.LvcSemanticRepository;

import fi.dy.masa.litematica.schematic.LitematicaSchematic;
import fi.dy.masa.litematica.schematic.SchematicMetadata;

public final class LvcLitematicProjectImport
{
    private LvcLitematicProjectImport()
    {
    }

    public static LvcProjectCreationResult importProject(Path gameRunDirectory, String projectName,
                                                         LvcLitematicImportSource source, String commitMessage,
                                                         BlockPos placementOrigin, String dimensionId,
                                                         LvcPlayerIdentity player) throws Exception
    {
        Objects.requireNonNull(gameRunDirectory, "gameRunDirectory");
        Objects.requireNonNull(source, "source");
        String displayName = LvcProjectPaths.normalizeDisplayName(projectName);
        LvcProjectSelectionStorage.validateProjectName(displayName);

        if (!source.problems().isEmpty())
        {
            throw new LvcLitematicImportException(source.problems());
        }

        Path repositoryDirectory = LvcProjectPaths.repositoryDirectory(gameRunDirectory, displayName);

        if (Files.exists(repositoryDirectory))
        {
            throw new FileAlreadyExistsException(repositoryDirectory.toString());
        }

        LvcManifest.Site site = new LvcManifest.Site("main", displayName, dimensionId, source.manifestRegions(), Map.of());
        LvcSitePlacement placement = LvcProjectSelectionStorage.createSitePlacement(placementOrigin, dimensionId);
        Files.createDirectories(repositoryDirectory);

        try
        {
            LvcSemanticRepository.CommitResult result = LvcSemanticRepository.initProject(
                    repositoryDirectory,
                    displayName,
                    site,
                    placement,
                    source.reader(new LvcIntPosition(placementOrigin.getX(), placementOrigin.getY(), placementOrigin.getZ())),
                    player,
                    commitMessage);
            return new LvcProjectCreationResult(repositoryDirectory, result.commit().getName());
        }
        catch (Exception e)
        {
            deleteRecursively(repositoryDirectory);
            throw e;
        }
    }

    public static String commitMessage(LitematicaSchematic schematic, String fileName)
    {
        SchematicMetadata metadata = schematic.getMetadata();
        StringBuilder message = new StringBuilder("Imported ").append(fileName);
        appendLine(message, "Schematic name", metadata.getName());
        appendLine(message, "Author", metadata.getAuthor());
        appendLine(message, "Description", metadata.getDescription());

        if (metadata.getTimeCreated() > 0L)
        {
            appendLine(message, "Created", Instant.ofEpochMilli(metadata.getTimeCreated()).toString());
        }

        return message.toString();
    }

    private static void appendLine(StringBuilder message, String label, String value)
    {
        if (value == null || value.isBlank())
        {
            return;
        }

        message.append(message.indexOf("\n") < 0 ? "\n\n" : "\n").append(label).append(": ").append(value.trim());
    }

    private static void deleteRecursively(Path directory) throws IOException
    {
        if (!Files.exists(directory))
        {
            return;
        }

        try (Stream<Path> paths = Files.walk(directory))
        {
            List<Path> ordered = paths.sorted(Comparator.reverseOrder()).toList();

            for (Path path : ordered)
            {
                path.toFile().setWritable(true);
                Files.deleteIfExists(path);
            }
        }
    }
}
