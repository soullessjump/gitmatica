package me.arnavpmr.lvc.litematica.overlay;

import java.nio.file.Path;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import me.arnavpmr.lvc.core.LvcReference;
import me.arnavpmr.lvc.core.model.LvcSitePlacement;
import me.arnavpmr.lvc.core.placement.LvcPlacementMemory;
import me.arnavpmr.lvc.mc.capture.LvcMinecraftWorldReader;
import me.arnavpmr.lvc.mc.world.LvcWorldIdentity;
import fi.dy.masa.malilib.util.FileUtils;

public final class LvcRememberedPlacements
{
    @Nullable private static LvcPlacementMemory memory;

    private LvcRememberedPlacements()
    {
    }

    public static void remember(Path repositoryDirectory, LvcSitePlacement placement)
    {
        String world = LvcWorldIdentity.current();

        if (world != null)
        {
            memory().remember(world, projectKey(repositoryDirectory), placement);
        }
    }

    public static void forgetProject(Path repositoryDirectory)
    {
        if (Minecraft.getInstance() != null)
        {
            memory().forgetProject(projectKey(repositoryDirectory));
        }
    }

    @Nullable
    static LvcSitePlacement find(Path repositoryDirectory, String dimension)
    {
        String world = LvcWorldIdentity.current();
        return world == null ? null : memory().find(world, projectKey(repositoryDirectory), dimension);
    }

    @Nullable
    static LvcSitePlacement findInCurrentDimension(Path repositoryDirectory)
    {
        Minecraft minecraft = Minecraft.getInstance();
        return minecraft == null || minecraft.level == null ? null :
                find(repositoryDirectory, LvcMinecraftWorldReader.dimensionId(minecraft.level));
    }

    static void rememberIfNew(Path repositoryDirectory, LvcSitePlacement placement)
    {
        if (find(repositoryDirectory, placement.dimension()) == null)
        {
            remember(repositoryDirectory, placement);
        }
    }

    private static String projectKey(Path repositoryDirectory)
    {
        return LvcPlacementMemory.projectKey(Minecraft.getInstance().gameDirectory.toPath(), repositoryDirectory);
    }

    private static synchronized LvcPlacementMemory memory()
    {
        if (memory == null)
        {
            memory = new LvcPlacementMemory(FileUtils.getConfigDirectory()
                    .resolve(LvcReference.MOD_ID).resolve(LvcPlacementMemory.FILE_NAME));
        }

        return memory;
    }
}
