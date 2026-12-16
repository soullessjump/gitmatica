package me.arnavpmr.lvc.litematica.semantic;

import me.arnavpmr.lvc.mc.semantic.LvcProjectEditorState;
import me.arnavpmr.lvc.core.storage.LvcSemanticRepository;
import me.arnavpmr.lvc.overlay.LvcTrackingOverlayService;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import net.minecraft.core.BlockPos;
import me.arnavpmr.lvc.core.LvcUserActionException;
import me.arnavpmr.lvc.core.model.LvcManifest;
import me.arnavpmr.lvc.core.model.LvcSitePlacement;

public final class LvcSemanticProjectEditor
{
    private LvcSemanticProjectEditor()
    {
    }

    public static LvcProjectEditorState readState(Path repositoryDirectory) throws IOException
    {
        ActiveSemanticProject project = readActiveProject(repositoryDirectory);
        BlockPos placementOrigin = blockPosFromList(project.placement().origin());
        BlockPos manualOrigin = addExact(
                placementOrigin,
                blockPosFromList(project.site().manualOrigin()));
        return new LvcProjectEditorState(
                project.manifest().name(),
                placementOrigin,
                manualOrigin,
                project.site().regions()
        );
    }

    public static void updateProjectName(Path repositoryDirectory, String projectName) throws IOException
    {
        Objects.requireNonNull(projectName, "projectName");
        validateProjectName(projectName);

        ActiveSemanticProject project = readActiveProject(repositoryDirectory);
        String normalizedName = projectName.trim();
        LvcManifest manifestWithSiteName = project.manifest().withSite(project.siteId(), project.site().withName(normalizedName));
        LvcManifest updatedManifest = new LvcManifest(
                manifestWithSiteName.format(),
                normalizedName,
                manifestWithSiteName.content(),
                manifestWithSiteName.sites()
        ).validate();

        LvcSemanticRepository.writeVersionedProjectFiles(repositoryDirectory, updatedManifest);
    }

    public static boolean updatePlacementOrigin(Path repositoryDirectory, BlockPos origin) throws IOException
    {
        Objects.requireNonNull(origin, "origin");

        if (!LvcTrackingOverlayService.updateTrackingOverlayOrigin(repositoryDirectory, origin))
        {
            throw new LvcUserActionException(LvcUserActionException.Reason.MISSING_PLACEMENT,
                    "Load the Gitmatica project placement before editing its origin");
        }

        return true;
    }

    public static boolean updateManualOrigin(
            Path repositoryDirectory,
            BlockPos relativeOrigin) throws IOException
    {
        Objects.requireNonNull(relativeOrigin, "relativeOrigin");
        ActiveSemanticProject project = readActiveProject(repositoryDirectory);
        return updateManualOrigin(repositoryDirectory, project, relativeOrigin);
    }

    public static boolean updateManualOriginFromWorld(
            Path repositoryDirectory,
            BlockPos worldOrigin) throws IOException
    {
        Objects.requireNonNull(worldOrigin, "worldOrigin");
        ActiveSemanticProject project = readActiveProject(repositoryDirectory);
        BlockPos placementOrigin = blockPosFromList(project.placement().origin());
        BlockPos relativeOrigin = subtractExact(worldOrigin, placementOrigin);
        return updateManualOrigin(repositoryDirectory, project, relativeOrigin);
    }

    private static boolean updateManualOrigin(
            Path repositoryDirectory,
            ActiveSemanticProject project,
            BlockPos relativeOrigin) throws IOException
    {
        List<Integer> coordinates = blockPosToList(relativeOrigin);

        if (project.site().manualOrigin().equals(coordinates))
        {
            return false;
        }

        LvcManifest updatedManifest = project.manifest().withSiteManualOrigin(
                project.siteId(), coordinates);
        LvcSemanticRepository.writeVersionedProjectFiles(
                repositoryDirectory, updatedManifest);
        return true;
    }

    public static void updateRegionDefinition(Path repositoryDirectory, String currentName,
                                              String name, BlockPos min, BlockPos size) throws IOException
    {
        Objects.requireNonNull(currentName, "currentName");
        Objects.requireNonNull(name, "name");
        Objects.requireNonNull(min, "min");
        Objects.requireNonNull(size, "size");

        if (name.isBlank())
        {
            throw new IllegalArgumentException("LVC region name must not be blank");
        }

        ActiveSemanticProject project = readActiveProject(repositoryDirectory);
        String normalizedName = name.trim();
        validateUniqueRegionName(project.site().regions(), currentName, normalizedName);
        List<LvcManifest.Region> regions = new ArrayList<>(project.site().regions().size());
        boolean replaced = false;

        for (LvcManifest.Region region : project.site().regions())
        {
            if (region.name().equals(currentName))
            {
                regions.add(new LvcManifest.Region(normalizedName, blockPosToList(min), blockPosToList(size)));
                replaced = true;
            }
            else
            {
                regions.add(region);
            }
        }

        if (!replaced)
        {
            throw new IOException("Unknown LVC sub-region name: " + currentName);
        }

        writeRegions(repositoryDirectory, project, regions);
    }

    public static LvcManifest.Region createRegion(Path repositoryDirectory, String name, BlockPos min, BlockPos size) throws IOException
    {
        Objects.requireNonNull(name, "name");
        Objects.requireNonNull(min, "min");
        Objects.requireNonNull(size, "size");

        if (name.isBlank())
        {
            throw new IllegalArgumentException("LVC region name must not be blank");
        }

        ActiveSemanticProject project = readActiveProject(repositoryDirectory);
        validateUniqueRegionName(project.site().regions(), null, name);
        LvcManifest.Region region = new LvcManifest.Region(
                name.trim(),
                blockPosToList(min),
                blockPosToList(size)
        );
        List<LvcManifest.Region> regions = new ArrayList<>(project.site().regions());
        regions.add(region);
        writeRegions(repositoryDirectory, project, regions);
        return region;
    }

    public static void deleteRegion(Path repositoryDirectory, String name) throws IOException
    {
        Objects.requireNonNull(name, "name");

        ActiveSemanticProject project = readActiveProject(repositoryDirectory);

        if (project.site().regions().size() <= 1)
        {
            throw new IOException("LVC project must keep at least one sub-region");
        }

        List<LvcManifest.Region> regions = new ArrayList<>(project.site().regions().size());
        boolean removed = false;

        for (LvcManifest.Region region : project.site().regions())
        {
            if (region.name().equals(name))
            {
                removed = true;
            }
            else
            {
                regions.add(region);
            }
        }

        if (!removed)
        {
            throw new IOException("Unknown LVC sub-region name: " + name);
        }

        writeRegions(repositoryDirectory, project, regions);
    }

    private static ActiveSemanticProject readActiveProject(Path repositoryDirectory) throws IOException
    {
        Objects.requireNonNull(repositoryDirectory, "repositoryDirectory");

        if (!LvcSemanticRepository.isSemanticProject(repositoryDirectory))
        {
            throw new IOException("Project editor currently supports semantic LVC projects only");
        }

        LvcManifest manifest = LvcSemanticRepository.readManifest(repositoryDirectory);
        String siteId = LvcSemanticRepository.defaultSiteId(manifest);
        LvcManifest.Site site = manifest.site(siteId);
        LvcSitePlacement placement = LvcTrackingOverlayService.requireSitePlacement(repositoryDirectory, site);

        return new ActiveSemanticProject(manifest, siteId, site, placement);
    }

    private static void writeRegions(Path repositoryDirectory, ActiveSemanticProject project,
                                     List<LvcManifest.Region> regions) throws IOException
    {
        LvcManifest.Site updatedSite = project.site().withRegions(regions);
        LvcSemanticRepository.writeVersionedProjectFiles(repositoryDirectory, project.manifest().withSite(project.siteId(), updatedSite));
    }

    private static void validateProjectName(String projectName)
    {
        if (projectName == null || projectName.isBlank())
        {
            throw new IllegalArgumentException("LVC project name must not be blank");
        }
    }

    private static void validateUniqueRegionName(List<LvcManifest.Region> regions,
                                                 String editedRegionName, String name)
    {
        String normalizedName = name.trim();

        for (LvcManifest.Region region : regions)
        {
            if (!region.name().equals(editedRegionName) && region.name().equals(normalizedName))
            {
                throw new IllegalArgumentException("LVC sub-region names must be unique: " + normalizedName);
            }
        }
    }

    private static List<Integer> blockPosToList(BlockPos pos)
    {
        return List.of(pos.getX(), pos.getY(), pos.getZ());
    }

    private static BlockPos blockPosFromList(List<Integer> values)
    {
        if (values == null || values.size() != 3)
        {
            throw new IllegalArgumentException("LVC position must contain three coordinates");
        }

        return new BlockPos(values.get(0), values.get(1), values.get(2));
    }

    private static BlockPos addExact(BlockPos left, BlockPos right)
    {
        try
        {
            return new BlockPos(
                    Math.addExact(left.getX(), right.getX()),
                    Math.addExact(left.getY(), right.getY()),
                    Math.addExact(left.getZ(), right.getZ()));
        }
        catch (ArithmeticException e)
        {
            throw new IllegalArgumentException("LVC manual origin exceeds the supported coordinate range", e);
        }
    }

    private static BlockPos subtractExact(BlockPos left, BlockPos right)
    {
        try
        {
            return new BlockPos(
                    Math.subtractExact(left.getX(), right.getX()),
                    Math.subtractExact(left.getY(), right.getY()),
                    Math.subtractExact(left.getZ(), right.getZ()));
        }
        catch (ArithmeticException e)
        {
            throw new IllegalArgumentException(
                    "LVC manual origin exceeds the supported coordinate range", e);
        }
    }

    private record ActiveSemanticProject(LvcManifest manifest, String siteId,
                                         LvcManifest.Site site, LvcSitePlacement placement)
    {
    }
}
