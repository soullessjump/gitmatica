package me.arnavpmr.lvc.core.model;

import java.util.Objects;

/** Converts between project positions and world positions for one placement. */
public record LvcPlacementFrame(LvcIntPosition origin, LvcTurn turn)
{
    public LvcPlacementFrame
    {
        Objects.requireNonNull(origin, "origin");
        Objects.requireNonNull(turn, "turn");
    }

    public static LvcPlacementFrame at(LvcIntPosition origin)
    {
        return new LvcPlacementFrame(origin, LvcTurn.NONE);
    }

    public LvcIntPosition toWorld(LvcIntPosition projectPosition)
    {
        LvcIntPosition turned = this.turn.apply(projectPosition);
        return new LvcIntPosition(Math.addExact(this.origin.x(), turned.x()),
                Math.addExact(this.origin.y(), turned.y()), Math.addExact(this.origin.z(), turned.z()));
    }

    public LvcIntPosition toProject(LvcIntPosition worldPosition)
    {
        return this.turn.undo(new LvcIntPosition(worldPosition.x() - this.origin.x(),
                worldPosition.y() - this.origin.y(), worldPosition.z() - this.origin.z()));
    }

    public LvcBlockBox toWorld(LvcBlockBox projectBox)
    {
        return LvcBlockBox.between(this.toWorld(projectBox.min()), this.toWorld(projectBox.max()));
    }

    public LvcBlockBox toProject(LvcBlockBox worldBox)
    {
        return LvcBlockBox.between(this.toProject(worldBox.min()), this.toProject(worldBox.max()));
    }

    public LvcBlockBox toWorld(LvcManifest.Region region)
    {
        return this.toWorld(LvcBlockBox.ofSize(LvcIntPosition.fromList(region.min()), LvcIntPosition.fromList(region.size())));
    }
}
