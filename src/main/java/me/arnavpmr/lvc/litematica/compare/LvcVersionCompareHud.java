package me.arnavpmr.lvc.litematica.compare;

import java.util.ArrayList;
import java.util.List;
import java.util.StringJoiner;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.phys.Vec3;
import me.arnavpmr.lvc.litematica.config.LvcHotkeys;
import me.arnavpmr.lvc.litematica.integration.verifier.VerifierMismatchMetadata;

import fi.dy.masa.litematica.schematic.verifier.SchematicVerifier.BlockMismatch;
import fi.dy.masa.malilib.config.options.ConfigHotkey;
import fi.dy.masa.malilib.render.GuiContext;
import fi.dy.masa.malilib.render.RenderUtils;
import fi.dy.masa.malilib.util.GuiUtils;
import fi.dy.masa.malilib.util.StringUtils;

public final class LvcVersionCompareHud
{
    private static final int TOP = 4;
    private static final int PADDING = 4;
    private static final int LINE_HEIGHT = 11;
    private static final int BACKGROUND_COLOR = 0xA0000000;
    private static final int TITLE_COLOR = 0xFFFFD36A;
    private static final int TEXT_COLOR = 0xFFE0E0E0;
    private static final int CHANGE_COLOR = 0xFFFFFFFF;
    private static final double LOOK_DISTANCE = 48.0;
    private static final double LOOK_STEP = 0.1;

    private LvcVersionCompareHud()
    {
    }

    public static void render(GuiContext ctx)
    {
        LvcVersionCompare compare = LvcVersionCompare.current();

        if (compare == null || GuiUtils.getCurrentScreen() != null || ctx.mc().gui.hud.isHidden())
        {
            return;
        }

        List<Line> lines = lines(compare);
        int width = lines.stream().mapToInt(line -> StringUtils.getStringWidth(line.text())).max().orElse(0) + PADDING * 2;
        int x = (GuiUtils.getScaledWindowWidth() - width) / 2;
        int y = TOP + PADDING;
        RenderUtils.drawRect(ctx, x, TOP, width, lines.size() * LINE_HEIGHT + PADDING * 2 - 2, BACKGROUND_COLOR);

        for (Line line : lines)
        {
            StringUtils.drawString(ctx, x + (width - StringUtils.getStringWidth(line.text())) / 2, y, line.color(), line.text());
            y += LINE_HEIGHT;
        }
    }

    private static List<Line> lines(LvcVersionCompare compare)
    {
        List<Line> lines = new ArrayList<>();
        String before = compare.plan().before().label();
        String after = compare.plan().after() != null ? compare.plan().after().label() :
                StringUtils.translate("gitmatica.gui.label.version_compare.world");
        lines.add(new Line(StringUtils.translate("gitmatica.gui.label.version_compare.title", before, after), TITLE_COLOR));

        if (!compare.ready())
        {
            lines.add(new Line(StringUtils.translate(compare.ending() ?
                    "gitmatica.gui.label.version_compare.ending" : "gitmatica.gui.label.version_compare.preparing"), TEXT_COLOR));
            return lines;
        }

        if (compare.plan().after() != null)
        {
            lines.add(new Line(StringUtils.translate("gitmatica.gui.label.version_compare.showing",
                    compare.showingBefore() ? before : after, keys(LvcHotkeys.SWITCH_COMPARED_VERSION)), TEXT_COLOR));
        }

        BlockPos nearest = compare.nearestChange();
        String end = keys(LvcHotkeys.END_COMPARISON);
        Minecraft minecraft = Minecraft.getInstance();

        if (nearest != null && minecraft.player != null)
        {
            int distance = (int) Math.round(Math.sqrt(minecraft.player.blockPosition().distSqr(nearest)));
            lines.add(new Line(StringUtils.translate("gitmatica.gui.label.version_compare.nearest", compare.changes().size(),
                    nearest.getX(), nearest.getY(), nearest.getZ(), distance, end), TEXT_COLOR));
        }
        else
        {
            lines.add(new Line(StringUtils.translate("gitmatica.gui.label.version_compare.count", compare.changes().size(), end), TEXT_COLOR));
        }

        BlockMismatch looked = lookedAtChange(compare);

        if (looked != null)
        {
            lines.add(new Line(describe(looked), CHANGE_COLOR));
        }

        return lines;
    }

    // A removed block is air while the later version is shown, so the crosshair target alone would miss it.
    @Nullable
    private static BlockMismatch lookedAtChange(LvcVersionCompare compare)
    {
        Minecraft minecraft = Minecraft.getInstance();

        if (minecraft.player == null || compare.changes().isEmpty())
        {
            return null;
        }

        Vec3 eye = minecraft.player.getEyePosition();
        Vec3 look = minecraft.player.getLookAngle();
        double reach = minecraft.player.pick(LOOK_DISTANCE, 1.0F, false).getLocation().distanceTo(eye) + LOOK_STEP;

        for (double distance = 0; distance <= reach; distance += LOOK_STEP)
        {
            BlockMismatch mismatch = compare.changes().get(BlockPos.containing(eye.add(look.scale(distance))));

            if (mismatch != null)
            {
                return mismatch;
            }
        }

        return null;
    }

    private static String describe(BlockMismatch mismatch)
    {
        BlockState before = mismatch.stateExpected();
        BlockState after = mismatch.stateFound();

        if (VerifierMismatchMetadata.isInventoryMismatch(mismatch))
        {
            return StringUtils.translate("gitmatica.gui.label.version_compare.inventory", name(after));
        }

        if (before.getBlock() != after.getBlock())
        {
            return name(before) + " \u2192 " + name(after);
        }

        StringJoiner properties = new StringJoiner(", ");

        for (Property<?> property : before.getProperties())
        {
            if (!before.getValue(property).equals(after.getValue(property)))
            {
                properties.add(property.getName() + ": " + value(before, property) + " \u2192 " + value(after, property));
            }
        }

        return name(after) + "  " + properties;
    }

    private static <T extends Comparable<T>> String value(BlockState state, Property<T> property)
    {
        return property.getName(state.getValue(property));
    }

    private static String name(BlockState state)
    {
        return state.isAir() ? StringUtils.translate("gitmatica.gui.label.version_compare.air") : state.getBlock().getName().getString();
    }

    private static String keys(ConfigHotkey hotkey)
    {
        String keys = hotkey.getKeybind().getKeysDisplayString();
        return keys.isBlank() ? StringUtils.translate("gitmatica.gui.label.version_compare.no_key") : keys;
    }

    private record Line(String text, int color)
    {
    }
}
