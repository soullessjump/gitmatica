package me.arnavpmr.lvc.litematica.overlay;

import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import me.arnavpmr.lvc.core.model.LvcPlacementFrame;
import me.arnavpmr.lvc.mc.capture.LvcMinecraftWorldReader;
import me.arnavpmr.lvc.mc.world.LvcWorldIdentity;

final class LvcTrackingOverlayRegistry
{
    private static final Map<Path, LvcTrackingOverlayEntry> ENTRIES = new HashMap<>();
    private static final Map<Path, RememberedFrame> FRAMES = new HashMap<>();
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
    static LvcPlacementFrame frame(Path repositoryDirectory)
    {
        RememberedFrame remembered = FRAMES.get(key(repositoryDirectory));
        return remembered != null && Objects.equals(remembered.world(), LvcWorldIdentity.current()) &&
                Objects.equals(remembered.dimension(), currentDimension()) ? remembered.frame() : null;
    }

    static void putFrame(Path repositoryDirectory, LvcPlacementFrame frame)
    {
        FRAMES.put(key(repositoryDirectory),
                new RememberedFrame(LvcWorldIdentity.current(), currentDimension(), frame));
    }

    static void removeFrame(Path repositoryDirectory)
    {
        FRAMES.remove(key(repositoryDirectory));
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

    private record RememberedFrame(@Nullable String world, @Nullable String dimension, LvcPlacementFrame frame)
    {
    }
}
