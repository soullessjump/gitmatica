package me.arnavpmr.lvc.mc.capture;

import net.minecraft.world.phys.AABB;
import me.arnavpmr.lvc.core.model.LvcBlockBox;
import me.arnavpmr.lvc.core.model.LvcPlacementFrame;

public final class LvcEntitySearchBox
{
    private static final double TURNED_MARGIN = 1.0E-3;

    private LvcEntitySearchBox()
    {
    }

    /** Callers still check the exact project position of what they find. */
    public static AABB of(LvcBlockBox projectBox, LvcPlacementFrame frame)
    {
        LvcBlockBox box = frame.toWorld(projectBox);
        AABB bounds = new AABB(box.min().x(), box.min().y(), box.min().z(), box.max().x() + 1, box.max().y() + 1, box.max().z() + 1);
        // Turning swaps the open and closed sides of a block, so an entity exactly on an edge can end up just outside.
        return frame.turn().isNone() ? bounds : bounds.inflate(TURNED_MARGIN);
    }
}
