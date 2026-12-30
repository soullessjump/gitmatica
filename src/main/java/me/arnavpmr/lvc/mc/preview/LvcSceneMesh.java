package me.arnavpmr.lvc.mc.preview;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.QuadInstance;
import com.mojang.blaze3d.vertex.VertexConsumer;
import it.unimi.dsi.fastutil.floats.FloatArrayList;
import it.unimi.dsi.fastutil.ints.IntArrayList;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.geom.builders.UVPair;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.block.BlockModelLighter;
import net.minecraft.client.renderer.block.BlockModelRenderState;
import net.minecraft.client.renderer.block.BlockModelResolver;
import net.minecraft.client.renderer.block.BlockQuadOutput;
import net.minecraft.client.renderer.block.BlockStateModelSet;
import net.minecraft.client.renderer.block.FluidRenderer;
import net.minecraft.client.renderer.block.ModelBlockRenderer;
import net.minecraft.client.renderer.block.model.BlockDisplayContext;
import net.minecraft.client.renderer.chunk.ChunkSectionLayer;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.model.ModelManager;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.core.BlockPos;
import net.minecraft.util.ARGB;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector3fc;

/** The visible faces of a snapshot, built once (on any thread) and redrawn from any angle. */
public final class LvcSceneMesh
{
    private static final int FULL_LIGHT = LightCoordsUtil.pack(15, 15);
    private static final int VERTEX_FLOATS = 8;
    private static final int VERTEX_INTS = 2;

    private final Map<ChunkSectionLayer, Layer> layers = new EnumMap<>(ChunkSectionLayer.class);
    private final List<SpecialBlock> specialBlocks = new ArrayList<>();
    private final BlockStateModelSet models;
    private int quads;

    public LvcSceneMesh(LvcSceneSnapshot snapshot)
    {
        Minecraft minecraft = Minecraft.getInstance();
        ModelManager models = minecraft.getModelManager();
        this.models = models.getBlockStateModelSet();
        ModelBlockRenderer blockRenderer = new ModelBlockRenderer(true, true, minecraft.getBlockColors());
        FluidRenderer fluidRenderer = new FluidRenderer(models.getFluidStateModelSet());
        BlockQuadOutput blockOutput = (x, y, z, quad, instance) -> this.add(quad.materialInfo().layer(), x, y, z, quad, instance);
        QuadInstance fluidInstance = new QuadInstance();
        BlockModelLighter.enableCaching();

        try
        {
            for (int index = 0; index < snapshot.blockCount(); index++)
            {
                BlockState state = snapshot.state(index);

                if (state.isAir())
                {
                    continue;
                }

                BlockPos pos = snapshot.position(index);
                BlockPos local = pos.subtract(snapshot.min());
                FluidState fluid = state.getFluidState();

                if (!fluid.isEmpty())
                {
                    // FluidRenderer places its faces within the chunk section, not within the snapshot.
                    int shiftX = local.getX() - (pos.getX() & 15);
                    int shiftY = local.getY() - (pos.getY() & 15);
                    int shiftZ = local.getZ() - (pos.getZ() & 15);
                    fluidRenderer.tesselate(snapshot, pos, (layer, x, y, z, quad, color, brightness, light) ->
                    {
                        fluidInstance.setColor(color);
                        fluidInstance.setBrightness((short) brightness);
                        fluidInstance.setLightCoords(light);
                        this.add(layer, x + shiftX, y + shiftY, z + shiftZ, quad, fluidInstance);
                    }, state, fluid);
                }

                if (state.getRenderShape() != RenderShape.MODEL)
                {
                    continue;
                }

                int before = this.quads;
                blockRenderer.tesselateBlock(blockOutput, local.getX(), local.getY(), local.getZ(), snapshot, pos, state,
                        this.models.get(state), state.getSeed(pos));

                if (this.quads == before && state.hasBlockEntity())
                {
                    this.specialBlocks.add(new SpecialBlock(local, state));
                }
            }
        }
        finally
        {
            BlockModelLighter.clearCache();
        }
    }

    public int quads()
    {
        return this.quads;
    }

    public boolean isOutdated()
    {
        return Minecraft.getInstance().getModelManager().getBlockStateModelSet() != this.models;
    }

    void submit(PoseStack poseStack, SubmitNodeCollector collector)
    {
        this.layers.forEach((layer, faces) -> collector.submitCustomGeometry(poseStack, renderType(layer), faces::write));

        if (this.specialBlocks.isEmpty())
        {
            return;
        }

        BlockModelResolver resolver = new BlockModelResolver(Minecraft.getInstance().getModelManager());

        for (SpecialBlock block : this.specialBlocks)
        {
            BlockModelRenderState model = new BlockModelRenderState();
            resolver.update(model, block.state(), BlockDisplayContext.create());
            poseStack.pushPose();
            poseStack.translate(block.local().getX(), block.local().getY(), block.local().getZ());
            model.submit(poseStack, collector, FULL_LIGHT, OverlayTexture.NO_OVERLAY, 0);
            poseStack.popPose();
        }
    }

    private static RenderType renderType(ChunkSectionLayer layer)
    {
        return switch (layer)
        {
            case SOLID -> RenderTypes.solidMovingBlock();
            case CUTOUT -> RenderTypes.cutoutMovingBlock();
            case TRANSLUCENT -> RenderTypes.translucentMovingBlock();
        };
    }

    private void add(ChunkSectionLayer layer, float x, float y, float z, BakedQuad quad, QuadInstance instance)
    {
        this.layers.computeIfAbsent(layer, ignored -> new Layer()).add(x, y, z, quad, instance);
        this.quads++;
    }

    private record SpecialBlock(BlockPos local, BlockState state)
    {
    }

    private static final class Layer
    {
        private final FloatArrayList floats = new FloatArrayList();
        private final IntArrayList ints = new IntArrayList();

        private void add(float x, float y, float z, BakedQuad quad, QuadInstance instance)
        {
            Vector3fc normal = quad.direction().getUnitVec3f();
            int emission = quad.materialInfo() != null ? quad.materialInfo().lightEmission() : 0;

            for (int vertex = 0; vertex < BakedQuad.VERTEX_COUNT; vertex++)
            {
                Vector3fc position = quad.position(vertex);
                long uv = quad.packedUV(vertex);
                this.floats.add(position.x() + x);
                this.floats.add(position.y() + y);
                this.floats.add(position.z() + z);
                this.floats.add(UVPair.unpackU(uv));
                this.floats.add(UVPair.unpackV(uv));
                this.floats.add(normal.x());
                this.floats.add(normal.y());
                this.floats.add(normal.z());
                this.ints.add(ARGB.scaleRGB(instance.getColor(), instance.getBrightness(vertex)));
                this.ints.add(instance.getLightCoordsWithEmission(vertex, emission));
            }
        }

        private void write(PoseStack.Pose pose, VertexConsumer buffer)
        {
            float[] f = this.floats.elements();
            int[] i = this.ints.elements();
            int vertices = this.ints.size() / VERTEX_INTS;
            Matrix4f matrix = pose.pose();
            Vector3f position = new Vector3f();
            Vector3f normal = new Vector3f();

            for (int vertex = 0; vertex < vertices; vertex++)
            {
                int at = vertex * VERTEX_FLOATS;
                matrix.transformPosition(f[at], f[at + 1], f[at + 2], position);
                pose.transformNormal(f[at + 5], f[at + 6], f[at + 7], normal);
                buffer.addVertex(position.x(), position.y(), position.z(), i[vertex * VERTEX_INTS], f[at + 3], f[at + 4],
                        OverlayTexture.NO_OVERLAY, i[vertex * VERTEX_INTS + 1], normal.x(), normal.y(), normal.z());
            }
        }
    }
}
