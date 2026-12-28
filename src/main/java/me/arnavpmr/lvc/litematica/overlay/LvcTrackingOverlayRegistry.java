package me.arnavpmr.lvc.litematica.overlay;

import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import me.arnavpmr.lvc.mc.capture.LvcMinecraftWorldReader;
import me.arnavpmr.lvc.mc.world.LvcWorldIdentity;

final class LvcTrackingOverlayRegistry
{
    private static final Map<Path, LvcTrackingOverlayEntry> ENTRIES = new HashMap<>();
    private static final Map<Path, RememberedOrigin> ORIGINS = new HashMap<>();
    private static final Map<Path, String> SELECTED_SUB_REGIONS = new HashMap<>();

    private LvcTrackingOverlayRegistry()
    {
    }

    @Nullable
    static LvcTrackingOverlayEntry entry(Path repositoryDirectory)
    {
        return ENTRIES.get(key(repositoryDirectory));
    }

    static void put(Path repositoryDirectory, LvcTrackingOverlayEntry entry)
    {
        Path key = key(repositoryDirectory);
        ENTRIES.put(key, entry);
        LvcManualOriginMarkerRegistry.track(
                key, entry.overlay().placement());
    }

    @Nullable
    static LvcTrackingOverlayEntry remove(Path repositoryDirectory)
    {
        Path key = key(repositoryDirectory);
        LvcManualOriginMarkerRegistry.remove(key);
        return ENTRIES.remove(key);
    }

    @Nullable
    static BlockPos origin(Path repositoryDirectory)
    {
        RememberedOrigin remembered = ORIGINS.get(key(repositoryDirectory));
        return remembered != null && Objects.equals(remembered.world(), LvcWorldIdentity.current()) &&
                Objects.equals(remembered.dimension(), currentDimension()) ? remembered.origin() : null;
    }

    static void putOrigin(Path repositoryDirectory, BlockPos origin)
    {
        ORIGINS.put(key(repositoryDirectory),
                new RememberedOrigin(LvcWorldIdentity.current(), currentDimension(), origin.immutable()));
    }

    static void removeOrigin(Path repositoryDirectory)
    {
        ORIGINS.remove(key(repositoryDirectory));
    }

    @Nullable
    static String selectedSubRegion(Path repositoryDirectory)
    {
        return SELECTED_SUB_REGIONS.get(key(repositoryDirectory));
    }

    static void putSelectedSubRegion(Path repositoryDirectory, @Nullable String regionName)
    {
        Path key = key(repositoryDirectory);

        if (regionName == null)
        {
            SELECTED_SUB_REGIONS.remove(key);
        }
        else
        {
            SELECTED_SUB_REGIONS.put(key, regionName);
        }
    }

    static void removeSelectedSubRegion(Path repositoryDirectory)
    {
        SELECTED_SUB_REGIONS.remove(key(repositoryDirectory));
    }

    static Path key(Path repositoryDirectory)
    {
        return repositoryDirectory.toAbsolutePath().normalize();
    }

    @Nullable
    private static String currentDimension()
    {
        Minecraft minecraft = Minecraft.getInstance();
        return minecraft == null || minecraft.level == null ? null : LvcMinecraftWorldReader.dimensionId(minecraft.level);
    }

    private record RememberedOrigin(@Nullable String world, @Nullable String dimension, BlockPos origin)
    {
    }
}
