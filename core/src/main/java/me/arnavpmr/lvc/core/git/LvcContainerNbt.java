package me.arnavpmr.lvc.core.git;

import java.io.IOException;
import java.util.SortedMap;
import javax.annotation.Nullable;

/** Takes the NBT of a container apart into its slots, and puts it together again. */
public interface LvcContainerNbt
{
    /** Null when the NBT keeps its items in a way that cannot be told apart by slot. */
    @Nullable
    Contents read(byte[] canonicalNbt) throws IOException;

    byte[] write(Contents contents) throws IOException;

    /** The items by slot, without their slot number, and everything else by name; all as canonical NBT. */
    record Contents(SortedMap<Integer, byte[]> slots, SortedMap<String, byte[]> other)
    {
    }
}
