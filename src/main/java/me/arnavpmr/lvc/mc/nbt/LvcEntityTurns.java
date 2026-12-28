package me.arnavpmr.lvc.mc.nbt;

import java.io.IOException;
import java.util.List;
import com.mojang.serialization.Codec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.FloatTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import me.arnavpmr.lvc.core.model.LvcIntPosition;
import me.arnavpmr.lvc.core.model.LvcTurn;
import me.arnavpmr.lvc.mc.world.LvcBlockTurns;

/** Turns entity data whose coordinates are relative to the placement origin. */
final class LvcEntityTurns
{
    private static final String PAINTING = "minecraft:painting";
    private static final List<String> ITEM_FRAMES = List.of("minecraft:item_frame", "minecraft:glow_item_frame");

    private final LvcTurn turn;
    private final boolean toWorld;

    private LvcEntityTurns(LvcTurn turn, boolean toWorld)
    {
        this.turn = turn;
        this.toWorld = toWorld;
    }

    static void toWorld(CompoundTag tag, LvcTurn turn) throws IOException
    {
        if (!turn.isNone())
        {
            new LvcEntityTurns(turn, true).turnTree(tag);
        }
    }

    static void toProject(CompoundTag tag, LvcTurn turn) throws IOException
    {
        if (!turn.isNone())
        {
            new LvcEntityTurns(turn, false).turnTree(tag);
        }
    }

    static Vec3 toProject(Vec3 position, LvcTurn turn)
    {
        return turn.isNone() ? position : new LvcEntityTurns(turn, false).point(position);
    }

    private void turnTree(CompoundTag tag) throws IOException
    {
        Vec3 position = LvcMinecraftEntityPositionReader.position(tag);
        Vec3 motion = tag.read("Motion", Vec3.CODEC).orElse(null);
        BlockPos attached = tag.read("block_pos", BlockPos.CODEC).orElse(null);
        BlockState fallingBlock = tag.read("BlockState", BlockState.CODEC).orElse(null);
        String id = tag.getStringOr("id", "");
        BlockPos paintingShift = PAINTING.equals(id) && position != null ? this.paintingShift(tag, position) : BlockPos.ZERO;

        if (position != null)
        {
            tag.store("Pos", Vec3.CODEC, this.point(position));
        }

        if (motion != null)
        {
            tag.store("Motion", Vec3.CODEC, this.vector(motion));
        }

        this.turnYaw(tag);
        this.turnDirection(tag, "AttachFace", Direction.LEGACY_ID_CODEC);

        if (PAINTING.equals(id))
        {
            this.setHangingYaw(tag, this.turnDirection(tag, "facing", Direction.LEGACY_ID_CODEC_2D));
        }
        else if (ITEM_FRAMES.contains(id))
        {
            this.setHangingYaw(tag, this.turnDirection(tag, "Facing", Direction.LEGACY_ID_CODEC));
        }

        if (attached != null)
        {
            tag.store("block_pos", BlockPos.CODEC, this.block(attached).offset(paintingShift));
        }

        if (fallingBlock != null)
        {
            tag.store("BlockState", BlockState.CODEC, this.toWorld ?
                    LvcBlockTurns.toWorld(fallingBlock, this.turn) : LvcBlockTurns.toProject(fallingBlock, this.turn));
        }

        this.turnCoordinates(tag, "TileX", "TileY", "TileZ", paintingShift);
        this.turnCoordinates(tag, "SleepingX", "SleepingY", "SleepingZ", BlockPos.ZERO);

        ListTag passengers = tag.getListOrEmpty("Passengers");

        for (int i = 0; i < passengers.size(); i++)
        {
            this.turnTree(passengers.getCompoundOrEmpty(i));
        }
    }

    private void turnYaw(CompoundTag tag)
    {
        ListTag angles = tag.getListOrEmpty("Rotation");

        if (angles.size() == 2)
        {
            float yaw = angles.getFloatOr(0, 0.0F);
            setYaw(tag, angles, this.toWorld ? this.rotatedYaw(this.mirroredYaw(yaw)) : this.mirroredYaw(this.rotatedYaw(yaw)));
        }
    }

    // Hanging entities take their yaw from the side they hang on.
    private void setHangingYaw(CompoundTag tag, Direction facing)
    {
        ListTag angles = tag.getListOrEmpty("Rotation");

        if (facing != null && angles.size() == 2)
        {
            setYaw(tag, angles, facing.getAxis().isHorizontal() ? facing.get2DDataValue() * 90 : 0.0F);
        }
    }

    private static void setYaw(CompoundTag tag, ListTag angles, float yaw)
    {
        ListTag turned = new ListTag();
        turned.add(FloatTag.valueOf(yaw));
        turned.add(angles.get(1));
        tag.put("Rotation", turned);
    }

    private float mirroredYaw(float yaw)
    {
        return switch (this.turn.mirror())
        {
            case NONE -> yaw;
            case LEFT_RIGHT -> 180.0F - yaw;
            case FRONT_BACK -> 0.0F - yaw;
        };
    }

    private float rotatedYaw(float yaw)
    {
        LvcTurn.Rotation rotation = this.turn.rotation();
        float angle = switch (rotation)
        {
            case NONE -> 0.0F;
            case CLOCKWISE_90 -> 90.0F;
            case CLOCKWISE_180 -> 180.0F;
            case COUNTERCLOCKWISE_90 -> -90.0F;
        };
        return this.toWorld ? yaw + angle : yaw - angle;
    }

    private Direction turnDirection(CompoundTag tag, String key, Codec<Direction> codec)
    {
        Direction direction = tag.read(key, codec).orElse(null);

        if (direction == null)
        {
            return null;
        }

        Direction turned = this.direction(direction);
        tag.store(key, codec, turned);
        return turned;
    }

    // A painting an even number of blocks wide hangs off-centre to its left, and a mirror swaps the sides.
    private BlockPos paintingShift(CompoundTag tag, Vec3 position)
    {
        Direction facing = tag.read("facing", Direction.LEGACY_ID_CODEC_2D).orElse(null);

        if (facing == null || this.turn.mirror() == LvcTurn.Mirror.NONE)
        {
            return BlockPos.ZERO;
        }

        double across = facing.getAxis() == Direction.Axis.X ? position.z : position.x;
        boolean evenWidth = Math.abs(across - Math.rint(across)) < 0.25;
        return evenWidth ? BlockPos.ZERO.relative(this.direction(facing).getClockWise()) : BlockPos.ZERO;
    }

    private void turnCoordinates(CompoundTag tag, String keyX, String keyY, String keyZ, BlockPos shift)
    {
        if (tag.contains(keyX) && tag.contains(keyY) && tag.contains(keyZ))
        {
            BlockPos turned = this.block(new BlockPos(tag.getIntOr(keyX, 0), tag.getIntOr(keyY, 0), tag.getIntOr(keyZ, 0))).offset(shift);
            tag.putInt(keyX, turned.getX());
            tag.putInt(keyY, turned.getY());
            tag.putInt(keyZ, turned.getZ());
        }
    }

    private Direction direction(Direction direction)
    {
        return this.toWorld ? LvcBlockTurns.toWorld(direction, this.turn) : LvcBlockTurns.toProject(direction, this.turn);
    }

    private BlockPos block(BlockPos position)
    {
        LvcIntPosition block = new LvcIntPosition(position.getX(), position.getY(), position.getZ());
        LvcIntPosition turned = this.toWorld ? this.turn.apply(block) : this.turn.undo(block);
        return new BlockPos(turned.x(), turned.y(), turned.z());
    }

    private Vec3 point(Vec3 position)
    {
        return this.turned(position, 1.0);
    }

    private Vec3 vector(Vec3 vector)
    {
        return this.turned(vector, 0.0);
    }

    // The origin block itself stays in place, so a flipped point lands on the far side of that block.
    private Vec3 turned(Vec3 value, double flip)
    {
        return this.toWorld ? this.rotated(this.mirrored(value, flip), flip, this.turn.rotation()) :
                this.mirrored(this.rotated(value, flip, this.turn.rotation().inverse()), flip);
    }

    private Vec3 mirrored(Vec3 value, double flip)
    {
        return switch (this.turn.mirror())
        {
            case NONE -> value;
            case LEFT_RIGHT -> new Vec3(value.x, value.y, flip - value.z);
            case FRONT_BACK -> new Vec3(flip - value.x, value.y, value.z);
        };
    }

    private Vec3 rotated(Vec3 value, double flip, LvcTurn.Rotation rotation)
    {
        return switch (rotation)
        {
            case NONE -> value;
            case CLOCKWISE_90 -> new Vec3(flip - value.z, value.y, value.x);
            case CLOCKWISE_180 -> new Vec3(flip - value.x, value.y, flip - value.z);
            case COUNTERCLOCKWISE_90 -> new Vec3(value.z, value.y, flip - value.x);
        };
    }
}
