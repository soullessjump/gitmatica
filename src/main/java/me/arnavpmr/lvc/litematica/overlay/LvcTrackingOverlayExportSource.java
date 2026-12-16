package me.arnavpmr.lvc.litematica.overlay;

import java.io.IOException;
import java.nio.file.Path;
import java.util.Objects;
import javax.annotation.Nullable;
import org.eclipse.jgit.lib.ObjectId;
import me.arnavpmr.lvc.litematica.export.LvcVersionExportTarget;
import me.arnavpmr.lvc.core.storage.LvcRepository;

public final class LvcTrackingOverlayExportSource
{
    private LvcTrackingOverlayExportSource()
    {
    }

    public static LvcVersionExportTarget resolve(Path repositoryDirectory, @Nullable Path schematicFile) throws IOException
    {
        Objects.requireNonNull(repositoryDirectory, "repositoryDirectory");
        ObjectId head = LvcRepository.resolveHead(repositoryDirectory);

        if (head == null)
        {
            throw new IOException("The project has no saved version to export");
        }

        LvcTrackingOverlayDescriptor descriptor = descriptorFor(repositoryDirectory, schematicFile);

        if (descriptor == null)
        {
            return LvcVersionExportTarget.forCommit(repositoryDirectory, head.getName(), null);
        }

        if (LvcTrackingOverlayRevision.PARENT.serializedName().equals(descriptor.revision()) &&
                head.getName().equals(descriptor.commitId()))
        {
            throw new IOException("The first version has no parent version to export");
        }

        return LvcVersionExportTarget.forCommit(repositoryDirectory, descriptor.commitId(), descriptor.siteId());
    }

    @Nullable
    private static LvcTrackingOverlayDescriptor descriptorFor(Path repositoryDirectory, @Nullable Path schematicFile)
    {
        if (schematicFile == null)
        {
            return null;
        }

        LvcTrackingOverlayEntry entry = LvcTrackingOverlayRegistry.entry(repositoryDirectory);
        LvcTrackingOverlayDescriptor descriptor = entry != null && entry.descriptor() != null ?
                entry.descriptor() : LvcTrackingOverlayDescriptorStore.read(repositoryDirectory);
        Path descriptorFile = descriptor != null ? descriptor.cacheFilePath() : null;

        if (descriptorFile == null || !descriptorFile.equals(schematicFile.toAbsolutePath().normalize()))
        {
            return null;
        }

        return descriptor;
    }
}
