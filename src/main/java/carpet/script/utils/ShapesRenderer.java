package carpet.script.utils;

import carpet.script.CarpetScriptServer;
import carpet.script.external.Carpet;
import carpet.script.utils.shapes.ShapeDirection;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat.Mode;
import com.mojang.math.Axis;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.components.debug.DebugScreenEntries;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderBuffers;
import net.minecraft.client.renderer.block.BlockModelRenderState;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.entity.DisplayRenderer;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.gizmos.DrawableGizmoPrimitives;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.LevelRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.util.Mth;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4fStack;
import org.joml.Matrix4fc;
import org.joml.Quaternionf;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.function.BiFunction;

public class ShapesRenderer {
    private final Map<ResourceKey<Level>, Long2ObjectOpenHashMap<RenderedShape<? extends ShapeDispatcher.ExpiringShape>>> shapes;
    private final Map<ResourceKey<Level>, Long2ObjectOpenHashMap<RenderedShape<? extends ShapeDispatcher.ExpiringShape>>> labels;
    private final Minecraft client;

    private final Map<String, BiFunction<Minecraft, ShapeDispatcher.ExpiringShape, RenderedShape<? extends ShapeDispatcher.ExpiringShape>>> renderedShapes
            = new HashMap<>() {{
        this.put("line", RenderedLine::new);
        this.put("box", RenderedBox::new);
        this.put("sphere", RenderedSphere::new);
        this.put("cylinder", RenderedCylinder::new);
        this.put("label", RenderedText::new);
        this.put("polygon", RenderedPolyface::new);
        this.put("block", (c, s) -> new RenderedSprite(c, s, false));
        this.put("item", (c, s) -> new RenderedSprite(c, s, true));
    }};

    public static void rotatePoseStackByShapeDirection(PoseStack poseStack, ShapeDirection shapeDirection, Camera camera, Vec3 objectPos) {
        switch (shapeDirection) {
            case NORTH -> {
            }
            case SOUTH -> poseStack.mulPose(Axis.YP.rotationDegrees(180));
            case EAST -> poseStack.mulPose(Axis.YP.rotationDegrees(270));
            case WEST -> poseStack.mulPose(Axis.YP.rotationDegrees(90));
            case UP -> poseStack.mulPose(Axis.XP.rotationDegrees(90));
            case DOWN -> poseStack.mulPose(Axis.XP.rotationDegrees(-90));
            case CAMERA -> poseStack.mulPose(camera.rotation());
            case PLAYER -> {
                Vec3 vector = objectPos.subtract(camera.position());
                double x = vector.x;
                double y = vector.y;
                double z = vector.z;
                double d = Math.sqrt(x * x + z * z);
                float rotX = (float) (Math.atan2(x, z));
                float rotY = (float) (Math.atan2(y, d));

                // that should work somehow but it doesn't for some reason
                //matrices.mulPose(new Quaternion( -rotY, rotX, 0, false));

                poseStack.mulPose(Axis.YP.rotation(rotX));
                poseStack.mulPose(Axis.XP.rotation(-rotY));
            }
        }
    }

    public ShapesRenderer(Minecraft minecraftClient) {
        this.client = minecraftClient;
        this.shapes = new HashMap<>();
        this.labels = new HashMap<>();
    }

    public void render(RenderBuffers renderBuffers, LevelRenderState cameraa, Matrix4fc matrix4f, float partialTick) {
        Runnable token = Carpet.startProfilerSection("Script client");
        // posestack is not needed anymore - left as TODO to cleanup later
        PoseStack matrices = new PoseStack();

        Camera camera = this.client.gameRenderer.getMainCamera();
        ClientLevel iWorld = this.client.level;
        ResourceKey<Level> dimensionType = iWorld.dimension();
        if ((this.shapes.get(dimensionType) == null || this.shapes.get(dimensionType).isEmpty()) &&
                (this.labels.get(dimensionType) == null || this.labels.get(dimensionType).isEmpty())) {
            return;
        }
        long currentTime = this.client.level.getGameTime();
        ////RenderSystem.enableDepthTest();
        //RenderSystem.setShader(CoreShaders.POSITION_COLOR);
        ////RenderSystem.depthFunc(515);
        ////RenderSystem.enableBlend();
        ////RenderSystem.defaultBlendFunc();
        // too bright
        //RenderSystem.blendFuncSeparate(GlStateManager.SrcFactor.SRC_ALPHA, GlStateManager.DstFactor.ONE, GlStateManager.SrcFactor.ONE, GlStateManager.DstFactor.ZERO);
        // meh
        //RenderSystem.blendFuncSeparate(GlStateManager.SrcFactor.SRC_ALPHA, GlStateManager.DstFactor.ONE_MINUS_SRC_ALPHA, GlStateManager.SrcFactor.ONE, GlStateManager.DstFactor.ONE_MINUS_SRC_ALPHA);

        ////RenderSystem.disableCull();
        ////RenderSystem.depthMask(false);
        //RenderSystem.polygonOffset(-3f, -3f);
        //RenderSystem.enablePolygonOffset();

        Tesselator tesselator = Tesselator.getInstance();

        // render
        double cameraX = camera.position().x;
        double cameraY = camera.position().y;
        double cameraZ = camera.position().z;
        boolean entityBoxes = this.client.debugEntries.isCurrentlyEnabled(DebugScreenEntries.ENTITY_HITBOXES);

        final DrawableGizmoPrimitives normal = new DrawableGizmoPrimitives();
        final DrawableGizmoPrimitives onTop = new DrawableGizmoPrimitives();

        if (!this.shapes.isEmpty()) {
            this.shapes.get(dimensionType).long2ObjectEntrySet().removeIf(
                    entry -> entry.getValue().isExpired(currentTime)
            );
            Matrix4fStack matrixStack = RenderSystem.getModelViewStack();
            matrixStack.pushMatrix();
            //matrixStack.mul(matrices.last().pose());
            matrixStack.mul(matrix4f);

            // lines
            //RenderSystem.lineWidth(0.5F);
            this.shapes.get(dimensionType).values().forEach(s -> {
                if ((!s.shape.debug || entityBoxes) && s.shouldRender(dimensionType)) {
                    s.renderLines(matrices, cameraX, cameraY, cameraZ, partialTick, cameraa, s.shape.seethrough ? onTop : normal);
                }
            });
            // faces
            this.shapes.get(dimensionType).values().forEach(s -> {
                if ((!s.shape.debug || entityBoxes) && s.shouldRender(dimensionType)) {
                    s.renderFaces(tesselator, cameraX, cameraY, cameraZ, partialTick, s.shape.seethrough ? onTop : normal);
                }
            });
            //RenderSystem.lineWidth(1.0F);
            matrixStack.popMatrix();

        }
        if (!this.labels.isEmpty()) {
            this.labels.get(dimensionType).long2ObjectEntrySet().removeIf(
                    entry -> entry.getValue().isExpired(currentTime)
            );
            this.labels.get(dimensionType).values().forEach(s -> {
                if ((!s.shape.debug || entityBoxes) && s.shouldRender(dimensionType)) {
                    s.renderLines(matrices, cameraX, cameraY, cameraZ, partialTick, cameraa, s.shape.seethrough ? onTop : normal);
                }
            });
        }
        MultiBufferSource.BufferSource bufferSource = renderBuffers.bufferSource();
        bufferSource.endLastBatch();


        normal.render(matrices, bufferSource, cameraa.cameraRenderState, matrix4f);
        bufferSource.endLastBatch();

        if (false) {
            final RenderTarget mainRenderTarget = Minecraft.getInstance().getMainRenderTarget();
            RenderSystem.getDevice().createCommandEncoder().clearDepthTexture(mainRenderTarget.getDepthTexture(), 1.0);
            onTop.render(matrices, bufferSource, cameraa.cameraRenderState, matrix4f);
            bufferSource.endLastBatch();

            RenderSystem.getDevice().createCommandEncoder().clearDepthTexture(Minecraft.getInstance().getMainRenderTarget().getDepthTexture(), 1.0);

        }


        ////RenderSystem.enableCull();
        ////RenderSystem.depthMask(true);
        ////RenderSystem.enableBlend();
        ////RenderSystem.defaultBlendFunc();
        token.run();
    }

    public void addShapes(ListTag tag) {
        Runnable token = Carpet.startProfilerSection("Script client");
        for (int i = 0, count = tag.size(); i < count; i++) {
            this.addShape(tag.getCompound(i).orElseThrow());
        }
        token.run();
    }

    private void addShape(CompoundTag tag) {
        ShapeDispatcher.ExpiringShape shape = ShapeDispatcher.fromTag(tag, this.client.level);
        if (shape == null) {
            return;
        }
        BiFunction<Minecraft, ShapeDispatcher.ExpiringShape, RenderedShape<? extends ShapeDispatcher.ExpiringShape>> shapeFactory;
        shapeFactory = this.renderedShapes.get(tag.getString("shape").orElseThrow());
        if (shapeFactory == null) {
            CarpetScriptServer.LOG.info("Unrecognized shape: {}", tag.getString("shape"));
        } else {
            RenderedShape<?> rshape = shapeFactory.apply(this.client, shape);
            ResourceKey<Level> dim = shape.shapeDimension;
            long key = rshape.key();
            Map<ResourceKey<Level>, Long2ObjectOpenHashMap<RenderedShape<? extends ShapeDispatcher.ExpiringShape>>> container =
                    rshape.stageDeux() ? this.labels : this.shapes;
            RenderedShape<?> existing = container.computeIfAbsent(dim, d -> new Long2ObjectOpenHashMap<>()).get(key);
            if (existing != null) {   // promoting previous shape
                existing.promoteWith(rshape);
            } else {
                container.get(dim).put(key, rshape);
            }

        }
    }

    public void reset() {
        this.shapes.values().forEach(Long2ObjectOpenHashMap::clear);
        this.labels.values().forEach(Long2ObjectOpenHashMap::clear);
    }

    public void renewShapes() {
        Runnable token = Carpet.startProfilerSection("Script client");
        this.shapes.values().forEach(el -> el.values().forEach(shape -> shape.expiryTick++));
        this.labels.values().forEach(el -> el.values().forEach(shape -> shape.expiryTick++));

        token.run();
    }

    public abstract static class RenderedShape<T extends ShapeDispatcher.ExpiringShape> {
        protected T shape;
        protected Minecraft client;
        long expiryTick;
        double renderEpsilon;

        public abstract void renderLines(PoseStack matrices, double cx, double cy, double cz, float partialTick, LevelRenderState levelRenderState, DrawableGizmoPrimitives primitives);

        public void renderFaces(Tesselator tesselator, double cx, double cy, double cz, float partialTick, DrawableGizmoPrimitives primitives) {
        }

        protected RenderedShape(Minecraft client, T shape) {
            this.shape = shape;
            this.client = client;
            this.expiryTick = client.level.getGameTime() + shape.getExpiry();
            this.renderEpsilon = (3 + ((double) this.key()) / Long.MAX_VALUE) / 1000;
        }

        public boolean isExpired(long currentTick) {
            return this.expiryTick < currentTick;
        }

        public long key() {
            return this.shape.key(this.client.level.registryAccess());
        }

        public boolean shouldRender(ResourceKey<Level> dim) {
            if (this.shape.followEntity <= 0) {
                return true;
            }
            if (this.client.level == null) {
                return false;
            }
            if (this.client.level.dimension() != dim) {
                return false;
            }
            return this.client.level.getEntity(this.shape.followEntity) != null;
        }

        public boolean stageDeux() {
            return false;
        }

        public void promoteWith(RenderedShape<?> rshape) {
            this.expiryTick = rshape.expiryTick;
        }
    }

    public static class RenderedSprite extends RenderedShape<ShapeDispatcher.DisplayedSprite> {

        private final boolean isitem;
        private ItemDisplayContext transformType = ItemDisplayContext.NONE;

        private BlockPos blockPos;
        private BlockState blockState;
        private BlockEntity BlockEntity = null;

        protected RenderedSprite(Minecraft client, ShapeDispatcher.ExpiringShape shape, boolean isitem) {
            super(client, (ShapeDispatcher.DisplayedSprite) shape);
            this.isitem = isitem;
            if (isitem) {
                this.transformType = ItemDisplayContext.valueOf(((ShapeDispatcher.DisplayedSprite) shape).itemTransformType.toUpperCase(Locale.ROOT));
            }
        }

        @Override
        public void renderLines(PoseStack matrices, double cx, double cy,
                                double cz, float partialTick, LevelRenderState levelRenderState, DrawableGizmoPrimitives primitives) {
            if (this.shape.a == 0.0) {
                return;
            }

            Vec3 v1 = this.shape.relativiseRender(this.client.level, this.shape.pos, partialTick);
            Camera camera1 = this.client.gameRenderer.getMainCamera();

            matrices.pushPose();
            if (!this.isitem)// blocks should use its center as the origin
            {
                matrices.translate(0.5, 0.5, 0.5);
            }

            matrices.mulPose(camera1.rotation().conjugate(new Quaternionf()));

            matrices.translate(v1.x - cx, v1.y - cy, v1.z - cz);
            rotatePoseStackByShapeDirection(matrices, this.shape.facing, camera1, this.isitem ? v1 : v1.add(0.5, 0.5, 0.5));
            if (this.shape.tilt != 0.0f) {
                matrices.mulPose(Axis.ZP.rotationDegrees(-this.shape.tilt));
            }
            if (this.shape.lean != 0.0f) {
                matrices.mulPose(Axis.XP.rotationDegrees(-this.shape.lean));
            }
            if (this.shape.turn != 0.0f) {
                matrices.mulPose(Axis.YP.rotationDegrees(this.shape.turn));
            }
            matrices.scale(this.shape.scaleX, this.shape.scaleY, this.shape.scaleZ);

            if (!this.isitem) {
                // blocks should use its center as the origin
                matrices.translate(-0.5, -0.5, -0.5);
            } else {
                // items seems to be flipped by default
                matrices.mulPose(Axis.YP.rotationDegrees(180));
            }

            this.blockPos = BlockPos.containing(v1);
            int light = 0;
            if (this.client.level != null) {
                light = LightCoordsUtil.pack(
                        this.shape.blockLight < 0 ? this.client.level.getBrightness(LightLayer.BLOCK, this.blockPos) : this.shape.blockLight,
                        this.shape.skyLight < 0 ? this.client.level.getBrightness(LightLayer.SKY, this.blockPos) : this.shape.skyLight
                );
            }

            this.blockState = this.shape.blockState;

            MultiBufferSource.BufferSource immediate = this.client.renderBuffers().bufferSource();
            if (!this.isitem) {
                // draw the block itself
                if (this.blockState.getRenderShape() == RenderShape.MODEL) {
                    // this is equally wrong position wise as the BE type - need to investigate
                    //var blockRenderDispatcher = client.getBlockRenderer();


                    //var state = blockRenderDispatcher.getBlockModel(blockState);
                    BlockModelRenderState renderState = new BlockModelRenderState();
                    this.client.getBlockEntityRenderDispatcher().blockModelResolver.update(renderState, this.blockState, DisplayRenderer.BLOCK_DISPLAY_CONTEXT);
                    //renderState.model = state;
                    //renderState.block = blockState.getBlock();

                    renderState.submit(matrices, this.client.gameRenderer.getFeatureRenderDispatcher().getSubmitNodeStorage(), light, OverlayTexture.NO_OVERLAY, EntityRenderState.NO_OUTLINE);


                    //client.getBlockRenderer().renderSingleBlock(blockState, matrices, immediate, light, OverlayTexture.NO_OVERLAY);
                }

                // draw the block`s entity part
                if (this.BlockEntity == null) {
                    if (this.blockState.getBlock() instanceof EntityBlock eb) {
                        this.BlockEntity = eb.newBlockEntity(this.blockPos, this.blockState);
                        if (this.BlockEntity != null) {
                            this.BlockEntity.setLevel(this.client.level);
                            if (this.shape.blockEntity != null) {
                                try (final ProblemReporter.ScopedCollector reporter = new ProblemReporter.ScopedCollector(this.BlockEntity.problemPath(), CarpetScriptServer.LOG)) {
                                    this.BlockEntity.loadWithComponents(TagValueInput.create(reporter, this.client.level.registryAccess(), this.shape.blockEntity));
                                }
                            }
                        }
                    }
                }
                if (this.BlockEntity != null) {
                    BlockEntityRenderer<BlockEntity, BlockEntityRenderState> blockEntityRenderer = this.client.getBlockEntityRenderDispatcher().getRenderer(this.BlockEntity);
                    BlockEntityRenderState state = this.client.getBlockEntityRenderDispatcher().tryExtractRenderState(this.BlockEntity, partialTick, null);


                    // levelRenderer;;submitBlockEntities does a weird transpose

                    if (blockEntityRenderer != null && state != null) {
                        // testme partial positions
                        //final Vec3 cameraPos = levelRenderState.cameraRenderState.pos;
                        //final double camX = cameraPos.x();
                        //final double camY = cameraPos.y();
                        //final double camZ = cameraPos.z();
                        //matrices.translate(blockPos.getX() - camX, blockPos.getY() - camY, blockPos.getZ() - camZ);
                        //matrices.mulPose(levelRenderState.cameraRenderState.);


                        blockEntityRenderer.submit(state, matrices, this.client.gameRenderer.getFeatureRenderDispatcher().getSubmitNodeStorage(), levelRenderState.cameraRenderState);
                        //blockEntityRenderer.submit(BlockEntity, partialTick,
                        //        matrices, light, OverlayTexture.NO_OVERLAY, camera1.getPosition(), null, client.gameRenderer.getFeatureRenderDispatcher().getSubmitNodeStorage());

                    }
                }
            } else {
                if (this.shape.item != null) {
                    // draw the item
                    // this seems to not work now

                    final ItemStackRenderState itemState = new ItemStackRenderState();
                    this.client.getItemModelResolver().updateForTopItem(itemState, this.shape.item, ItemDisplayContext.FIXED, this.client.level, null, 0);
                    itemState.submit(matrices, this.client.gameRenderer.getFeatureRenderDispatcher().getSubmitNodeStorage(), light, OverlayTexture.NO_OVERLAY, EntityRenderState.NO_OUTLINE);

                    //client.getItemRenderer().renderStatic(shape.item, transformType, light,
                    //        OverlayTexture.NO_OVERLAY, matrices, immediate, client.level, (int) shape.key(client.level.registryAccess()));
                }
            }
            matrices.popPose();
            immediate.endBatch();
            ////RenderSystem.disableCull();
            ////RenderSystem.disableDepthTest();
            ////RenderSystem.depthMask(false);

        }

        @Override
        public boolean stageDeux() {
            return true;
        }
    }


    public static class RenderedText extends RenderedShape<ShapeDispatcher.DisplayedText> {

        protected RenderedText(Minecraft client, ShapeDispatcher.ExpiringShape shape) {
            super(client, (ShapeDispatcher.DisplayedText) shape);
        }

        @Override
        public void renderLines(PoseStack matrices, double cx, double cy, double cz, float partialTick, LevelRenderState levelRenderState, DrawableGizmoPrimitives primitives) {
            if (this.shape.a == 0.0) {
                return;
            }
            Vec3 v1 = this.shape.relativiseRender(this.client.level, this.shape.pos, partialTick);
            Camera camera1 = this.client.gameRenderer.getMainCamera();
            Font textRenderer = this.client.font;
            if (this.shape.doublesided) {
                //// RenderSystem.disableCull(); TODO culling
            } else {
                //// RenderSystem.enableCull();
            }
            matrices.pushPose();
            matrices.translate(v1.x - cx, v1.y - cy, v1.z - cz);

            rotatePoseStackByShapeDirection(matrices, this.shape.facing, camera1, v1);

            matrices.scale(this.shape.size * 0.0025f, -this.shape.size * 0.0025f, this.shape.size * 0.0025f);
            //RenderSystem.scalef(shape.size* 0.0025f, -shape.size*0.0025f, shape.size*0.0025f);
            if (this.shape.tilt != 0.0f) {
                matrices.mulPose(Axis.ZP.rotationDegrees(this.shape.tilt));
            }
            if (this.shape.lean != 0.0f) {
                matrices.mulPose(Axis.XP.rotationDegrees(this.shape.lean));
            }
            if (this.shape.turn != 0.0f) {
                matrices.mulPose(Axis.YP.rotationDegrees(this.shape.turn));
            }
            matrices.translate(-10 * this.shape.indent, -10 * this.shape.height - 9, (-10 * this.renderEpsilon) - 10 * this.shape.raise);
            //if (visibleThroughWalls) RenderSystem.disableDepthTest();
            matrices.scale(-1, 1, 1);
            //RenderSystem.applyModelViewMatrix(); // passed matrix directly to textRenderer.draw, not AffineTransformation.identity().getMatrix(),

            float text_x = 0;
            if (this.shape.align == 0) {
                text_x = (float) (-textRenderer.width(this.shape.value.getString())) / 2.0F;
            } else if (this.shape.align == 1) {
                text_x = (float) (-textRenderer.width(this.shape.value.getString()));
            }
            try (ByteBufferBuilder bbb = new ByteBufferBuilder(RenderType.TRANSIENT_BUFFER_SIZE)) {
                MultiBufferSource.BufferSource immediate = MultiBufferSource.immediate(bbb);
                // text doesn't appear if backgroud is set
                ///script run draw_shape('label', 100, 'pos', [200, 100, 200], 'text', 'Hewwo World!', 'color', 0xffffffff, 'fill', 0x33333333)
                textRenderer.drawInBatch(this.shape.value, text_x, 0.0F, this.shape.textcolor, false, matrices.last().pose(), immediate, Font.DisplayMode.SEE_THROUGH, this.shape.textbck, 15728880);
                immediate.endBatch();
            }
            matrices.popPose();
            ////RenderSystem.enableCull();
        }

        @Override
        public boolean stageDeux() {
            return true;
        }

        @Override
        public void promoteWith(RenderedShape<?> rshape) {
            super.promoteWith(rshape);
            try {
                this.shape.value = ((ShapeDispatcher.DisplayedText) rshape.shape).value;
            } catch (ClassCastException ignored) {
                CarpetScriptServer.LOG.error("shape {} cannot cast to a Label", rshape.shape.getClass());
            }
        }
    }

    public static class RenderedBox extends RenderedShape<ShapeDispatcher.Box> {

        private RenderedBox(Minecraft client, ShapeDispatcher.ExpiringShape shape) {
            super(client, (ShapeDispatcher.Box) shape);
        }

        @Override
        public void renderLines(PoseStack matrices, double cx, double cy, double cz, float partialTick, LevelRenderState levelRenderState, DrawableGizmoPrimitives primitives) {
            if (this.shape.a == 0.0) {
                return;
            }
            Vec3 v1 = this.shape.relativiseRender(this.client.level, this.shape.from, partialTick);
            Vec3 v2 = this.shape.relativiseRender(this.client.level, this.shape.to, partialTick);
            drawBoxWireGLLines(primitives,
                    (float) (v1.x - this.renderEpsilon), (float) (v1.y - this.renderEpsilon), (float) (v1.z - this.renderEpsilon),
                    (float) (v2.x + this.renderEpsilon), (float) (v2.y + this.renderEpsilon), (float) (v2.z + this.renderEpsilon),
                    v1.x != v2.x, v1.y != v2.y, v1.z != v2.z,
                    this.shape.argb, this.shape.lineWidth
            );
        }

        @Override
        public void renderFaces(Tesselator tesselator, double cx, double cy, double cz, float partialTick, DrawableGizmoPrimitives primitives) {
            if (this.shape.fa == 0.0) {
                return;
            }
            Vec3 v1 = this.shape.relativiseRender(this.client.level, this.shape.from, partialTick);
            Vec3 v2 = this.shape.relativiseRender(this.client.level, this.shape.to, partialTick);
            // consider using built-ins
            //DebugRenderer.drawBox(new Box(v1.x, v1.y, v1.z, v2.x, v2.y, v2.z), 0.5f, 0.5f, 0.5f, 0.5f);//shape.r, shape.g, shape.b, shape.a);
            drawBoxFaces(primitives,
                    (float) (v1.x - this.renderEpsilon), (float) (v1.y - this.renderEpsilon), (float) (v1.z - this.renderEpsilon),
                    (float) (v2.x + this.renderEpsilon), (float) (v2.y + this.renderEpsilon), (float) (v2.z + this.renderEpsilon),
                    v1.x != v2.x, v1.y != v2.y, v1.z != v2.z,
                    this.shape.fargb
            );
        }
    }

    public static class RenderedLine extends RenderedShape<ShapeDispatcher.Line> {
        public RenderedLine(Minecraft client, ShapeDispatcher.ExpiringShape shape) {
            super(client, (ShapeDispatcher.Line) shape);
        }

        @Override
        public void renderLines(PoseStack matrices, double cx, double cy, double cz, float partialTick, LevelRenderState levelRenderState, DrawableGizmoPrimitives primitives) {
            Vec3 v1 = this.shape.relativiseRender(this.client.level, this.shape.from, partialTick);
            Vec3 v2 = this.shape.relativiseRender(this.client.level, this.shape.to, partialTick);
            primitives.addLine(
                    new Vec3((v1.x - this.renderEpsilon), (v1.y - this.renderEpsilon), (v1.z - this.renderEpsilon)),
                    new Vec3((v2.x + this.renderEpsilon), (v2.y + this.renderEpsilon), (v2.z + this.renderEpsilon)),
                    this.shape.argb, this.shape.lineWidth
            );
        }
    }

    public static class RenderedPolyface extends RenderedShape<ShapeDispatcher.Polyface> {
        // mode now can only be 4, 5, or 6
        private static final VertexFormat.Mode[] faceIndices = new VertexFormat.Mode[]{
                Mode.LINES, Mode.LINES, Mode.DEBUG_LINES, Mode.DEBUG_LINE_STRIP, Mode.TRIANGLES, Mode.TRIANGLE_STRIP, Mode.TRIANGLE_FAN, Mode.QUADS};

        private static final RenderType[] renderTypes = new RenderType[]{
                RenderTypes.lines(),
                RenderTypes.lines(),
                RenderTypes.lines(),
                RenderTypes.lines(),
                RenderTypes.debugTriangleFan(), // TODO wrong
                RenderTypes.debugTriangleFan(), // TODO wrong
                RenderTypes.debugTriangleFan(),
                RenderTypes.debugQuads()
        };

        public RenderedPolyface(Minecraft client, ShapeDispatcher.ExpiringShape shape) {
            super(client, (ShapeDispatcher.Polyface) shape);
        }

        @Override
        public void renderFaces(Tesselator tesselator, double cx, double cy, double cz, float partialTick, DrawableGizmoPrimitives primitives) {
            if (this.shape.fa == 0) {
                return;
            }

            if (this.shape.doublesided) {
                ////RenderSystem.disableCull(); // todo culling
            } else {
                ////RenderSystem.enableCull();
            }

            //BufferBuilder builder = tesselator.begin(faceIndices[shape.mode], DefaultVertexFormat.POSITION_COLOR);
            for (int i = 0; i < this.shape.vertexList.size(); i++) {
                Vec3 vec = this.shape.vertexList.get(i);
                if (this.shape.relative.get(i)) {
                    vec = this.shape.relativiseRender(this.client.level, vec, partialTick);
                }
                //builder.addVertex((float) (vec.x() - cx), (float) (vec.y() - cy), (float) (vec.z() - cz)).setColor(shape.fr, shape.fg, shape.fb, shape.fa);
            }
            //drawWithShader(builder.buildOrThrow(), renderTypes[shape.mode]);

            ////RenderSystem.disableCull();
            ////RenderSystem.depthMask(false);
            //RenderSystem.enableDepthTest();


        }

        @Override
        public void renderLines(PoseStack matrices, double cx, double cy,
                                double cz, float partialTick, LevelRenderState levelRenderState, DrawableGizmoPrimitives primitives) {
            if (this.shape.a == 0) {
                return;
            }

            if (this.shape.mode == 6) {
                //BufferBuilder builder = tesselator.begin(VertexFormat.Mode.DEBUG_LINE_STRIP, DefaultVertexFormat.POSITION_COLOR);
                Vec3 vec0 = null;
                for (int i = 0; i < this.shape.vertexList.size(); i++) {
                    Vec3 vec = this.shape.vertexList.get(i);
                    if (this.shape.relative.get(i)) {
                        vec = this.shape.relativiseRender(this.client.level, vec, partialTick);
                    }
                    if (i == 0) {
                        vec0 = vec;
                    }
                    //builder.addVertex((float) (vec.x() - cx), (float) (vec.y() - cy), (float) (vec.z() - cz)).setColor(shape.r, shape.g, shape.b, shape.a);
                }
                //builder.addVertex((float) (vec0.x() - cx), (float) (vec0.y() - cy), (float) (vec0.z() - cz)).setColor(shape.r, shape.g, shape.b, shape.a);
                //drawWithShader(builder.buildOrThrow(), RenderType.debugLineStrip(1));
                if (this.shape.inneredges) {
                    //BufferBuilder builderr = tesselator.begin(Mode.DEBUG_LINE_STRIP, DefaultVertexFormat.POSITION_COLOR);
                    for (int i = 1; i < this.shape.vertexList.size() - 1; i++) {
                        Vec3 vec = this.shape.vertexList.get(i);
                        if (this.shape.relative.get(i)) {
                            vec = this.shape.relativiseRender(this.client.level, vec, partialTick);
                        }
                        //builderr.addVertex((float) (vec0.x() - cx), (float) (vec0.y() - cy), (float) (vec0.z() - cz)).setColor(shape.r, shape.g, shape.b, shape.a);
                        //builderr.addVertex((float) (vec.x() - cx), (float) (vec.y() - cy), (float) (vec.z() - cz)).setColor(shape.r, shape.g, shape.b, shape.a);
                        //builderr.addVertex((float) (vec0.x() - cx), (float) (vec0.y() - cy), (float) (vec0.z() - cz)).setColor(shape.r, shape.g, shape.b, shape.a);
                    }
                    //drawWithShader(builderr.buildOrThrow(), RenderType.debugLineStrip(1));
                }
                return;
            }
            if (this.shape.mode == 5) {
                //BufferBuilder builder = tesselator.begin(VertexFormat.Mode.DEBUG_LINE_STRIP, DefaultVertexFormat.POSITION_COLOR);
                Vec3 vec = this.shape.vertexList.get(1);
                if (this.shape.relative.get(1)) {
                    vec = this.shape.relativiseRender(this.client.level, vec, partialTick);
                }
                //builder.addVertex((float) (vec.x() - cx), (float) (vec.y() - cy), (float) (vec.z() - cz)).setColor(shape.r, shape.g, shape.b, shape.a);
                int i;
                for (i = 0; i < this.shape.vertexList.size(); i += 2) {
                    vec = this.shape.vertexList.get(i);
                    if (this.shape.relative.get(i)) {
                        vec = this.shape.relativiseRender(this.client.level, vec, partialTick);
                    }
                    //builder.addVertex((float) (vec.x() - cx), (float) (vec.y() - cy), (float) (vec.z() - cz)).setColor(shape.r, shape.g, shape.b, shape.a);
                }
                i = this.shape.vertexList.size() - 1;
                for (i -= 1 - i % 2; i > 0; i -= 2) {
                    vec = this.shape.vertexList.get(i);
                    if (this.shape.relative.get(i)) {
                        vec = this.shape.relativiseRender(this.client.level, vec, partialTick);
                    }
                    //builder.addVertex((float) (vec.x() - cx), (float) (vec.y() - cy), (float) (vec.z() - cz)).setColor(shape.r, shape.g, shape.b, shape.a);
                }
                if (this.shape.inneredges) {
                    for (i = 2; i < this.shape.vertexList.size() - 1; i++) {
                        vec = this.shape.vertexList.get(i);
                        if (this.shape.relative.get(i)) {
                            vec = this.shape.relativiseRender(this.client.level, vec, partialTick);
                        }
                        //builder.addVertex((float) (vec.x() - cx), (float) (vec.y() - cy), (float) (vec.z() - cz)).setColor(shape.r, shape.g, shape.b, shape.a);
                    }
                }
                //drawWithShader(builder.buildOrThrow(), RenderType.debugLineStrip(1));
                return;
            }
            if (this.shape.mode == 4) {
                //
                for (int i = 0; i < this.shape.vertexList.size(); i++) {
                    //BufferBuilder builder = tesselator.begin(Mode.DEBUG_LINE_STRIP, DefaultVertexFormat.POSITION_COLOR);
                    Vec3 vecA = this.shape.vertexList.get(i);
                    if (this.shape.relative.get(i)) {
                        vecA = this.shape.relativiseRender(this.client.level, vecA, partialTick);
                    }
                    i++;
                    Vec3 vecB = this.shape.vertexList.get(i);
                    if (this.shape.relative.get(i)) {
                        vecB = this.shape.relativiseRender(this.client.level, vecB, partialTick);
                    }
                    i++;
                    Vec3 vecC = this.shape.vertexList.get(i);
                    if (this.shape.relative.get(i)) {
                        vecC = this.shape.relativiseRender(this.client.level, vecC, partialTick);
                    }
                    //builder.addVertex((float) (vecA.x() - cx), (float) (vecA.y() - cy), (float) (vecA.z() - cz)).setColor(shape.r, shape.g, shape.b, shape.a);
                    //builder.addVertex((float) (vecB.x() - cx), (float) (vecB.y() - cy), (float) (vecB.z() - cz)).setColor(shape.r, shape.g, shape.b, shape.a);

                    //builder.addVertex((float) (vecB.x() - cx), (float) (vecB.y() - cy), (float) (vecB.z() - cz)).setColor(shape.r, shape.g, shape.b, shape.a);
                    //builder.addVertex((float) (vecC.x() - cx), (float) (vecC.y() - cy), (float) (vecC.z() - cz)).setColor(shape.r, shape.g, shape.b, shape.a);

                    //builder.addVertex((float) (vecC.x() - cx), (float) (vecC.y() - cy), (float) (vecC.z() - cz)).setColor(shape.r, shape.g, shape.b, shape.a);
                    //builder.addVertex((float) (vecA.x() - cx), (float) (vecA.y() - cy), (float) (vecA.z() - cz)).setColor(shape.r, shape.g, shape.b, shape.a);

                    //drawWithShader(builder.buildOrThrow(), RenderType.debugLineStrip(1));
                }
                //drawWithShader(builder.buildOrThrow(), RenderType.debugLineStrip(1));
            }
        }
    }

    public static class RenderedSphere extends RenderedShape<ShapeDispatcher.Sphere> {
        public RenderedSphere(Minecraft client, ShapeDispatcher.ExpiringShape shape) {
            super(client, (ShapeDispatcher.Sphere) shape);
        }

        @Override
        public void renderLines(PoseStack matrices, double cx, double cy, double cz, float partialTick, LevelRenderState levelRenderState, DrawableGizmoPrimitives primitives) {
            if (this.shape.a == 0.0) {
                return;
            }
            Vec3 vc = this.shape.relativiseRender(this.client.level, this.shape.center, partialTick);
            drawSphereWireframe(primitives,
                    (float) (vc.x), (float) (vc.y), (float) (vc.z),
                    (float) (this.shape.radius + this.renderEpsilon), this.shape.subdivisions,
                    this.shape.argb, this.shape.lineWidth);
        }

        @Override
        public void renderFaces(Tesselator tesselator, double cx, double cy, double cz, float partialTick, DrawableGizmoPrimitives primitives) {
            if (this.shape.fa == 0.0) {
                return;
            }
            Vec3 vc = this.shape.relativiseRender(this.client.level, this.shape.center, partialTick);
            drawSphereFaces(primitives,
                    (float) (vc.x), (float) (vc.y), (float) (vc.z),
                    (float) (this.shape.radius + this.renderEpsilon), this.shape.subdivisions,
                    this.shape.fargb);
        }
    }

    public static class RenderedCylinder extends RenderedShape<ShapeDispatcher.Cylinder> {
        public RenderedCylinder(Minecraft client, ShapeDispatcher.ExpiringShape shape) {
            super(client, (ShapeDispatcher.Cylinder) shape);
        }

        @Override
        public void renderLines(PoseStack matrices, double cx, double cy, double cz, float partialTick, LevelRenderState levelRenderState, DrawableGizmoPrimitives primitives) {
            if (this.shape.a == 0.0) {
                return;
            }
            Vec3 vc = this.shape.relativiseRender(this.client.level, this.shape.center, partialTick);
            double dir = Mth.sign(this.shape.height);
            drawCylinderWireframe(primitives,
                    (float) (vc.x - dir * this.renderEpsilon), (float) (vc.y - dir * this.renderEpsilon), (float) (vc.z - dir * this.renderEpsilon),
                    (float) (this.shape.radius + this.renderEpsilon), (float) (this.shape.height + 2 * dir * this.renderEpsilon), this.shape.axis,
                    this.shape.subdivisions, this.shape.height == 0,
                    this.shape.argb, this.shape.lineWidth);

        }

        @Override
        public void renderFaces(Tesselator tesselator, double cx, double cy, double cz, float partialTick, DrawableGizmoPrimitives primitives) {
            if (this.shape.fa == 0.0) {
                return;
            }
            Vec3 vc = this.shape.relativiseRender(this.client.level, this.shape.center, partialTick);
            double dir = Mth.sign(this.shape.height);
            drawCylinderFaces(primitives,
                    (float) (vc.x - dir * this.renderEpsilon), (float) (vc.y - dir * this.renderEpsilon), (float) (vc.z - dir * this.renderEpsilon),
                    (float) (this.shape.radius + this.renderEpsilon), (float) (this.shape.height + 2 * dir * this.renderEpsilon), this.shape.axis,
                    this.shape.subdivisions, this.shape.radius == 0,
                    this.shape.fargb);
        }
    }

    // some raw shit

    public static void drawBoxWireGLLines(
            DrawableGizmoPrimitives primitives,
            float x1, float y1, float z1,
            float x2, float y2, float z2,
            boolean xthick, boolean ythick, boolean zthick,
            int color, float width) {
        if (xthick) {
            primitives.addLine(new Vec3(x1, y1, z1), new Vec3(x2, y1, z1), color, width);
            primitives.addLine(new Vec3(x2, y2, z1), new Vec3(x1, y2, z1), color, width);
            primitives.addLine(new Vec3(x1, y1, z2), new Vec3(x2, y1, z2), color, width);
            primitives.addLine(new Vec3(x1, y2, z2), new Vec3(x2, y2, z2), color, width);
        }
        if (ythick) {
            primitives.addLine(new Vec3(x1, y1, z1), new Vec3(x1, y2, z1), color, width);
            primitives.addLine(new Vec3(x2, y1, z1), new Vec3(x2, y2, z1), color, width);
            primitives.addLine(new Vec3(x1, y2, z2), new Vec3(x1, y1, z2), color, width);
            primitives.addLine(new Vec3(x2, y1, z2), new Vec3(x2, y2, z2), color, width);
        }
        if (zthick) {
            primitives.addLine(new Vec3(x1, y1, z1), new Vec3(x1, y1, z2), color, width);
            primitives.addLine(new Vec3(x1, y2, z1), new Vec3(x1, y2, z2), color, width);
            primitives.addLine(new Vec3(x2, y1, z2), new Vec3(x2, y1, z1), color, width);
            primitives.addLine(new Vec3(x2, y2, z1), new Vec3(x2, y2, z2), color, width);
        }
    }

    public static void drawBoxFaces(
            DrawableGizmoPrimitives primitives,
            float x1, float y1, float z1,
            float x2, float y2, float z2,
            boolean xthick, boolean ythick, boolean zthick,
            int argb) {
        Vec3 v111 = new Vec3(x1, y1, z1);
        Vec3 v211 = new Vec3(x2, y1, z1);
        Vec3 v221 = new Vec3(x2, y2, z1);
        Vec3 v121 = new Vec3(x1, y2, z1);
        Vec3 v112 = new Vec3(x1, y1, z2);
        Vec3 v122 = new Vec3(x1, y2, z2);
        Vec3 v222 = new Vec3(x2, y2, z2);
        Vec3 v212 = new Vec3(x2, y1, z2);
        if (xthick && ythick) {
            primitives.addQuad(v111, v211, v221, v121, argb);
            primitives.addQuad(v111, v121, v221, v211, argb);
            if (zthick) {
                primitives.addQuad(v112, v122, v222, v212, argb);
                primitives.addQuad(v112, v212, v222, v122, argb);
            }
        }

        if (zthick && ythick) {
            primitives.addQuad(v111, v121, v122, v112, argb);
            primitives.addQuad(v111, v112, v122, v121, argb);

            if (xthick) {
                primitives.addQuad(v211, v212, v222, v221, argb);
                primitives.addQuad(v211, v221, v222, v212, argb);
            }
        }

        // now at least drawing one
        if (zthick && xthick) {
            primitives.addQuad(v111, v211, v212, v112, argb);
            primitives.addQuad(v111, v112, v212, v211, argb);
            if (ythick) {
                primitives.addQuad(v121, v122, v222, v221, argb);
                primitives.addQuad(v121, v221, v222, v122, argb);
            }
        }
    }

    public static void drawCylinderWireframe(DrawableGizmoPrimitives primitives,
                                             float cx, float cy, float cz,
                                             float r, float h, Direction.Axis axis, int subd, boolean isFlat,
                                             int argb, float width) {
        float step = (float) Math.PI / (subd / 2);
        int num_steps180 = (int) (Math.PI / step) + 1;
        int num_steps360 = (int) (2 * Math.PI / step);
        int hsteps = 1;
        float hstep = 1.0f;
        if (!isFlat) {
            hsteps = (int) Math.ceil(Mth.abs(h) / (step * r)) + 1;
            hstep = h / (hsteps - 1);
        }// draw base

        if (axis == Direction.Axis.Y) {
            for (int dh = 0; dh < hsteps; dh++) {
                float hh = dh * hstep;
                Vec3 from = null;
                for (int i = 0; i <= num_steps360 + 1; i++) {
                    float theta = step * i;
                    float x = r * Mth.cos(theta);
                    float y = hh;
                    float z = r * Mth.sin(theta);
                    Vec3 to = new Vec3(x + cx, y + cy, z + cz);
                    if (from != null) {
                        primitives.addLine(from, to, argb, width);
                    }
                    from = to;
                }
            }

            if (!isFlat) {
                for (int i = 0; i <= num_steps180; i++) {
                    float theta = step * i;
                    float x = r * Mth.cos(theta);

                    float z = r * Mth.sin(theta);

                    primitives.addLine(new Vec3(cx - x, cy + 0, cz + z), new Vec3(cx + x, cy + 0, cz - z), argb, width);
                    primitives.addLine(new Vec3(cx + x, cy + 0, cz - z), new Vec3(cx + x, cy + h, cz - z), argb, width);
                    primitives.addLine(new Vec3(cx + x, cy + h, cz - z), new Vec3(cx - x, cy + h, cz + z), argb, width);
                    primitives.addLine(new Vec3(cx - x, cy + h, cz + z), new Vec3(cx - x, cy + 0, cz + z), argb, width);

                }
            }
            /* else
            {
                BufferBuilder builder = tesselator.begin(VertexFormat.Mode.DEBUG_LINES, DefaultVertexFormat.POSITION_COLOR);
                for (int i = 0; i <= num_steps180; i++)
                {
                    float theta = step * i;
                    float x = r * Mth.cos(theta);
                    float z = r * Mth.sin(theta);
                    builder.addVertex(cx - x, cy, cz + z).setColor(red, grn, blu, alpha);
                    builder.addVertex(cx + x, cy, cz - z).setColor(red, grn, blu, alpha);
                }
                drawWithShader(builder.buildOrThrow(), RenderType.debugLineStrip(1));
            }*/

        } else if (axis == Direction.Axis.X) {
            for (int dh = 0; dh < hsteps; dh++) {
                float hh = dh * hstep;
                Vec3 from = null;
                for (int i = 0; i <= num_steps360; i++) {
                    float theta = step * i;
                    float z = r * Mth.cos(theta);
                    float x = hh;
                    float y = r * Mth.sin(theta);
                    Vec3 to = new Vec3(x + cx, y + cy, z + cz);
                    if (from != null) {
                        primitives.addLine(from, to, argb, width);
                    }
                    from = to;
                }
            }

            if (!isFlat) {
                for (int i = 0; i <= num_steps180; i++) {
                    float theta = step * i;
                    float y = r * Mth.cos(theta);

                    float z = r * Mth.sin(theta);

                    primitives.addLine(new Vec3(cx + 0, cy - y, cz + z), new Vec3(cx + 0, cy + y, cz - z), argb, width);
                    primitives.addLine(new Vec3(cx + 0, cy + y, cz - z), new Vec3(cx + h, cy + y, cz - z), argb, width);
                    primitives.addLine(new Vec3(cx + h, cy + y, cz - z), new Vec3(cx + h, cy - y, cz + z), argb, width);
                    primitives.addLine(new Vec3(cx + h, cy - y, cz + z), new Vec3(cx + 0, cy - y, cz + z), argb, width);

                }
            }
            /*else
            {
                BufferBuilder builder = tesselator.begin(Mode.DEBUG_LINE_STRIP, DefaultVertexFormat.POSITION_COLOR);
                for (int i = 0; i <= num_steps360+1; i++)
                {
                    float theta = step * i;
                    float y = r * Mth.cos(theta);
                    float z = r * Mth.sin(theta);
                    builder.addVertex(cx, cy + y, cz + z).setColor(red, grn, blu, alpha);
                    //builder.addVertex(cx, cy + y, cz - z).setColor(red, grn, blu, alpha);
                }
                drawWithShader(builder.buildOrThrow(), RenderType.debugLineStrip(1));
            }*/
        } else if (axis == Direction.Axis.Z) {
            for (int dh = 0; dh < hsteps; dh++) {
                float hh = dh * hstep;
                Vec3 from = null;
                for (int i = 0; i <= num_steps360; i++) {
                    float theta = step * i;
                    float y = r * Mth.cos(theta);
                    float z = hh;
                    float x = r * Mth.sin(theta);
                    Vec3 to = new Vec3(x + cx, y + cy, z + cz);
                    if (from != null) {
                        primitives.addLine(from, to, argb, width);
                    }
                    from = to;
                }
            }
            if (!isFlat) {
                for (int i = 0; i <= num_steps180; i++) {
                    float theta = step * i;
                    float x = r * Mth.cos(theta);

                    float y = r * Mth.sin(theta);

                    primitives.addLine(new Vec3(cx + x, cy - y, cz + 0), new Vec3(cx - x, cy + y, cz + 0), argb, width);
                    primitives.addLine(new Vec3(cx - x, cy + y, cz + 0), new Vec3(cx - x, cy + y, cz + h), argb, width);
                    primitives.addLine(new Vec3(cx - x, cy + y, cz + h), new Vec3(cx + x, cy - y, cz + h), argb, width);
                    primitives.addLine(new Vec3(cx + x, cy - y, cz + h), new Vec3(cx + x, cy - y, cz + 0), argb, width);
                }
            }
            /*else
            {
                BufferBuilder builder = tesselator.begin(VertexFormat.Mode.DEBUG_LINES, DefaultVertexFormat.POSITION_COLOR);
                for (int i = 0; i <= num_steps180; i++)
                {
                    float theta = step * i;
                    float x = r * Mth.cos(theta);
                    float y = r * Mth.sin(theta);
                    builder.addVertex(cx + x, cy - y, cz).setColor(red, grn, blu, alpha);
                    builder.addVertex(cx - x, cy + y, cz).setColor(red, grn, blu, alpha);
                }
                drawWithShader(builder.buildOrThrow(), RenderType.debugLineStrip(1));
            }*/
        }
    }

    public static void drawCylinderFaces(DrawableGizmoPrimitives primitives,
                                         float cx, float cy, float cz,
                                         float r, float h, Direction.Axis axis, int subd, boolean isFlat,
                                         int argb) {
        float step = (float) Math.PI / (subd / 2);
        //final int num_steps180 = (int) (Math.PI / step) + 1;
        int num_steps360 = (int) (2 * Math.PI / step) + 1;

        if (axis == Direction.Axis.Y) {
            {
                final Vec3[] points = new Vec3[num_steps360 + 2];
                points[0] = new Vec3(cx, cy, cz);
                for (int i = 0; i <= num_steps360; i++) {
                    float theta = step * i;
                    float x = r * Mth.cos(theta);
                    float z = r * Mth.sin(theta);
                    points[i + 1] = new Vec3(x + cx, cy, z + cz);
                }
                // for some reason triangle fans are double sided
                primitives.addTriangleFan(points, argb);
            }

            if (!isFlat) {
                final Vec3[] points = new Vec3[num_steps360 + 2];
                points[0] = new Vec3(cx, cy + h, cz);
                for (int i = 0; i <= num_steps360; i++) {
                    float theta = step * i;
                    float x = r * Mth.cos(theta);
                    float z = r * Mth.sin(theta);
                    points[i + 1] = new Vec3(x + cx, cy + h, z + cz);
                }
                // for some reason triangle fans are double sided
                primitives.addTriangleFan(points, argb);

                float xp = r * 1;
                float zp = r * 0;
                Vec3 previousBottom = new Vec3(cx + xp, cy + 0, cz + zp);
                Vec3 previousTop = new Vec3(cx + xp, cy + h, cz + zp);
                for (int i = 1; i <= num_steps360; i++) {
                    float theta = step * i;
                    float x = r * Mth.cos(theta);
                    float z = r * Mth.sin(theta);

                    Vec3 nextTop = new Vec3(cx + x, cy + h, cz + z);
                    Vec3 nextBottom = new Vec3(cx + x, cy + 0, cz + z);
                    primitives.addQuad(previousBottom, previousTop, nextTop, nextBottom, argb);
                    primitives.addQuad(previousBottom, nextBottom, nextTop, previousTop, argb);
                    previousTop = nextTop;
                    previousBottom = nextBottom;
                }
            }

        } else if (axis == Direction.Axis.X) {
            {
                Vec3[] points = new Vec3[num_steps360 + 2];
                points[0] = new Vec3(cx, cy, cz);
                for (int i = 0; i <= num_steps360; i++) {
                    float theta = step * i;
                    float y = r * Mth.cos(theta);
                    float z = r * Mth.sin(theta);
                    points[i + 1] = new Vec3(cx, cy + y, cz + z);

                }
                primitives.addTriangleFan(points, argb);
            }

            if (!isFlat) {
                Vec3[] points = new Vec3[num_steps360 + 2];
                points[0] = new Vec3(cx + h, cy, cz);
                for (int i = 0; i <= num_steps360; i++) {
                    float theta = step * i;
                    float y = r * Mth.cos(theta);
                    float z = r * Mth.sin(theta);
                    points[i + 1] = new Vec3(cx, cy + y, cz + z);
                }
                primitives.addTriangleFan(points, argb);

                float yp = r * 1;
                float zp = r * 0;
                Vec3 previousBottom = new Vec3(cx + 0, cy + yp, cz + zp);
                Vec3 previousTop = new Vec3(cx + h, cy + yp, cz + zp);
                for (int i = 1; i <= num_steps360; i++) {
                    float theta = step * i;
                    float y = r * Mth.cos(theta);
                    float z = r * Mth.sin(theta);

                    Vec3 nextTop = new Vec3(cx + h, cy + y, cz + z);
                    Vec3 nextBottom = new Vec3(cx + 0, cy + y, cz + z);
                    primitives.addQuad(previousBottom, previousTop, nextTop, nextBottom, argb);
                    primitives.addQuad(previousBottom, nextBottom, nextTop, previousTop, argb);
                    previousTop = nextTop;
                    previousBottom = nextBottom;
                }
            }
        } else if (axis == Direction.Axis.Z) {
            {
                Vec3[] points = new Vec3[num_steps360 + 2];
                points[0] = new Vec3(cx, cy, cz);
                for (int i = 0; i <= num_steps360; i++) {
                    float theta = step * i;
                    float x = r * Mth.cos(theta);
                    float y = r * Mth.sin(theta);
                    points[i + 1] = new Vec3(x + cx, cy + y, cz);
                }
                primitives.addTriangleFan(points, argb);
            }
            if (!isFlat) {
                Vec3[] points = new Vec3[num_steps360 + 2];
                points[0] = new Vec3(cx, cy, cz + h);
                for (int i = 0; i <= num_steps360; i++) {
                    float theta = step * i;
                    float x = r * Mth.cos(theta);
                    float y = r * Mth.sin(theta);
                    points[i + 1] = new Vec3(x + cx, cy + y, cz + h);
                }
                primitives.addTriangleFan(points, argb);

                float xp = r;
                float yp = 0;
                Vec3 previousBottom = new Vec3(cx + xp, cy + yp, cz + 0);
                Vec3 previousTop = new Vec3(cx + xp, cy + yp, cz + h);
                for (int i = 1; i <= num_steps360; i++) {
                    float theta = step * i;
                    float x = r * Mth.cos(theta);
                    float y = r * Mth.sin(theta);

                    Vec3 nextTop = new Vec3(cx + x, cy + y, cz + h);
                    Vec3 nextBottom = new Vec3(cx + x, cy + y, cz + 0);
                    primitives.addQuad(previousBottom, previousTop, nextTop, nextBottom, argb);
                    primitives.addQuad(previousBottom, nextBottom, nextTop, previousTop, argb);
                    previousTop = nextTop;
                    previousBottom = nextBottom;
                }
            }
        }
    }

    private static int shuffleColor(int argb) {
        int a = 0xff000000 & argb;
        argb = (new Random(argb)).nextInt();
        argb = (a) | (0x00ffffff & argb);
        return argb;
    }

    public static void drawSphereWireframe(DrawableGizmoPrimitives primitives,
                                           float cx, float cy, float cz,
                                           float r, int subd,
                                           int argb, float width) {
        float step = (float) Math.PI / (subd / 2);
        int num_steps180 = (int) (Math.PI / step) + 1;
        int num_steps360 = (int) (2 * Math.PI / step) + 1;
        for (int i = 0; i <= num_steps360; i++) {
            Vec3 from = null;
            float theta = step * i;
            for (int j = 0; j <= num_steps180; j++) {
                float phi = step * j;
                float x = r * Mth.sin(phi) * Mth.cos(theta);
                float z = r * Mth.sin(phi) * Mth.sin(theta);
                float y = r * Mth.cos(phi);
                Vec3 to = new Vec3(x + cx, y + cy, z + cz);
                if (from != null) {
                    primitives.addLine(from, to, argb, width);
                }
                from = to;
            }
        }
        for (int j = 0; j <= num_steps180; j++) {
            Vec3 from = null;
            float phi = step * j;

            for (int i = 0; i <= num_steps360; i++) {
                float theta = step * i;
                float x = r * Mth.sin(phi) * Mth.cos(theta);
                float z = r * Mth.sin(phi) * Mth.sin(theta);
                float y = r * Mth.cos(phi);
                Vec3 to = new Vec3(x + cx, y + cy, z + cz);
                if (from != null) {
                    primitives.addLine(from, to, argb, width);
                }
                from = to;
            }
        }

    }

    public static void drawSphereFaces(DrawableGizmoPrimitives primitives,
                                       float cx, float cy, float cz,
                                       float r, int subd,
                                       int argb) {

        float step = (float) Math.PI / (subd / 2);
        int num_steps180 = (int) (Math.PI / step) + 1;
        int num_steps360 = (int) (2 * Math.PI / step);
        for (int i = 0; i <= num_steps360; i++) {
            float theta = i * step;
            float thetaprime = theta + step;
            float xb = 0;
            float zb = 0;
            float xbp = 0;
            float zbp = 0;
            float yp = r;
            for (int j = 0; j <= num_steps180; j++) {
                float phi = j * step;
                float x = r * Mth.sin(phi) * Mth.cos(theta);
                float z = r * Mth.sin(phi) * Mth.sin(theta);
                float y = r * Mth.cos(phi);
                float xp = r * Mth.sin(phi) * Mth.cos(thetaprime);
                float zp = r * Mth.sin(phi) * Mth.sin(thetaprime);

                Vec3 v1 = new Vec3(xb + cx, yp + cy, zb + cz);
                Vec3 v2 = new Vec3(xbp + cx, yp + cy, zbp + cz);
                Vec3 v3 = new Vec3(xp + cx, y + cy, zp + cz);
                Vec3 v4 = new Vec3(x + cx, y + cy, z + cz);

                primitives.addQuad(v1, v2, v3, v4, argb);
                primitives.addQuad(v1, v4, v3, v2, argb);

                xb = x;
                zb = z;
                xbp = xp;
                zbp = zp;
                yp = y;
            }
        }
    }
}
