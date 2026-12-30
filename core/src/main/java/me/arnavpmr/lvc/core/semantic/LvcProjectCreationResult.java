package me.arnavpmr.lvc.core.semantic;

import java.nio.file.Path;

public record LvcProjectCreationResult(Path repositoryDirectory, String commitId)
{
}
