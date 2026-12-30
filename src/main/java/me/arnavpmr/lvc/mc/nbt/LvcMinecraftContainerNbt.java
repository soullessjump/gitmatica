package me.arnavpmr.lvc.mc.nbt;

import java.io.IOException;
import java.util.Map;
import java.util.TreeMap;
import javax.annotation.Nullable;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import me.arnavpmr.lvc.core.git.LvcContainerNbt;

public final class LvcMinecraftContainerNbt implements LvcContainerNbt
{
    public static final LvcMinecraftContainerNbt INSTANCE = new LvcMinecraftContainerNbt();

    private static final String ITEMS = "Items";
    private static final String SLOT = "Slot";

    private LvcMinecraftContainerNbt()
    {
    }

    @Override
    @Nullable
    public Contents read(byte[] canonicalNbt) throws IOException
    {
        CompoundTag blockEntity = LvcCanonicalNbt.decodeUnnamedCompound(canonicalNbt);
        CompoundTag components = blockEntity.getCompoundOrEmpty("components");

        if (components.contains("minecraft:container") || components.contains("container"))
        {
            return null;
        }

        ListTag items = blockEntity.getListOrEmpty(ITEMS);
        TreeMap<Integer, byte[]> slots = new TreeMap<>();

        for (int i = 0; i < items.size(); i++)
        {
            CompoundTag item = items.getCompoundOrEmpty(i).copy();

            if (!item.contains(SLOT))
            {
                return null;
            }

            int slot = Byte.toUnsignedInt(item.getByteOr(SLOT, (byte) 0));
            item.remove(SLOT);

            if (slots.put(slot, LvcCanonicalNbt.encodeUnnamed(item)) != null)
            {
                return null;
            }
        }

        TreeMap<String, byte[]> other = new TreeMap<>();

        for (String key : blockEntity.keySet())
        {
            if (!key.equals(ITEMS))
            {
                other.put(key, LvcCanonicalNbt.encodeUnnamed(blockEntity.get(key)));
            }
        }

        return new Contents(slots, other);
    }

    @Override
    public byte[] write(Contents contents) throws IOException
    {
        CompoundTag blockEntity = new CompoundTag();

        for (Map.Entry<String, byte[]> entry : contents.other().entrySet())
        {
            blockEntity.put(entry.getKey(), LvcCanonicalNbt.decodeUnnamed(entry.getValue()));
        }

        ListTag items = new ListTag();

        for (Map.Entry<Integer, byte[]> entry : contents.slots().entrySet())
        {
            CompoundTag item = LvcCanonicalNbt.decodeUnnamedCompound(entry.getValue());
            item.putByte(SLOT, entry.getKey().byteValue());
            items.add(item);
        }

        blockEntity.put(ITEMS, items);
        return LvcCanonicalNbt.encodeUnnamed(blockEntity);
    }
}
