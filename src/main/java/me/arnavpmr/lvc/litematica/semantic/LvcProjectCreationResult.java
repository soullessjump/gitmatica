package me.arnavpmr.lvc.litematica.semantic;

import java.nio.file.Path;

public record LvcProjectCreationResult(Path repositoryDirectory, String commitId)
{
}
