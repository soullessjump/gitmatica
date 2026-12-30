package me.arnavpmr.lvc.mc.nbt;

import java.io.IOException;
import me.arnavpmr.lvc.core.git.LvcEntityPositionReader;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.phys.Vec3;

public final class LvcMinecraftEntityPositionReader implements LvcEntityPositionReader
{
    public static final LvcMinecraftEntityPositionReader INSTANCE = new LvcMinecraftEntityPositionReader();

    private LvcMinecraftEntityPositionReader()
    {
    }

    @Override
    public Position position(byte[] canonicalEntityNbt) throws IOException
    {
        Vec3 pos = position(LvcCanonicalNbt.decodeUnnamedCompound(canonicalEntityNbt));
        return new Position(pos.x, pos.y, pos.z);
    }

    public static Vec3 position(CompoundTag tag)
    {
        return tag.read("Pos", Vec3.CODEC).orElse(Vec3.ZERO);
    }
}
