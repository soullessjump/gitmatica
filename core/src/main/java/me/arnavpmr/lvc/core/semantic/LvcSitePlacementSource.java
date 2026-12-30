package me.arnavpmr.lvc.core.semantic;

import java.io.IOException;
import java.nio.file.Path;
import me.arnavpmr.lvc.core.model.LvcManifest;
import me.arnavpmr.lvc.core.model.LvcSitePlacement;

@FunctionalInterface
public interface LvcSitePlacementSource
{
    LvcSitePlacement requireSitePlacement(Path repositoryDirectory, LvcManifest.Site site) throws IOException;
}
