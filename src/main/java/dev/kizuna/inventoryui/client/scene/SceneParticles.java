package dev.kizuna.inventoryui.client.scene;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.kizuna.inventoryui.scene.SceneDocument.ParticleKind;
import dev.kizuna.inventoryui.scene.SceneDocument.Point;
import dev.kizuna.inventoryui.scene.SceneFrame;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.data.AtlasIds;
import net.minecraft.resources.Identifier;
import net.minecraft.util.ARGB;
import net.minecraft.util.LightCoordsUtil;
import org.joml.Vector3f;

/**
 * 示范里的粒子：不走世界里的粒子引擎，每帧按「这处粒子冒了多久」直接算出每一粒在哪、多大、多透明，
 * 用原版粒子贴图画成朝向镜头的小方片。同一时刻画出来的样子总是一样的，前后跳步不会乱。
 */
final class SceneParticles {
    private static final int OPAQUE = 0xFF;
    private static final int WHITE = 0xFFFFFF;
    /** 用黄金分割把每一粒的出生时间和位置错开，看起来不成排。 */
    private static final double SCATTER = 0.6180339887;
    private static final double SCATTER_X = 0.7548776662;
    private static final double SCATTER_Z = 0.5698402910;

    /**
     * 一种粒子的长相。
     *
     * @param sprites 一生里依次换的贴图
     * @param life 一粒活多少刻
     * @param rise 一生里升高多少格
     * @param burst 一生里从中心往外散开多少格
     * @param fall 一生里因下坠落低多少格
     * @param size 刚出生时的边长，格
     * @param endSize 快消失时的边长，格
     */
    private record Look(List<String> sprites, double life, double rise, double burst, double fall, float size,
                        float endSize, int color) {}

    private static final Look FLAME = new Look(List.of("flame"), 18, 0.45, 0, 0, 0.34f, 0.08f, WHITE);
    private static final Look SMOKE = new Look(
            List.of("generic_7", "generic_6", "generic_5", "generic_4", "generic_3", "generic_2", "generic_1",
                    "generic_0"),
            34, 1.5, 0.15, 0, 0.42f, 0.3f, 0x8A8A8A);
    private static final Look BUBBLE = new Look(List.of("bubble"), 14, 0.3, 0, 0, 0.16f, 0.2f, WHITE);
    private static final Look SPLASH = new Look(
            List.of("splash_0", "splash_1", "splash_2", "splash_3"), 12, 0.75, 0.45, 0.8, 0.26f, 0.2f, 0x5C92F0);
    private static final Look SPARK = new Look(
            List.of("spark_7", "spark_6", "spark_5", "spark_4", "spark_3", "spark_2", "spark_1", "spark_0"),
            16, 0.5, 0.7, 0.3, 0.3f, 0.12f, 0xFFE9A0);

    private SceneParticles() {}

    static void submit(SceneRenderer.Shot shot, PoseStack matrices, SubmitNodeCollector collector) {
        List<SceneFrame.Emitter> emitters = shot.frame().emitters();
        if (emitters.isEmpty()) {
            return;
        }
        TextureAtlas atlas = Minecraft.getInstance().getAtlasManager().getAtlasOrThrow(AtlasIds.PARTICLES);
        // 方片的两条边取镜头的右和上，法线朝镜头，怎么转视角都是正对着的。
        Vector3f right = shot.towardCamera(1, 0, 0);
        Vector3f up = shot.towardCamera(0, 1, 0);
        Vector3f facing = shot.towardCamera(0, 0, 1);
        // 用画物品的那一种半透明管线，只把贴图换成粒子图集；顶点自己带全亮的光照。
        collector.submitCustomGeometry(matrices, RenderTypes.itemTranslucent(atlas.location()),
                (pose, consumer) -> {
                    for (int index = 0; index < emitters.size(); index++) {
                        emitter(emitters.get(index), index, atlas, right, up, facing, pose, consumer);
                    }
                });
    }

    private static void emitter(SceneFrame.Emitter emitter, int emitterIndex, TextureAtlas atlas, Vector3f right,
                                Vector3f up, Vector3f facing, PoseStack.Pose pose, VertexConsumer consumer) {
        Look look = look(emitter.kind());
        for (int index = 0; index < emitter.count(); index++) {
            // 每一粒的出生时间错开一段，循环着冒；这处粒子刚开始冒的时候，还没轮到的那几粒不画。
            double offset = fraction((index + 1) * SCATTER + emitterIndex * SCATTER_X) * look.life();
            double lived = emitter.age() - offset;
            if (lived < 0) {
                continue;
            }
            double age = (lived % look.life()) / look.life();
            long round = (long) (lived / look.life());
            double seed = index + round * SCATTER + emitterIndex;
            double sideX = fraction(seed * SCATTER_X) * 2 - 1;
            double sideZ = fraction(seed * SCATTER_Z) * 2 - 1;
            double sideY = fraction(seed * SCATTER) * 2 - 1;
            Point origin = emitter.at();
            Point spread = emitter.spread();
            float x = (float) (origin.x() + sideX * spread.x() + sideX * look.burst() * age);
            float y = (float) (origin.y() + sideY * spread.y() + look.rise() * age - look.fall() * age * age);
            float z = (float) (origin.z() + sideZ * spread.z() + sideZ * look.burst() * age);
            float half = (float) (look.size() + (look.endSize() - look.size()) * age) / 2;
            int sprite = Math.min(look.sprites().size() - 1, (int) (age * look.sprites().size()));
            // 最后三分之一的寿命里淡出。
            double fade = Math.min(1, (1 - age) * 3);
            int color = ARGB.color((int) Math.round(OPAQUE * fade), look.color());
            billboard(consumer, pose, atlas.getSprite(Identifier.withDefaultNamespace(look.sprites().get(sprite))),
                    x, y, z, half, right, up, facing, color);
        }
    }

    private static Look look(ParticleKind kind) {
        return switch (kind) {
            case FLAME -> FLAME;
            case SMOKE -> SMOKE;
            case BUBBLE -> BUBBLE;
            case SPLASH -> SPLASH;
            case SPARK -> SPARK;
        };
    }

    private static double fraction(double value) {
        return value - Math.floor(value);
    }

    private static void billboard(VertexConsumer consumer, PoseStack.Pose pose, TextureAtlasSprite sprite, float x,
                                  float y, float z, float half, Vector3f right, Vector3f up, Vector3f facing,
                                  int color) {
        corner(consumer, pose, x, y, z, -half, -half, right, up, facing, sprite.getU0(), sprite.getV1(), color);
        corner(consumer, pose, x, y, z, half, -half, right, up, facing, sprite.getU1(), sprite.getV1(), color);
        corner(consumer, pose, x, y, z, half, half, right, up, facing, sprite.getU1(), sprite.getV0(), color);
        corner(consumer, pose, x, y, z, -half, half, right, up, facing, sprite.getU0(), sprite.getV0(), color);
    }

    private static void corner(VertexConsumer consumer, PoseStack.Pose pose, float x, float y, float z, float across,
                               float along, Vector3f right, Vector3f up, Vector3f facing, float u, float v,
                               int color) {
        consumer.addVertex(pose, x + right.x * across + up.x * along, y + right.y * across + up.y * along,
                        z + right.z * across + up.z * along)
                .setColor(color)
                .setUv(u, v)
                .setOverlay(OverlayTexture.NO_OVERLAY)
                .setLight(LightCoordsUtil.FULL_BRIGHT)
                .setNormal(pose, facing.x, facing.y, facing.z);
    }
}
