package me.arnavpmr.lvc.litematica.merge;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Function;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;
import me.arnavpmr.lvc.core.LvcDiagnostics;
import me.arnavpmr.lvc.core.git.LvcBranchMergeConflictResolution;
import me.arnavpmr.lvc.core.git.LvcContainerNbt;
import me.arnavpmr.lvc.core.git.LvcMergeBlockPayload;
import me.arnavpmr.lvc.core.git.LvcMergeConflict;
import me.arnavpmr.lvc.core.git.LvcMergeContainer;
import me.arnavpmr.lvc.core.model.LvcChunk;
import me.arnavpmr.lvc.core.model.LvcIntPosition;
import me.arnavpmr.lvc.core.model.LvcManifest;
import me.arnavpmr.lvc.litematica.integration.verifier.VerifierInventorySide;
import me.arnavpmr.lvc.litematica.semantic.LvcSemanticSchematicBuilder;
import me.arnavpmr.lvc.litematica.world.LvcSemanticWorldApplier;
import me.arnavpmr.lvc.mc.nbt.LvcCanonicalNbt;

import fi.dy.masa.malilib.util.StringUtils;

/** Puts the three sides of one conflict into words. */
public final class LvcMergeConflictText
{
    private static final String PREFIX = "gitmatica.gui.label.lvc_merge.";

    private LvcMergeConflictText()
    {
    }

    public record Sides(List<String> yours, List<String> base, List<String> incoming)
    {
        private static <T> Sides of(@Nullable T yours, @Nullable T base, @Nullable T incoming, Function<T, List<String>> describe)
        {
            return new Sides(orMissing(yours, describe), orMissing(base, describe), orMissing(incoming, describe));
        }

        private static <T> List<String> orMissing(@Nullable T side, Function<T, List<String>> describe)
        {
            return side == null ? List.of(translate("missing")) : describe.apply(side);
        }
    }

    public record Inventories(BlockPos pos, @Nullable VerifierInventorySide yours, @Nullable VerifierInventorySide base,
                              @Nullable VerifierInventorySide incoming)
    {
    }

    public static String title(LvcMergeConflict conflict)
    {
        return switch (conflict)
        {
            case LvcMergeConflict.Metadata ignored -> translate("metadata");
            case LvcMergeConflict.Site site -> translate("site", site.siteId());
            case LvcMergeConflict.ManualOrigin ignored -> translate("origin");
            case LvcMergeConflict.Region region -> translate("region", region.name());
            case LvcMergeConflict.Block block -> LvcMergeSession.blockPos(block.position()).toShortString();
            case LvcMergeConflict.Slot slot -> slot.slot() == LvcMergeContainer.OTHER_DATA ? translate("container_data") :
                    translate("slot", slot.slot() + 1);
            case LvcMergeConflict.Entities entities -> translate("entities_near",
                    entities.chunk().x() * LvcChunk.DEFAULT_SIZE + ", " + entities.chunk().y() * LvcChunk.DEFAULT_SIZE + ", " +
                            entities.chunk().z() * LvcChunk.DEFAULT_SIZE);
        };
    }

    public static Sides sides(LvcMergeConflict conflict)
    {
        return switch (conflict)
        {
            case LvcMergeConflict.Metadata metadata ->
                    Sides.of(metadata.current(), metadata.base(), metadata.source(), LvcMergeConflictText::manifest);
            case LvcMergeConflict.Site site -> Sides.of(site.current(), site.base(), site.source(), LvcMergeConflictText::site);
            case LvcMergeConflict.ManualOrigin origin -> Sides.of(origin.current(), origin.base(), origin.source(),
                    position -> List.of(vector(position)));
            case LvcMergeConflict.Region region -> Sides.of(region.current(), region.base(), region.source(),
                    side -> List.of(translate("region_from", vector(side.min())), translate("region_size", vector(side.size()))));
            case LvcMergeConflict.Block block -> block(block);
            case LvcMergeConflict.Slot slot -> new Sides(slot(slot, LvcBranchMergeConflictResolution.YOURS),
                    slot(slot, LvcBranchMergeConflictResolution.BASE), slot(slot, LvcBranchMergeConflictResolution.INCOMING));
            case LvcMergeConflict.Entities entities -> new Sides(entities(entities.current(), entities.base()),
                    entities(entities.base(), entities.base()), entities(entities.source(), entities.base()));
        };
    }

    /** What the three sides hold, or null when none of them is a container. */
    @Nullable
    public static Inventories inventories(LvcMergeConflict conflict)
    {
        LvcMergeConflict.Block block = conflict instanceof LvcMergeConflict.Slot slot ? slot.block() :
                conflict instanceof LvcMergeConflict.Block whole ? whole : null;

        if (block == null || Minecraft.getInstance().level == null)
        {
            return null;
        }

        BlockPos pos = LvcMergeSession.blockPos(block.position());
        Inventories inventories = new Inventories(pos, inventory(pos, block.current()), inventory(pos, block.base()),
                inventory(pos, block.source()));
        return inventories.yours() == null && inventories.base() == null && inventories.incoming() == null ? null : inventories;
    }

    @Nullable
    public static VerifierInventorySide inventory(BlockPos pos, @Nullable LvcMergeBlockPayload payload)
    {
        if (payload == null || payload.blockEntityNbt() == null)
        {
            return null;
        }

        try
        {
            var registries = Minecraft.getInstance().level.registryAccess();
            BlockEntity blockEntity = BlockEntity.loadStatic(pos, LvcSemanticWorldApplier.parseRestoreBlockState(payload.blockState()),
                    LvcSemanticSchematicBuilder.loadableBlockEntity(payload.blockEntityNbt(), pos), registries);
            return blockEntity == null ? null : VerifierInventorySide.ofBlockEntity(blockEntity, registries);
        }
        catch (IOException e)
        {
            LvcDiagnostics.warn("Merge conflict has an unreadable block entity pos={} error='{}'", pos, e.getMessage());
            return null;
        }
    }

    private static List<String> slot(LvcMergeConflict.Slot conflict, LvcBranchMergeConflictResolution side)
    {
        LvcMergeContainer container = conflict.block().container();
        LvcContainerNbt.Contents contents = container.side(side);

        try
        {
            if (conflict.slot() == LvcMergeContainer.OTHER_DATA)
            {
                List<String> lines = new ArrayList<>();

                for (String key : container.conflictingData())
                {
                    byte[] value = contents.other().get(key);
                    lines.add(key + ": " + (value == null ? translate("missing") : LvcCanonicalNbt.decodeUnnamed(value)));
                }

                return lines;
            }

            byte[] item = contents.slots().get(conflict.slot());
            return item == null ? List.of(translate("empty_slot")) : item(LvcCanonicalNbt.decodeUnnamedCompound(item));
        }
        catch (IOException e)
        {
            LvcDiagnostics.warn("Merge conflict has an unreadable item pos={} slot={} error='{}'",
                    conflict.block().position(), conflict.slot(), e.getMessage());
            return List.of("?");
        }
    }

    private static List<String> item(CompoundTag item)
    {
        String id = item.getStringOr("id", "?");
        String name = BuiltInRegistries.ITEM.getOptional(Identifier.tryParse(id))
                .map(type -> StringUtils.translate(type.getDescriptionId())).orElse(id);
        List<String> lines = new ArrayList<>();
        lines.add(name + " x" + item.getIntOr("count", 1));
        CompoundTag components = item.getCompoundOrEmpty("components");
        components.keySet().stream().sorted().forEach(key -> lines.add(key + ": " + components.get(key)));
        return lines;
    }

    private static Sides block(LvcMergeConflict.Block conflict)
    {
        List<LvcMergeBlockPayload> payloads = Arrays.asList(conflict.current(), conflict.base(), conflict.source());

        try
        {
            List<BlockState> states = new ArrayList<>();
            List<CompoundTag> data = new ArrayList<>();

            for (LvcMergeBlockPayload payload : payloads)
            {
                states.add(payload == null ? null : LvcSemanticWorldApplier.parseRestoreBlockState(payload.blockState()));
                data.add(payload == null || payload.blockEntityNbt() == null ? new CompoundTag() :
                        LvcCanonicalNbt.decodeUnnamedCompound(payload.blockEntityNbt()));
            }

            List<List<String>> lines = new ArrayList<>();

            for (int side = 0; side < states.size(); side++)
            {
                lines.add(states.get(side) == null ? List.of(translate("untracked")) : blockLines(side, states, data));
            }

            return new Sides(lines.get(0), lines.get(1), lines.get(2));
        }
        catch (IOException e)
        {
            LvcDiagnostics.warn("Merge conflict has an unreadable block pos={} error='{}'", conflict.position(), e.getMessage());
            return Sides.of(conflict.current(), conflict.base(), conflict.source(), side -> List.of(side.blockState()));
        }
    }

    // Names the block, then only what is not the same on all sides.
    private static List<String> blockLines(int side, List<BlockState> states, List<CompoundTag> data)
    {
        BlockState state = states.get(side);
        List<String> lines = new ArrayList<>();
        lines.add(state.getBlock().getName().getString());

        for (Property<?> property : state.getProperties())
        {
            if (states.stream().filter(Objects::nonNull).map(other -> value(other, property)).distinct().count() > 1)
            {
                lines.add(property.getName() + " = " + value(state, property));
            }
        }

        Set<String> keys = new TreeSet<>();
        data.forEach(tag -> keys.addAll(tag.keySet()));

        for (String key : keys)
        {
            Tag value = data.get(side).get(key);

            if (value != null && data.stream().map(tag -> tag.get(key)).distinct().count() > 1)
            {
                lines.add(value instanceof ListTag list && key.equals("Items") ?
                        translate("item_stacks", list.size()) : key + ": " + value);
            }
        }

        return lines;
    }

    @Nullable
    private static Object value(BlockState state, Property<?> property)
    {
        return state.hasProperty(property) ? state.getValue(property) : null;
    }

    private static List<String> manifest(LvcManifest manifest)
    {
        List<String> lines = new ArrayList<>();
        lines.add(manifest.name());
        manifest.sites().forEach(site -> lines.add(site.name() + " (" + site.dimension() + ")"));
        return lines;
    }

    private static List<String> site(LvcManifest.Site site)
    {
        List<String> lines = new ArrayList<>();
        lines.add(site.name() + " (" + site.dimension() + ")");
        site.regions().forEach(region -> lines.add(region.name() + ": " + vector(region.min()) + " / " + vector(region.size())));
        return lines;
    }

    private static List<String> entities(List<LvcChunk.EntityRecord> side, List<LvcChunk.EntityRecord> base)
    {
        Set<String> lines = new LinkedHashSet<>();
        side.forEach(entity -> lines.add((contains(base, entity) ? "" : "+ ") + entity(entity)));
        base.stream().filter(entity -> !contains(side, entity)).forEach(entity -> lines.add("- " + entity(entity)));
        return lines.isEmpty() ? List.of(translate("no_entities")) : List.copyOf(lines);
    }

    private static boolean contains(List<LvcChunk.EntityRecord> entities, LvcChunk.EntityRecord entity)
    {
        return entities.stream().anyMatch(other -> Arrays.equals(other.canonicalNbt(), entity.canonicalNbt()));
    }

    private static String entity(LvcChunk.EntityRecord entity)
    {
        try
        {
            CompoundTag tag = LvcCanonicalNbt.decodeUnnamedCompound(entity.canonicalNbt());
            String id = tag.getStringOr("id", "?");
            ListTag position = tag.getListOrEmpty("Pos");
            String name = BuiltInRegistries.ENTITY_TYPE.getOptional(Identifier.tryParse(id)).map(type -> type.getDescription().getString()).orElse(id);
            return position.size() != 3 ? name : String.format("%s (%.1f, %.1f, %.1f)", name,
                    position.getDoubleOr(0, 0), position.getDoubleOr(1, 0), position.getDoubleOr(2, 0));
        }
        catch (IOException e)
        {
            return "?";
        }
    }

    private static String vector(List<Integer> values)
    {
        LvcIntPosition position = LvcIntPosition.fromList(values);
        return position.x() + ", " + position.y() + ", " + position.z();
    }

    private static String translate(String key, Object... args)
    {
        return StringUtils.translate(PREFIX + key, args);
    }
}
