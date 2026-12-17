package me.arnavpmr.lvc.mc.preview;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.ARGB;
import org.joml.Quaternionfc;
import org.joml.Vector3f;

/** Tinted faces and outlines around the changed blocks; neighbors of the same color share one outline. */
public final class LvcPreviewHighlights
{
    private static final int SIZE = LvcSceneSnapshot.SIZE;
    private static final int FACE_ALPHA = 0x50;
    private static final float FACE_OFFSET = 0.01F;

    private final List<Face> faces = new ArrayList<>();
    private final List<Edge> edges = new ArrayList<>();

    public LvcPreviewHighlights(BlockPos min, Map<BlockPos, Integer> colors)
    {
        Map<Integer, BitSet> blocksByColor = new HashMap<>();
        colors.forEach((pos, color) ->
        {
            BlockPos local = pos.subtract(min);
            int index = index(local.getX(), local.getY(), local.getZ());

            if (index >= 0)
            {
                blocksByColor.computeIfAbsent(color, ignored -> new BitSet()).set(index);
            }
        });
        blocksByColor.forEach((color, blocks) ->
        {
            this.addFaces(blocks, ARGB.color(FACE_ALPHA, color));
            this.addEdges(blocks, ARGB.color(0xFF, color));
        });
    }

    public List<Face> faces()
    {
        return this.faces;
    }

    public List<Edge> edges()
    {
        return this.edges;
    }

    void writeFaces(PoseStack.Pose pose, VertexConsumer buffer)
    {
        for (Face face : this.faces)
        {
            Vector3f normal = new Vector3f(face.side().getUnitVec3f());
            Vector3f across = new Vector3f(Math.abs(normal.y()), Math.abs(normal.z()), Math.abs(normal.x()));
            Vector3f up = new Vector3f(normal).cross(across);
            Vector3f center = new Vector3f(face.x() + 0.5F, face.y() + 0.5F, face.z() + 0.5F).fma(0.5F + FACE_OFFSET, normal);
            corner(pose, buffer, center, across, up, -0.5F, -0.5F, face.color());
            corner(pose, buffer, center, across, up, 0.5F, -0.5F, face.color());
            corner(pose, buffer, center, across, up, 0.5F, 0.5F, face.color());
            corner(pose, buffer, center, across, up, -0.5F, 0.5F, face.color());
        }
    }

    // Drawn flat in front of everything, so the outlines also show through the blocks before them.
    void writeEdges(PoseStack.Pose pose, VertexConsumer buffer, Quaternionfc rotation, float width)
    {
        float half = SIZE / 2.0F;

        for (Edge edge : this.edges)
        {
            Vector3f from = new Vector3f(edge.x() - half, edge.y() - half, edge.z() - half);
            Vector3f to = new Vector3f(from).fma(edge.length(),
                    Direction.fromAxisAndDirection(edge.axis(), Direction.AxisDirection.POSITIVE).getUnitVec3f());
            rotation.transform(from);
            rotation.transform(to);
            float dx = to.x() - from.x();
            float dy = to.y() - from.y();
            float length = (float) Math.sqrt(dx * dx + dy * dy);

            if (length < 1.0E-3F)
            {
                continue;
            }

            dx *= width / 2 / length;
            dy *= width / 2 / length;
            float[] x = {from.x() - dx - dy, from.x() - dx + dy, to.x() + dx + dy, to.x() + dx - dy};
            float[] y = {from.y() - dy + dx, from.y() - dy - dx, to.y() + dy - dx, to.y() + dy + dx};

            for (int corner = 0; corner < 4; corner++)
            {
                buffer.addVertex(pose, x[corner], y[corner], 0).setColor(edge.color());
            }
        }
    }

    private static void corner(PoseStack.Pose pose, VertexConsumer buffer, Vector3f center, Vector3f across, Vector3f up,
                               float a, float b, int color)
    {
        buffer.addVertex(pose, center.x() + across.x() * a + up.x() * b, center.y() + across.y() * a + up.y() * b,
                center.z() + across.z() * a + up.z() * b).setColor(color);
    }

    private void addFaces(BitSet blocks, int color)
    {
        blocks.stream().forEach(index ->
        {
            int x = index % SIZE;
            int y = index / (SIZE * SIZE);
            int z = index / SIZE % SIZE;

            for (Direction side : Direction.values())
            {
                if (!contains(blocks, x + side.getStepX(), y + side.getStepY(), z + side.getStepZ()))
                {
                    this.faces.add(new Face(x, y, z, side, color));
                }
            }
        });
    }

    private void addEdges(BitSet blocks, int color)
    {
        for (Direction.Axis axis : Direction.Axis.values())
        {
            for (int u = 0; u <= SIZE; u++)
            {
                for (int v = 0; v <= SIZE; v++)
                {
                    int start = -1;

                    for (int along = 0; along <= SIZE; along++)
                    {
                        boolean edge = along < SIZE && isEdge(blocks, axis, along, u, v);

                        if (edge && start < 0)
                        {
                            start = along;
                        }
                        else if (!edge && start >= 0)
                        {
                            this.edges.add(edge(axis, start, u, v, along - start, color));
                            start = -1;
                        }
                    }
                }
            }
        }
    }

    private static boolean isEdge(BitSet blocks, Direction.Axis axis, int along, int u, int v)
    {
        boolean a = containsAlong(blocks, axis, along, u - 1, v - 1);
        boolean b = containsAlong(blocks, axis, along, u, v - 1);
        boolean c = containsAlong(blocks, axis, along, u - 1, v);
        boolean d = containsAlong(blocks, axis, along, u, v);
        boolean flat = a == b && c == d || a == c && b == d;
        return !flat;
    }

    private static boolean containsAlong(BitSet blocks, Direction.Axis axis, int along, int u, int v)
    {
        return switch (axis)
        {
            case X -> contains(blocks, along, u, v);
            case Y -> contains(blocks, u, along, v);
            case Z -> contains(blocks, u, v, along);
        };
    }

    private static Edge edge(Direction.Axis axis, int along, int u, int v, int length, int color)
    {
        return switch (axis)
        {
            case X -> new Edge(along, u, v, axis, length, color);
            case Y -> new Edge(u, along, v, axis, length, color);
            case Z -> new Edge(u, v, along, axis, length, color);
        };
    }

    private static boolean contains(BitSet blocks, int x, int y, int z)
    {
        int index = index(x, y, z);
        return index >= 0 && blocks.get(index);
    }

    private static int index(int x, int y, int z)
    {
        return (x | y | z) >= 0 && x < SIZE && y < SIZE && z < SIZE ? (y * SIZE + z) * SIZE + x : -1;
    }

    public record Face(int x, int y, int z, Direction side, int color)
    {
    }

    public record Edge(int x, int y, int z, Direction.Axis axis, int length, int color)
    {
    }
}
