package dev.kizuna.inventoryui.client.scene;

import com.mojang.blaze3d.platform.Lighting;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.QuadInstance;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import dev.kizuna.inventoryui.scene.SceneDocument.Box;
import dev.kizuna.inventoryui.scene.SceneDocument.Point;
import dev.kizuna.inventoryui.scene.SceneDocument.Tone;
import dev.kizuna.inventoryui.scene.SceneFrame;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.render.pip.PictureInPictureRenderer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.block.BlockModelRenderState;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.gui.pip.PictureInPictureRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.BlockPos;
import net.minecraft.data.AtlasIds;
import net.minecraft.resources.Identifier;
import net.minecraft.util.ARGB;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix3x2fc;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * 示范场景的画中画渲染器：在独立纹理里按机位把方块、液面、高亮框、飞着的物品、粒子和实体都提交一遍，
 * 再由 GUI 渲染器把纹理贴回界面。
 *
 * <p>同一帧里所有示范画面共用这一张纹理，所以一帧只能画一个示范画面。</p>
 */
public final class SceneRenderer extends PictureInPictureRenderer<SceneRenderer.State> {
    private static final int VERTICES = 4;
    private static final int FULL_BRIGHT = LightCoordsUtil.FULL_BRIGHT;
    private static final float CELL_CENTER = 0.5f;
    /** 飞着的物品按掉在地上的样子画，再放大到看得清。 */
    private static final float ITEM_SWAY_DEGREES = 25;
    private static final int LIQUID_ALPHA = 0xD0;
    /** 高亮框比格子大出一圈，免得和方块表面重在一起闪。 */
    private static final float MARK_INFLATE = 0.02f;
    private static final float MARK_EDGE = 0.045f;
    private static final int MARK_FILL_ALPHA = 0x48;
    private static final int MARK_EDGE_ALPHA = 0xF0;
    private static final int PLACE_COLOR = 0x4FE0C0;
    private static final int WRONG_COLOR = 0xFF4A4A;
    private static final int NOTE_COLOR = 0xFFD75A;
    private static final Identifier WATER_SPRITE = Identifier.withDefaultNamespace("block/water_still");

    @Override
    public Class<State> getRenderStateClass() {
        return State.class;
    }

    @Override
    protected void renderToTexture(State state, PoseStack matrices, SubmitNodeCollector collector) {
        // 基础矩阵已把原点移到纹理中心、按界面缩放放大并翻转 Z。这里翻回 Z、把 Y 翻成向上，再转到机位、
        // 把镜头对准的点挪到原点；之后各处都用场景坐标。深度按需要压扁，放大以后也不超出正交投影的范围。
        Minecraft.getInstance().gameRenderer.lighting().setupFor(Lighting.Entry.ITEMS_3D);
        Shot shot = state.shot();
        matrices.scale(1f, -1f, -shot.depthScale());
        matrices.mulPose(Axis.XP.rotationDegrees(shot.pitch()));
        matrices.mulPose(Axis.YP.rotationDegrees(shot.yaw()));
        Vec3 focus = shot.focus();
        matrices.translate(-focus.x, -focus.y, -focus.z);
        blocks(shot.mesh().solid(), RenderTypes.solidMovingBlock(), matrices, collector);
        blocks(shot.mesh().cutout(), RenderTypes.cutoutMovingBlock(), matrices, collector);
        for (Shot.SpecialBlock special : shot.specials()) {
            BlockPos at = special.at();
            matrices.pushPose();
            matrices.translate(at.getX(), at.getY(), at.getZ());
            special.model().submit(matrices, collector, FULL_BRIGHT, OverlayTexture.NO_OVERLAY, 0 /* outlineColor */);
            matrices.popPose();
        }
        for (Shot.StandIn standIn : shot.standIns()) {
            // 物品模型以格子中心为原点，先挪到这一格的中心，再绕竖轴转到方块的朝向。
            BlockPos at = standIn.at();
            matrices.pushPose();
            matrices.translate(at.getX() + CELL_CENTER, at.getY() + CELL_CENTER, at.getZ() + CELL_CENTER);
            matrices.mulPose(Axis.YP.rotationDegrees(standIn.yaw()));
            standIn.model().submit(matrices, collector, FULL_BRIGHT, OverlayTexture.NO_OVERLAY, 0 /* outlineColor */);
            matrices.popPose();
        }
        actors(shot, matrices, collector);
        items(shot, matrices, collector);
        blocks(shot.mesh().translucent(), RenderTypes.translucentMovingBlock(), matrices, collector);
        liquids(shot.frame().liquids(), matrices, collector);
        SceneParticles.submit(shot, matrices, collector);
        marks(shot.marks(), matrices, collector);
    }

    private static void blocks(List<SceneStage.Quad> quads, RenderType type, PoseStack matrices,
                               SubmitNodeCollector collector) {
        if (quads.isEmpty()) {
            return;
        }
        collector.submitCustomGeometry(matrices, type, (pose, consumer) -> {
            // 每个四边形带着自己那一格的位置；颜色和光照是排版时抄下来的。
            QuadInstance instance = new QuadInstance();
            instance.setOverlayCoords(OverlayTexture.NO_OVERLAY);
            PoseStack.Pose local = new PoseStack.Pose();
            for (SceneStage.Quad quad : quads) {
                for (int vertex = 0; vertex < VERTICES; vertex++) {
                    instance.setColor(vertex, quad.colors()[vertex]);
                    instance.setLightCoords(vertex, quad.lights()[vertex]);
                }
                BlockPos at = quad.at();
                local.set(pose);
                local.translate(at.getX(), at.getY(), at.getZ());
                consumer.putBakedQuad(local, quad.geometry(), instance);
            }
        });
    }

    private static void actors(Shot shot, PoseStack matrices, SubmitNodeCollector collector) {
        // 实体渲染器自己知道怎么从脚底往上画；这里只把它挪到场景里的位置。相机朝向给名牌一类朝向镜头的东西用。
        var dispatcher = Minecraft.getInstance().getEntityRenderDispatcher();
        CameraRenderState camera = new CameraRenderState();
        camera.orientation = shot.rotation().conjugate(new Quaternionf());
        for (SceneActors.Drawn actor : shot.actors()) {
            Point at = actor.at();
            matrices.pushPose();
            matrices.translate(at.x(), at.y(), at.z());
            dispatcher.submit(actor.state(), camera, 0, 0, 0, matrices, collector);
            matrices.popPose();
        }
    }

    private static void items(Shot shot, PoseStack matrices, SubmitNodeCollector collector) {
        Quaternionf facing = shot.rotation().conjugate(new Quaternionf());
        for (Shot.FlyingItem item : shot.items()) {
            Point at = item.at();
            matrices.pushPose();
            matrices.translate(at.x(), at.y(), at.z());
            // 物品用背包图标的样子，正面一直朝着镜头，只左右轻轻摆；绕竖轴整圈转的话，平面物品转到侧面就成了一条线。
            matrices.mulPose(facing);
            double swing = Math.sin(item.sway() * Math.PI * 2) * ITEM_SWAY_DEGREES;
            matrices.mulPose(Axis.YP.rotationDegrees((float) swing));
            float size = (float) item.size();
            matrices.scale(size, size, size);
            item.model().submit(matrices, collector, FULL_BRIGHT, OverlayTexture.NO_OVERLAY, 0 /* outlineColor */);
            matrices.popPose();
        }
    }

    private static void liquids(List<SceneFrame.Surface> liquids, PoseStack matrices, SubmitNodeCollector collector) {
        if (liquids.isEmpty()) {
            return;
        }
        TextureAtlas atlas = Minecraft.getInstance().getAtlasManager().getAtlasOrThrow(AtlasIds.BLOCKS);
        TextureAtlasSprite sprite = atlas.getSprite(WATER_SPRITE);
        collector.submitCustomGeometry(matrices, RenderTypes.translucentMovingBlock(), (pose, consumer) -> {
            // 液面是一层朝上的水面贴图，一格一张，最外一圈按 inset 往里裁；高度为零时锅还是空的，不画。
            for (SceneFrame.Surface liquid : liquids) {
                if (liquid.level() <= 0) {
                    continue;
                }
                Box area = liquid.area();
                float inset = (float) liquid.inset();
                float y = (float) (area.min().y() + liquid.level());
                int color = ARGB.color(LIQUID_ALPHA, liquid.color());
                for (int x = area.min().x(); x <= area.max().x(); x++) {
                    for (int z = area.min().z(); z <= area.max().z(); z++) {
                        float x0 = x == area.min().x() ? x + inset : x;
                        float x1 = x == area.max().x() ? x + 1 - inset : x + 1;
                        float z0 = z == area.min().z() ? z + inset : z;
                        float z1 = z == area.max().z() ? z + 1 - inset : z + 1;
                        float u0 = Mth.lerp(x0 - x, sprite.getU0(), sprite.getU1());
                        float u1 = Mth.lerp(x1 - x, sprite.getU0(), sprite.getU1());
                        float v0 = Mth.lerp(z0 - z, sprite.getV0(), sprite.getV1());
                        float v1 = Mth.lerp(z1 - z, sprite.getV0(), sprite.getV1());
                        vertex(consumer, pose, x0, y, z0, u0, v0, color);
                        vertex(consumer, pose, x0, y, z1, u0, v1, color);
                        vertex(consumer, pose, x1, y, z1, u1, v1, color);
                        vertex(consumer, pose, x1, y, z0, u1, v0, color);
                    }
                }
            }
        });
    }

    private static void vertex(VertexConsumer consumer, PoseStack.Pose pose, float x, float y, float z, float u,
                               float v, int color) {
        consumer.addVertex(pose, x, y, z)
                .setColor(color)
                .setUv(u, v)
                .setOverlay(OverlayTexture.NO_OVERLAY)
                .setLight(FULL_BRIGHT)
                .setNormal(pose, 0, 1, 0);
    }

    private static void marks(List<SceneFrame.Mark> marks, PoseStack matrices, SubmitNodeCollector collector) {
        if (marks.isEmpty()) {
            return;
        }
        collector.submitCustomGeometry(matrices, RenderTypes.debugQuads(), (pose, consumer) -> {
            // 每个框画一层半透明的面，再用细长方体描出十二条棱；刚出现时由淡到浓。
            for (SceneFrame.Mark mark : marks) {
                Box box = mark.box();
                float x0 = box.min().x() - MARK_INFLATE;
                float y0 = box.min().y() - MARK_INFLATE;
                float z0 = box.min().z() - MARK_INFLATE;
                float x1 = box.max().x() + 1 + MARK_INFLATE;
                float y1 = box.max().y() + 1 + MARK_INFLATE;
                float z1 = box.max().z() + 1 + MARK_INFLATE;
                int rgb = color(mark.tone());
                float pulse = (float) mark.pulse();
                cuboid(consumer, pose, x0, y0, z0, x1, y1, z1, ARGB.color(Math.round(MARK_FILL_ALPHA * pulse), rgb));
                int edge = ARGB.color(Math.round(MARK_EDGE_ALPHA * pulse), rgb);
                for (float y : new float[] {y0, y1 - MARK_EDGE}) {
                    cuboid(consumer, pose, x0, y, z0, x1, y + MARK_EDGE, z0 + MARK_EDGE, edge);
                    cuboid(consumer, pose, x0, y, z1 - MARK_EDGE, x1, y + MARK_EDGE, z1, edge);
                    cuboid(consumer, pose, x0, y, z0, x0 + MARK_EDGE, y + MARK_EDGE, z1, edge);
                    cuboid(consumer, pose, x1 - MARK_EDGE, y, z0, x1, y + MARK_EDGE, z1, edge);
                }
                for (float x : new float[] {x0, x1 - MARK_EDGE}) {
                    cuboid(consumer, pose, x, y0, z0, x + MARK_EDGE, y1, z0 + MARK_EDGE, edge);
                    cuboid(consumer, pose, x, y0, z1 - MARK_EDGE, x + MARK_EDGE, y1, z1, edge);
                }
            }
        });
    }

    private static int color(Tone tone) {
        return switch (tone) {
            case PLACE -> PLACE_COLOR;
            case WRONG -> WRONG_COLOR;
            case NOTE -> NOTE_COLOR;
        };
    }

    private static void cuboid(VertexConsumer consumer, PoseStack.Pose pose, float x0, float y0, float z0,
                               float x1, float y1, float z1, int color) {
        // 六个面，各面都朝外。
        quad(consumer, pose, color, x0, y0, z0, x1, y0, z0, x1, y0, z1, x0, y0, z1);
        quad(consumer, pose, color, x0, y1, z0, x0, y1, z1, x1, y1, z1, x1, y1, z0);
        quad(consumer, pose, color, x0, y0, z0, x0, y1, z0, x1, y1, z0, x1, y0, z0);
        quad(consumer, pose, color, x0, y0, z1, x1, y0, z1, x1, y1, z1, x0, y1, z1);
        quad(consumer, pose, color, x0, y0, z0, x0, y0, z1, x0, y1, z1, x0, y1, z0);
        quad(consumer, pose, color, x1, y0, z0, x1, y1, z0, x1, y1, z1, x1, y0, z1);
    }

    private static void quad(VertexConsumer consumer, PoseStack.Pose pose, int color, float ax, float ay, float az,
                             float bx, float by, float bz, float cx, float cy, float cz, float dx, float dy,
                             float dz) {
        consumer.addVertex(pose, ax, ay, az).setColor(color);
        consumer.addVertex(pose, bx, by, bz).setColor(color);
        consumer.addVertex(pose, cx, cy, cz).setColor(color);
        consumer.addVertex(pose, dx, dy, dz).setColor(color);
    }

    @Override
    protected float getTranslateY(int height, int guiScale) {
        // 缺省原点在纹理底边；场景绕画面中心转。
        return height / 2f;
    }

    @Override
    protected String getTextureLabel() {
        return "kizuna_inventory_ui scene demo";
    }

    /**
     * 一帧画面要用的全部东西，在界面取状态的阶段就准备好，渲染阶段只提交。
     *
     * @param standIns 方块模型没有面、也没有特殊展示模型的格子，拿各自的物品模型顶替
     * @param marks 这一帧要画的高亮框；只看一层时不含别的层的
     * @param yaw 机位绕竖轴的角度，度
     * @param pitch 机位俯仰角，度，正数为俯视
     * @param focus 镜头对准的点，场景坐标
     * @param depthScale 深度压扁的倍数，0 到 1
     * @param clock 从示范开头算起过了多少刻
     */
    public record Shot(
            SceneFrame frame,
            SceneStage.Mesh mesh,
            List<SpecialBlock> specials,
            List<StandIn> standIns,
            List<SceneActors.Drawn> actors,
            List<FlyingItem> items,
            List<SceneFrame.Mark> marks,
            float yaw,
            float pitch,
            Vec3 focus,
            float depthScale,
            double clock) {

        /** 备好模型的一格特殊方块。 */
        public record SpecialBlock(BlockPos at, BlockModelRenderState model) {}

        /** 拿物品模型顶替的一格方块；yaw 是从朝北转到方块朝向的角度，度。 */
        public record StandIn(BlockPos at, ItemStackRenderState model, float yaw) {}

        /** 备好模型的一件飞行物品。 */
        public record FlyingItem(ItemStackRenderState model, Point at, double sway, double size) {}

        /** 从场景坐标转到镜头坐标的旋转。 */
        Quaternionf rotation() {
            return new Quaternionf()
                    .rotateX((float) Math.toRadians(pitch))
                    .rotateY((float) Math.toRadians(yaw));
        }

        /** 把镜头坐标里的一个方向转回场景坐标，画朝向镜头的粒子时用。 */
        Vector3f towardCamera(float x, float y, float z) {
            return rotation().conjugate().transform(new Vector3f(x, y, z));
        }
    }

    /** 画中画状态：画在界面的哪一块、每格多少界面像素，以及这一帧的画面。 */
    public record State(
            Shot shot,
            int x0,
            int y0,
            int x1,
            int y1,
            float scale,
            Matrix3x2fc pose,
            ScreenRectangle scissorArea,
            ScreenRectangle bounds)
            implements PictureInPictureRenderState {

        static State of(Shot shot, int x0, int y0, int x1, int y1, float scale, Matrix3x2fc pose,
                        ScreenRectangle scissorArea) {
            // 外框按提交时的界面矩阵变换，再和裁剪区求交；GUI 渲染器据此决定层叠。
            ScreenRectangle bounds = new ScreenRectangle(x0, y0, x1 - x0, y1 - y0).transformMaxBounds(pose);
            if (scissorArea != null) {
                bounds = scissorArea.intersection(bounds);
            }
            return new State(shot, x0, y0, x1, y1, scale, pose, scissorArea, bounds);
        }
    }
}
