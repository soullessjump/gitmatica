package me.arnavpmr.lvc.core.model;

import java.util.List;
import java.util.Objects;

public record LvcSitePlacement(String dimension, List<Integer> origin, LvcTurn turn)
{
    public LvcSitePlacement(String dimension, List<Integer> origin)
    {
        this(dimension, origin, LvcTurn.NONE);
    }

    public LvcSitePlacement
    {
        if (dimension == null || dimension.isBlank())
        {
            throw new IllegalArgumentException("LVC site placement dimension must not be blank");
        }

        Objects.requireNonNull(turn, "turn");
        origin = List.copyOf(Objects.requireNonNull(origin, "origin"));

        if (origin.size() != 3)
        {
            throw new IllegalArgumentException("LVC site placement origin must have three coordinates");
        }

        for (Integer value : origin)
        {
            if (value == null)
            {
                throw new IllegalArgumentException("LVC site placement origin contains null coordinate");
            }
        }
    }

    public static LvcSitePlacement of(String dimension, LvcPlacementFrame frame)
    {
        return new LvcSitePlacement(dimension, List.of(frame.origin().x(), frame.origin().y(), frame.origin().z()), frame.turn());
    }

    public LvcPlacementFrame frame()
    {
        return new LvcPlacementFrame(LvcIntPosition.fromList(this.origin), this.turn);
    }
}
