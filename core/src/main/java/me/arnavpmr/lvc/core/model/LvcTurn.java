package me.arnavpmr.lvc.core.model;

import java.util.Objects;

/** How a project is turned in the world: mirrored first, then rotated around the placement origin block. */
public record LvcTurn(Rotation rotation, Mirror mirror)
{
    public static final LvcTurn NONE = new LvcTurn(Rotation.NONE, Mirror.NONE);

    public LvcTurn
    {
        Objects.requireNonNull(rotation, "rotation");
        Objects.requireNonNull(mirror, "mirror");
    }

    public boolean isNone()
    {
        return this.rotation == Rotation.NONE && this.mirror == Mirror.NONE;
    }

    public LvcIntPosition apply(LvcIntPosition position)
    {
        return rotate(mirror(position, this.mirror), this.rotation);
    }

    public LvcIntPosition undo(LvcIntPosition position)
    {
        return mirror(rotate(position, this.rotation.inverse()), this.mirror);
    }

    private static LvcIntPosition mirror(LvcIntPosition position, Mirror mirror)
    {
        return switch (mirror)
        {
            case NONE -> position;
            case LEFT_RIGHT -> new LvcIntPosition(position.x(), position.y(), -position.z());
            case FRONT_BACK -> new LvcIntPosition(-position.x(), position.y(), position.z());
        };
    }

    private static LvcIntPosition rotate(LvcIntPosition position, Rotation rotation)
    {
        return switch (rotation)
        {
            case NONE -> position;
            case CLOCKWISE_90 -> new LvcIntPosition(-position.z(), position.y(), position.x());
            case CLOCKWISE_180 -> new LvcIntPosition(-position.x(), position.y(), -position.z());
            case COUNTERCLOCKWISE_90 -> new LvcIntPosition(position.z(), position.y(), -position.x());
        };
    }

    public enum Rotation
    {
        NONE("none"),
        CLOCKWISE_90("clockwise_90"),
        CLOCKWISE_180("180"),
        COUNTERCLOCKWISE_90("counterclockwise_90");

        private final String id;

        Rotation(String id)
        {
            this.id = id;
        }

        public String id()
        {
            return this.id;
        }

        public Rotation inverse()
        {
            return switch (this)
            {
                case CLOCKWISE_90 -> COUNTERCLOCKWISE_90;
                case COUNTERCLOCKWISE_90 -> CLOCKWISE_90;
                default -> this;
            };
        }

        public static Rotation fromId(String id)
        {
            for (Rotation rotation : values())
            {
                if (rotation.id.equals(id))
                {
                    return rotation;
                }
            }

            throw new IllegalArgumentException("Unknown rotation: " + id);
        }
    }

    public enum Mirror
    {
        NONE("none"),
        LEFT_RIGHT("left_right"),
        FRONT_BACK("front_back");

        private final String id;

        Mirror(String id)
        {
            this.id = id;
        }

        public String id()
        {
            return this.id;
        }

        public static Mirror fromId(String id)
        {
            for (Mirror mirror : values())
            {
                if (mirror.id.equals(id))
                {
                    return mirror;
                }
            }

            throw new IllegalArgumentException("Unknown mirror: " + id);
        }
    }
}
