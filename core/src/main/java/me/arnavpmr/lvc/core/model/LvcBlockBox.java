package me.arnavpmr.lvc.core.model;

/** Both corners are inside the box. */
public record LvcBlockBox(LvcIntPosition min, LvcIntPosition max)
{
    public static LvcBlockBox between(LvcIntPosition first, LvcIntPosition second)
    {
        return new LvcBlockBox(
                new LvcIntPosition(Math.min(first.x(), second.x()), Math.min(first.y(), second.y()), Math.min(first.z(), second.z())),
                new LvcIntPosition(Math.max(first.x(), second.x()), Math.max(first.y(), second.y()), Math.max(first.z(), second.z())));
    }

    public static LvcBlockBox ofSize(LvcIntPosition min, LvcIntPosition size)
    {
        return new LvcBlockBox(min, new LvcIntPosition(
                Math.addExact(min.x(), size.x() - 1), Math.addExact(min.y(), size.y() - 1), Math.addExact(min.z(), size.z() - 1)));
    }

    public LvcIntPosition size()
    {
        return new LvcIntPosition(this.max.x() - this.min.x() + 1, this.max.y() - this.min.y() + 1, this.max.z() - this.min.z() + 1);
    }
}
