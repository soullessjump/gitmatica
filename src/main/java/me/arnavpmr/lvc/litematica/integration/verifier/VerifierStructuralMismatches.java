package me.arnavpmr.lvc.litematica.integration.verifier;

import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

import fi.dy.masa.litematica.schematic.verifier.SchematicVerifier.BlockMismatch;
import fi.dy.masa.litematica.schematic.verifier.SchematicVerifier.MismatchType;

/** Stable HEAD-sourced removals that intentionally ignore live world changes. */
final class VerifierStructuralMismatches
{
    private final Map<BlockPos, BlockMismatch> active = new LinkedHashMap<>();
    private final Map<BlockPos, BlockMismatch> hidden = new LinkedHashMap<>();
    private final Map<BlockPos, BlockMismatch> ignored = new HashMap<>();

    void clearForVerifierReset()
    {
        this.active.clear();
        this.hidden.clear();
    }

    void setExpectedStates(Map<BlockPos, BlockState> expectedStates)
    {
        this.active.clear();
        this.hidden.clear();

        if (expectedStates.isEmpty())
        {
            this.ignored.clear();
            return;
        }

        BlockState air = Blocks.AIR.defaultBlockState();

        for (Map.Entry<BlockPos, BlockState> entry : expectedStates.entrySet())
        {
            BlockMismatch mismatch = new BlockMismatch(
                    MismatchType.MISSING, entry.getValue(), air, 1);
            Map<BlockPos, BlockMismatch> destination =
                    mismatch.equals(this.ignored.get(entry.getKey())) ? this.hidden : this.active;
            destination.put(entry.getKey().immutable(), mismatch);
        }
    }

    Map<BlockPos, BlockMismatch> active()
    {
        return Map.copyOf(this.active);
    }

    int activeCount()
    {
        return this.active.size();
    }

    boolean hide(BlockMismatch mismatch, Collection<BlockPos> positions)
    {
        boolean found = false;

        for (BlockPos position : positions)
        {
            BlockMismatch current = this.active.get(position);

            if (mismatch.equals(current))
            {
                this.active.remove(position);
                this.hidden.put(position.immutable(), current);
                this.ignored.put(position.immutable(), current);
                found = true;
            }
        }

        return found;
    }

    void resetHidden()
    {
        this.ignored.clear();
        this.active.putAll(this.hidden);
        this.hidden.clear();
    }

    boolean hasHidden()
    {
        return !this.hidden.isEmpty() || !this.ignored.isEmpty();
    }
}
