package me.arnavpmr.lvc.core.export;

import java.util.Objects;

public final class LvcExportNames
{
    private LvcExportNames()
    {
    }

    public static String commitBaseName(String projectName, String commitId)
    {
        Objects.requireNonNull(projectName, "projectName");
        Objects.requireNonNull(commitId, "commitId");

        String cleanProjectName = projectName.trim();
        String cleanCommitId = commitId.trim();

        if (cleanProjectName.isEmpty())
        {
            throw new IllegalArgumentException("LVC export project name must not be blank");
        }

        if (cleanCommitId.isEmpty())
        {
            throw new IllegalArgumentException("LVC export commit id must not be blank");
        }

        return cleanProjectName + "-" + cleanCommitId.substring(0, Math.min(8, cleanCommitId.length()));
    }
}
