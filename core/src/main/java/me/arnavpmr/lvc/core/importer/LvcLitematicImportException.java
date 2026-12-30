package me.arnavpmr.lvc.core.importer;

import java.io.IOException;
import java.util.List;

public final class LvcLitematicImportException extends IOException
{
    private final List<String> problems;

    public LvcLitematicImportException(List<String> problems)
    {
        super(String.join("; ", problems));
        this.problems = List.copyOf(problems);
    }

    public List<String> problems()
    {
        return this.problems;
    }
}
