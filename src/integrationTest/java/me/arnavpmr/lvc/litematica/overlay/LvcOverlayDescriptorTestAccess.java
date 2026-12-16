package me.arnavpmr.lvc.litematica.overlay;

import java.nio.file.Path;

public final class LvcOverlayDescriptorTestAccess
{
    private LvcOverlayDescriptorTestAccess()
    {
    }

    public static void write(Path repositoryDirectory, String commitId, String siteId, Path cacheFile, String revision)
    {
        LvcTrackingOverlayDescriptorStore.write(repositoryDirectory, new LvcTrackingOverlayDescriptor(commitId, null, siteId,
                "minecraft:overworld", cacheFile.toAbsolutePath().normalize().toString(), "overlay", revision));
    }
}
