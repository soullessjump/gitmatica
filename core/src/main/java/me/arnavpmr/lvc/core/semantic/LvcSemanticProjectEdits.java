package me.arnavpmr.lvc.core.semantic;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import me.arnavpmr.lvc.core.model.LvcIntPosition;
import me.arnavpmr.lvc.core.model.LvcManifest;
import me.arnavpmr.lvc.core.model.LvcPlacementFrame;
import me.arnavpmr.lvc.core.storage.LvcSemanticRepository;

public final class LvcSemanticProjectEdits
{
    private final LvcSitePlacementSource placements;

    public LvcSemanticProjectEdits(LvcSitePlacementSource placements)
    {
        this.placements = Objects.requireNonNull(placements, "placements");
    }

    public EditorState readState(Path repositoryDirectory) throws IOException
    {
        LvcCapturePublishCommitFlow.ActiveSite project = this.readActiveProject(repositoryDirectory);
        LvcPlacementFrame frame = project.placement().frame();
        LvcIntPosition manualOrigin = addExact(frame.origin(), frame.turn().apply(positionFromList(project.site().manualOrigin())));
        return new EditorState(project.manifest().name(), frame, manualOrigin, project.site().regions());
    }

    public void updateProjectName(Path repositoryDirectory, String projectName) throws IOException
    {
        Objects.requireNonNull(projectName, "projectName");
        validateProjectName(projectName);

        LvcCapturePublishCommitFlow.ActiveSite project = this.readActiveProject(repositoryDirectory);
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

    public boolean updateManualOrigin(
            Path repositoryDirectory,
            LvcIntPosition relativeOrigin) throws IOException
    {
        Objects.requireNonNull(relativeOrigin, "relativeOrigin");
        LvcCapturePublishCommitFlow.ActiveSite project = this.readActiveProject(repositoryDirectory);
        return this.updateManualOrigin(repositoryDirectory, project, relativeOrigin);
    }

    public boolean updateManualOriginFromWorld(
            Path repositoryDirectory,
            LvcIntPosition worldOrigin) throws IOException
    {
        Objects.requireNonNull(worldOrigin, "worldOrigin");
        LvcCapturePublishCommitFlow.ActiveSite project = this.readActiveProject(repositoryDirectory);
        LvcPlacementFrame frame = project.placement().frame();
        LvcIntPosition relativeOrigin = frame.turn().undo(subtractExact(worldOrigin, frame.origin()));
        return this.updateManualOrigin(repositoryDirectory, project, relativeOrigin);
    }

    private boolean updateManualOrigin(
            Path repositoryDirectory,
            LvcCapturePublishCommitFlow.ActiveSite project,
            LvcIntPosition relativeOrigin) throws IOException
    {
        List<Integer> coordinates = positionToList(relativeOrigin);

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

    public void updateRegionDefinition(Path repositoryDirectory, String currentName,
                                              String name, LvcIntPosition min, LvcIntPosition size) throws IOException
    {
        Objects.requireNonNull(currentName, "currentName");
        Objects.requireNonNull(name, "name");
        Objects.requireNonNull(min, "min");
        Objects.requireNonNull(size, "size");

        if (name.isBlank())
        {
            throw new IllegalArgumentException("LVC region name must not be blank");
        }

        LvcCapturePublishCommitFlow.ActiveSite project = this.readActiveProject(repositoryDirectory);
        String normalizedName = name.trim();
        validateUniqueRegionName(project.site().regions(), currentName, normalizedName);
        List<LvcManifest.Region> regions = new ArrayList<>(project.site().regions().size());
        boolean replaced = false;

        for (LvcManifest.Region region : project.site().regions())
        {
            if (region.name().equals(currentName))
            {
                regions.add(new LvcManifest.Region(normalizedName, positionToList(min), positionToList(size)));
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

    public LvcManifest.Region createRegion(Path repositoryDirectory, String name, LvcIntPosition min, LvcIntPosition size) throws IOException
    {
        Objects.requireNonNull(name, "name");
        Objects.requireNonNull(min, "min");
        Objects.requireNonNull(size, "size");

        if (name.isBlank())
        {
            throw new IllegalArgumentException("LVC region name must not be blank");
        }

        LvcCapturePublishCommitFlow.ActiveSite project = this.readActiveProject(repositoryDirectory);
        validateUniqueRegionName(project.site().regions(), null, name);
        LvcManifest.Region region = new LvcManifest.Region(
                name.trim(),
                positionToList(min),
                positionToList(size)
        );
        List<LvcManifest.Region> regions = new ArrayList<>(project.site().regions());
        regions.add(region);
        writeRegions(repositoryDirectory, project, regions);
        return region;
    }

    public void deleteRegion(Path repositoryDirectory, String name) throws IOException
    {
        Objects.requireNonNull(name, "name");

        LvcCapturePublishCommitFlow.ActiveSite project = this.readActiveProject(repositoryDirectory);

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

    private LvcCapturePublishCommitFlow.ActiveSite readActiveProject(Path repositoryDirectory) throws IOException
    {
        return LvcCapturePublishCommitFlow.readActiveSemanticProject(repositoryDirectory, this.placements);
    }

    private static void writeRegions(Path repositoryDirectory, LvcCapturePublishCommitFlow.ActiveSite project,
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

    private static List<Integer> positionToList(LvcIntPosition pos)
    {
        return List.of(pos.x(), pos.y(), pos.z());
    }

    private static LvcIntPosition positionFromList(List<Integer> values)
    {
        if (values == null || values.size() != 3)
        {
            throw new IllegalArgumentException("LVC position must contain three coordinates");
        }

        return new LvcIntPosition(values.get(0), values.get(1), values.get(2));
    }

    private static LvcIntPosition addExact(LvcIntPosition left, LvcIntPosition right)
    {
        try
        {
            return new LvcIntPosition(
                    Math.addExact(left.x(), right.x()),
                    Math.addExact(left.y(), right.y()),
                    Math.addExact(left.z(), right.z()));
        }
        catch (ArithmeticException e)
        {
            throw new IllegalArgumentException("LVC manual origin exceeds the supported coordinate range", e);
        }
    }

    private static LvcIntPosition subtractExact(LvcIntPosition left, LvcIntPosition right)
    {
        try
        {
            return new LvcIntPosition(
                    Math.subtractExact(left.x(), right.x()),
                    Math.subtractExact(left.y(), right.y()),
                    Math.subtractExact(left.z(), right.z()));
        }
        catch (ArithmeticException e)
        {
            throw new IllegalArgumentException(
                    "LVC manual origin exceeds the supported coordinate range", e);
        }
    }

    public record EditorState(String projectName, LvcPlacementFrame frame, LvcIntPosition manualOrigin,
                              List<LvcManifest.Region> regions)
    {
        public EditorState
        {
            regions = List.copyOf(regions);
        }
    }
}
