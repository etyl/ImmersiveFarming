package net.etylop.immersivefarming.client.renderer;

import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongArrayList;
import net.etylop.immersivefarming.ImmersiveFarming;
import net.etylop.immersivefarming.block.custom.Soil;
import net.etylop.immersivefarming.utils.IFFunctions;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.client.renderer.block.BlockRenderDispatcher;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.SectionPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.client.event.RegisterShadersEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.client.model.data.ModelData;
import net.minecraftforge.event.TickEvent;

import java.io.IOException;
import java.util.List;

/**
 * Client only: makes diseased crops look sick, whatever the crop (vanilla or modded).
 * <p>
 * The plant standing on each diseased soil near the camera is drawn a second time, over itself, with its own baked
 * model and a shader that turns the leaves into withered straw and brown, with dark rot spots and grey-violet mould
 * blotches. The crop's own texture keeps its detail (the colour follows its brightness) and its transparent texels stay
 * transparent. Blockstates are already synced, so no packet is needed: diseased soils are found by a small scan around
 * the camera, spread over ticks and skipping every chunk section whose palette holds no diseased soil.
 */
public final class DiseasedCropRenderer {
    /** Horizontal and vertical reach around the camera, in blocks. */
    private static final int RADIUS = 48;
    private static final int CHUNK_RADIUS = (RADIUS >> 4) + 1;
    /** Chunk columns scanned per tick: the whole area is refreshed every 9 ticks. */
    private static final int COLUMNS_PER_TICK = 2 * CHUNK_RADIUS + 1;

    private static final Direction[] DIRECTIONS = Direction.values();

    private static ShaderInstance shader;
    private static RenderType renderType;
    private static BufferBuilder buffer;

    /** Diseased soil positions found by the last scan of each chunk column, by ChunkPos.toLong. */
    private static final Long2ObjectMap<long[]> DISEASED = new Long2ObjectOpenHashMap<>();
    private static ClientLevel scannedLevel;
    private static int scanCursor;

    private static final RandomSource RANDOM = RandomSource.create();
    private static final BlockPos.MutableBlockPos MUTABLE = new BlockPos.MutableBlockPos();
    private static final float[] SHADE = new float[4];
    private static final int[] LIGHT = new int[4];

    private DiseasedCropRenderer() {}

    public static void onRegisterShaders(RegisterShadersEvent event) {
        try {
            event.registerShader(new ShaderInstance(event.getResourceProvider(),
                            new ResourceLocation(ImmersiveFarming.MOD_ID, "rendertype_diseased_crop"), DefaultVertexFormat.NEW_ENTITY),
                    loaded -> shader = loaded);
        } catch (IOException e) {
            ImmersiveFarming.log.error("Could not load the diseased crop shader, sick crops will not be tinted", e);
        }
    }

    /* ---------------------------------------------------------------- */
    /* Scan                                                              */
    /* ---------------------------------------------------------------- */

    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level != scannedLevel) {
            DISEASED.clear();
            scannedLevel = level;
            scanCursor = 0;
        }
        if (level == null || mc.isPaused()) return;

        Vec3 camera = mc.gameRenderer.getMainCamera().getPosition();
        int camChunkX = SectionPos.blockToSectionCoord(camera.x);
        int camChunkZ = SectionPos.blockToSectionCoord(camera.z);
        int side = 2 * CHUNK_RADIUS + 1;

        // Forget the columns that are now out of reach
        DISEASED.keySet().removeIf(key -> Math.abs(ChunkPos.getX(key) - camChunkX) > CHUNK_RADIUS
                || Math.abs(ChunkPos.getZ(key) - camChunkZ) > CHUNK_RADIUS);

        int minY = Mth.floor(camera.y) - RADIUS, maxY = Mth.floor(camera.y) + RADIUS;
        for (int i = 0; i < COLUMNS_PER_TICK; i++) {
            int index = scanCursor;
            scanCursor = (scanCursor + 1) % (side * side);
            int chunkX = camChunkX + index % side - CHUNK_RADIUS;
            int chunkZ = camChunkZ + index / side - CHUNK_RADIUS;
            long[] found = scanColumn(level, chunkX, chunkZ, minY, maxY);
            if (found.length == 0) DISEASED.remove(ChunkPos.asLong(chunkX, chunkZ));
            else DISEASED.put(ChunkPos.asLong(chunkX, chunkZ), found);
        }
    }

    private static long[] scanColumn(ClientLevel level, int chunkX, int chunkZ, int minY, int maxY) {
        LevelChunk chunk = level.getChunkSource().getChunk(chunkX, chunkZ, false);
        if (chunk == null) return new long[0];
        LongArrayList found = null;
        LevelChunkSection[] sections = chunk.getSections();
        for (int s = 0; s < sections.length; s++) {
            LevelChunkSection section = sections[s];
            int sectionY = chunk.getSectionYFromSectionIndex(s);
            int baseY = SectionPos.sectionToBlockCoord(sectionY);
            if (baseY + 15 < minY || baseY > maxY) continue;
            // The palette check skips nearly every section without reading a single block
            if (section.hasOnlyAir() || !section.maybeHas(Soil::isDiseased)) continue;
            for (int y = 0; y < 16; y++)
                for (int z = 0; z < 16; z++)
                    for (int x = 0; x < 16; x++) {
                        if (Soil.isDiseased(section.getBlockState(x, y, z))) {
                            if (found == null) found = new LongArrayList();
                            found.add(BlockPos.asLong(SectionPos.sectionToBlockCoord(chunkX) + x, baseY + y, SectionPos.sectionToBlockCoord(chunkZ) + z));
                        }
                    }
        }
        return found == null ? new long[0] : found.toLongArray();
    }

    /* ---------------------------------------------------------------- */
    /* Rendering                                                         */
    /* ---------------------------------------------------------------- */

    public static void onRenderLevelStage(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_CUTOUT_BLOCKS || shader == null || DISEASED.isEmpty()) return;
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level == null || level != scannedLevel) return;

        if (renderType == null) renderType = Type.create(() -> shader);
        if (buffer == null) buffer = new BufferBuilder(1 << 16);
        MultiBufferSource.BufferSource source = MultiBufferSource.immediate(buffer);
        VertexConsumer consumer = source.getBuffer(renderType);

        Vec3 camera = event.getCamera().getPosition();
        Frustum frustum = event.getFrustum();
        PoseStack poseStack = event.getPoseStack();
        BlockRenderDispatcher dispatcher = mc.getBlockRenderer();
        double maxDistSqr = (double) RADIUS * RADIUS;

        for (long[] positions : DISEASED.values()) {
            for (long packed : positions) {
                MUTABLE.set(packed);
                if (MUTABLE.distToCenterSqr(camera) > maxDistSqr) continue;
                // The state may have changed since the scan (cured, harvested): check it again
                if (!Soil.isDiseased(level.getBlockState(MUTABLE)) || !Soil.hasGrowingPlant(level, MUTABLE)) continue;
                BlockPos base = MUTABLE.above();
                BlockPos top = IFFunctions.getPlantTop(level, base);
                if (frustum != null && !frustum.isVisible(new AABB(base.getX(), base.getY(), base.getZ(), top.getX() + 1, top.getY() + 1, top.getZ() + 1)))
                    continue;
                int seed = (int) (Mth.getSeed(base.getX(), 0, base.getZ()) >>> 16);
                int overlay = (seed & 0xFF) | ((seed >>> 8) & 0xFF) << 16;
                for (BlockPos pos = base; pos.getY() <= top.getY(); pos = pos.above()) {
                    renderBlock(level, dispatcher, poseStack, consumer, pos, camera, overlay);
                }
            }
        }
        source.endBatch();
    }

    private static void renderBlock(ClientLevel level, BlockRenderDispatcher dispatcher, PoseStack poseStack, VertexConsumer consumer,
                                    BlockPos pos, Vec3 camera, int overlay) {
        BlockState state = level.getBlockState(pos);
        if (state.getRenderShape() != RenderShape.MODEL) return;
        BakedModel model = dispatcher.getBlockModel(state);
        ModelData data = level.getModelDataManager().getAt(pos);
        data = model.getModelData(level, pos, state, data == null ? ModelData.EMPTY : data);
        long randomSeed = state.getSeed(pos);
        Vec3 offset = state.getOffset(level, pos);
        int light = LevelRenderer.getLightColor(level, state, pos);
        java.util.Arrays.fill(LIGHT, light);

        poseStack.pushPose();
        poseStack.translate(pos.getX() - camera.x + offset.x, pos.getY() - camera.y + offset.y, pos.getZ() - camera.z + offset.z);
        PoseStack.Pose pose = poseStack.last();
        RANDOM.setSeed(randomSeed);
        for (RenderType layer : model.getRenderTypes(state, RANDOM, data)) {
            for (Direction direction : DIRECTIONS) {
                RANDOM.setSeed(randomSeed);
                List<BakedQuad> quads = model.getQuads(state, direction, RANDOM, data, layer);
                if (!quads.isEmpty() && net.minecraft.world.level.block.Block.shouldRenderFace(state, level, pos, direction, pos.relative(direction)))
                    putQuads(level, pose, consumer, quads, overlay);
            }
            RANDOM.setSeed(randomSeed);
            putQuads(level, pose, consumer, model.getQuads(state, null, RANDOM, data, layer), overlay);
        }
        poseStack.popPose();
    }

    private static void putQuads(ClientLevel level, PoseStack.Pose pose, VertexConsumer consumer, List<BakedQuad> quads, int overlay) {
        for (BakedQuad quad : quads) {
            java.util.Arrays.fill(SHADE, level.getShade(quad.getDirection(), quad.isShade()));
            consumer.putBulkData(pose, quad, SHADE, 1F, 1F, 1F, 1F, LIGHT, overlay, false);
        }
    }

    /** Render type of the overlay: blended over the crop without writing depth, pulled slightly towards the camera. */
    private static final class Type extends RenderType {
        private Type(String name, VertexFormat format, VertexFormat.Mode mode, int bufferSize, boolean crumbling, boolean sort,
                     Runnable setup, Runnable clear) {
            super(name, format, mode, bufferSize, crumbling, sort, setup, clear);
        }

        static RenderType create(java.util.function.Supplier<ShaderInstance> shader) {
            return RenderType.create(ImmersiveFarming.MOD_ID + "_diseased_crop", DefaultVertexFormat.NEW_ENTITY, VertexFormat.Mode.QUADS,
                    1 << 16, false, false, CompositeState.builder()
                            .setShaderState(new ShaderStateShard(shader))
                            .setTextureState(new TextureStateShard(InventoryMenu.BLOCK_ATLAS, false, false))
                            .setTransparencyState(TRANSLUCENT_TRANSPARENCY)
                            .setLightmapState(LIGHTMAP)
                            .setLayeringState(POLYGON_OFFSET_LAYERING)
                            .setWriteMaskState(COLOR_WRITE)
                            .createCompositeState(false));
        }
    }
}
