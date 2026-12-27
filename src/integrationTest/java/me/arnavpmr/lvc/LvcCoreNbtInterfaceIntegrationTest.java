package me.arnavpmr.lvc;

import static me.arnavpmr.lvc.LvcIntegrationFixtures.inventoryBlockEntity;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.List;
import me.arnavpmr.lvc.core.git.LvcMergeNbtReaders;
import me.arnavpmr.lvc.core.model.LvcChunk;
import me.arnavpmr.lvc.core.storage.LvcChunkCodec;
import me.arnavpmr.lvc.core.storage.LvcChunkStore;
import me.arnavpmr.lvc.mc.nbt.LvcCanonicalNbt;
import me.arnavpmr.lvc.mc.nbt.LvcMinecraftContainerNbt;
import me.arnavpmr.lvc.mc.nbt.LvcMinecraftEntityPositionReader;
import me.arnavpmr.lvc.mc.nbt.LvcMinecraftTrackedInventoryReader;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;

final class LvcCoreNbtInterfaceIntegrationTest
{
    private LvcCoreNbtInterfaceIntegrationTest()
    {
    }

    static void runAll() throws Exception
    {
        IntegrationTestSupport.run("tracked chunk bytes match the values saved before the layer split", LvcCoreNbtInterfaceIntegrationTest::trackedChunkBytesMatchSavedValues);
        IntegrationTestSupport.run("core chunk codec projects block entities through the given inventory reader", LvcCoreNbtInterfaceIntegrationTest::coreCodecUsesGivenInventoryReader);
        IntegrationTestSupport.run("merge nbt readers require both readers", LvcCoreNbtInterfaceIntegrationTest::mergeNbtReadersRequireBothReaders);
    }

    private static void trackedChunkBytesMatchSavedValues() throws Exception
    {
        LvcChunk chunk = sampleChunk();

        IntegrationTestSupport.assertEquals(
                "sha256:4ff98b300f5e84aaeb862f3e31415749cdbfc8783296121f6d670f45cdc6f0fd",
                LvcChunkStore.objectId(LvcChunkCodec.encodeHashContent(chunk)),
                "full chunk object id");
        IntegrationTestSupport.assertEquals(
                "sha256:e79ac3ab29bafd2b4d2363c6217af4af9efd9d917c31f0807cce8384877313b2",
                LvcChunkStore.objectId(LvcChunkCodec.encodeTrackedContent(chunk, LvcMinecraftTrackedInventoryReader.INSTANCE)),
                "tracked chunk object id");
        IntegrationTestSupport.assertEquals(
                "sha256:1a5436ebb2781f9d68044e0ea857bd08c613117ba083c0d3467e7898c65b7e4f",
                LvcChunkStore.objectId(LvcChunkCodec.encodeTrackedBlockStateContent(chunk)),
                "tracked block-state-only object id");
    }

    private static void coreCodecUsesGivenInventoryReader() throws Exception
    {
        LvcChunk chunk = sampleChunk();
        List<byte[]> seen = new ArrayList<>();
        byte[] marker = new byte[] { 10, 0 };
        LvcChunk projected = LvcChunkCodec.decode(LvcChunkCodec.encodeStorageBytes(LvcChunkCodec.encodeTrackedContent(chunk,
                canonicalNbt ->
                {
                    seen.add(canonicalNbt);
                    return seen.size() == 1 ? marker : null;
                })));

        IntegrationTestSupport.assertEquals(chunk.blockEntities().size(), seen.size(), "inventory reader should see every block entity");
        IntegrationTestSupport.assertEquals(1, projected.blockEntities().size(), "block entities without tracked content should be dropped");
        IntegrationTestSupport.assertTrue(java.util.Arrays.equals(marker, projected.blockEntities().get(0).canonicalNbt()), "tracked block entity bytes should come from the reader");
        IntegrationTestSupport.assertEquals("minecraft:air", projected.palette().get(projected.blockStateIndices()[2]), "cave_air should be tracked as air");
    }

    private static void mergeNbtReadersRequireBothReaders()
    {
        for (Runnable create : List.<Runnable>of(
                () -> new LvcMergeNbtReaders(null, LvcMinecraftTrackedInventoryReader.INSTANCE, LvcMinecraftContainerNbt.INSTANCE),
                () -> new LvcMergeNbtReaders(LvcMinecraftEntityPositionReader.INSTANCE, null, LvcMinecraftContainerNbt.INSTANCE),
                () -> new LvcMergeNbtReaders(LvcMinecraftEntityPositionReader.INSTANCE, LvcMinecraftTrackedInventoryReader.INSTANCE, null)))
        {
            try
            {
                create.run();
                throw new AssertionError("merge nbt readers should reject a missing reader");
            }
            catch (NullPointerException expected)
            {
            }
        }
    }

    private static LvcChunk sampleChunk() throws Exception
    {
        CompoundTag legacy = inventoryBlockEntity("minecraft:dirt", "Kept Out");
        legacy.putInt("CookTime", 7);
        ListTag legacyItems = legacy.getListOrEmpty("Items");
        CompoundTag second = new CompoundTag();
        second.putByte("Slot", (byte) 2);
        second.putString("id", "minecraft:coal");
        second.putByte("Count", (byte) 5);
        legacyItems.add(second);

        CompoundTag component = new CompoundTag();
        CompoundTag components = new CompoundTag();
        ListTag container = new ListTag();
        CompoundTag slot = new CompoundTag();
        CompoundTag item = new CompoundTag();
        item.putString("id", "minecraft:stone");
        item.putInt("count", 3);
        slot.putInt("slot", 4);
        slot.put("item", item);
        container.add(slot);
        components.put("minecraft:container", container);
        component.putString("id", "minecraft:chest");
        component.put("components", components);

        CompoundTag sign = new CompoundTag();
        sign.putString("id", "minecraft:sign");
        sign.putString("front_text", "hello");

        BitSet mask = new BitSet(LvcChunk.DEFAULT_VOLUME);
        mask.set(0);
        mask.set(5);
        mask.set(17);
        mask.set(300);
        return LvcChunk.fromTrackedContent(
                LvcChunk.DEFAULT_SIZE,
                LvcChunk.DEFAULT_SIZE,
                LvcChunk.DEFAULT_SIZE,
                mask,
                List.of("minecraft:furnace[facing=north,lit=false]", "minecraft:chest[facing=east,type=single,waterlogged=false]",
                        "minecraft:cave_air", "minecraft:oak_sign[rotation=0,waterlogged=false]"),
                List.of(new LvcChunk.BlockEntityRecord(0, LvcCanonicalNbt.encodeBlockEntity(legacy)),
                        new LvcChunk.BlockEntityRecord(5, LvcCanonicalNbt.encodeBlockEntity(component)),
                        new LvcChunk.BlockEntityRecord(300, LvcCanonicalNbt.encodeBlockEntity(sign)))
        );
    }
}
