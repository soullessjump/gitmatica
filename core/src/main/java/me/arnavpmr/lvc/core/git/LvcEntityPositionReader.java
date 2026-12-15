package me.arnavpmr.lvc.core.git;

import java.io.IOException;

@FunctionalInterface
public interface LvcEntityPositionReader
{
    Position position(byte[] canonicalEntityNbt) throws IOException;

    record Position(double x, double y, double z)
    {
    }
}
