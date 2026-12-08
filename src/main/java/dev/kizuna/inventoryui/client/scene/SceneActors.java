package dev.kizuna.inventoryui.client.scene;

import com.mojang.authlib.GameProfile;
import dev.kizuna.inventoryui.scene.SceneDocument;
import dev.kizuna.inventoryui.scene.SceneFrame;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.RemotePlayer;
import net.minecraft.client.resources.DefaultPlayerSkin;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.PlayerSkin;
import net.minecraft.world.item.ItemStack;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * 示范里的实体：只活在示范里的假人和生物，不进世界、不过服务端，每帧按示范此刻的样子摆好再取渲染状态。
 *
 * <p>玩家模型用本机玩家的皮肤。实体的姿势交给登记过的 {@link Driver}：示范数据写驱动的名字和动画的名字，
 * 驱动由懂那套动画的模组登记。没登记的驱动记一条警告，实体保持站姿。</p>
 */
public final class SceneActors implements AutoCloseable {
    private static final Logger LOG = LoggerFactory.getLogger("kizuna_inventory_ui/scene");
    private static final String PLAYER = "player";
    private static final String PUPPET_NAME = "Demo";
    /**
     * 示范实体的编号从这里往下数。世界里的实体编号都是正数，往负的方向数就不会和它们撞上；渲染器要拿编号
     * 当随机种子，没编号的实体一取就抛异常。
     */
    private static final int FIRST_ACTOR_ID = -1_000_000;
    private static final AtomicInteger NEXT_ACTOR_ID = new AtomicInteger(FIRST_ACTOR_ID);
    private static final Map<String, Driver> DRIVERS = new ConcurrentHashMap<>();
    private final Map<String, LivingEntity> entities = new LinkedHashMap<>();
    private final Map<String, String> held = new HashMap<>();
    private final Map<String, Driver> posed = new HashMap<>();
    private final SceneItems items;

    /** 给示范里的实体摆姿势的一套动画。 */
    public interface Driver {
        /**
         * 让实体摆出某段动画放到 progress（0 到 1）这一刻的样子。每帧取渲染状态之前调一次。
         *
         * @param actor 示范里的实体，不在世界里
         */
        void pose(LivingEntity actor, String animation, float progress);

        /** 示范关掉，或这个实体不再摆这套动画的姿势：清掉为它记的东西。 */
        default void release(LivingEntity actor) {}
    }

    /** 画一个实体要用的东西：渲染状态和它脚底在场景里的位置。 */
    public record Drawn(EntityRenderState state, SceneDocument.Point at) {}

    /** 登记一套动画驱动；name 是示范数据里 {@code driver} 一项写的名字。 */
    public static void registerDriver(String name, Driver driver) {
        if (DRIVERS.putIfAbsent(name, driver) != null) {
            throw new IllegalStateException("动画驱动重复登记：" + name);
        }
    }

    SceneActors(SceneDocument document, SceneItems items) {
        // 实体要有世界才造得出来；在主菜单等没有世界的地方打开示范时，场景里就没有实体。
        this.items = items;
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null) {
            return;
        }
        for (SceneDocument.Actor actor : document.actors()) {
            create(level, actor).ifPresent(entity -> {
                entity.setId(NEXT_ACTOR_ID.getAndDecrement());
                entities.put(actor.id(), entity);
            });
        }
    }

    private static Optional<LivingEntity> create(ClientLevel level, SceneDocument.Actor actor) {
        if (actor.type().equals(PLAYER)) {
            return Optional.of(new Puppet(level));
        }
        Optional<EntityType<?>> type = BuiltInRegistries.ENTITY_TYPE.getOptional(Identifier.parse(actor.type()));
        if (type.isEmpty()) {
            LOG.warn("示范里的实体类型不存在：{}", actor.type());
            return Optional.empty();
        }
        Entity entity = type.get().create(level, EntitySpawnReason.LOAD);
        if (entity instanceof LivingEntity living) {
            return Optional.of(living);
        }
        LOG.warn("示范里只能放生物，{} 不是", actor.type());
        return Optional.empty();
    }

    /** 按这一帧的样子摆好每个实体，取出渲染状态。 */
    List<Drawn> extract(SceneFrame frame, float partialTick) {
        List<Drawn> drawn = new ArrayList<>();
        var dispatcher = Minecraft.getInstance().getEntityRenderDispatcher();
        for (Map.Entry<String, LivingEntity> entry : entities.entrySet()) {
            SceneFrame.Performer performer = frame.actors().get(entry.getKey());
            LivingEntity entity = entry.getValue();
            arrange(entry.getKey(), entity, performer);
            EntityRenderState state = dispatcher.getRenderer(entity).createRenderState(entity, partialTick);
            // 和原版背包里的人物预览一样：全亮、不画影子和描边。
            state.lightCoords = LightCoordsUtil.FULL_BRIGHT;
            state.shadowPieces.clear();
            state.outlineColor = EntityRenderState.NO_OUTLINE;
            // 名牌画不画是照实体离真实镜头多远定的，示范里的实体不在世界里，结果时有时无；一律不画。
            state.nameTag = null;
            state.scoreText = null;
            drawn.add(new Drawn(state, performer.at()));
        }
        return drawn;
    }

    private void arrange(String id, LivingEntity entity, SceneFrame.Performer performer) {
        // 位置留在原点，画的时候再挪到场景里；朝向新旧值写成一样，免得两刻之间插值出一个转身。
        float yaw = performer.yaw();
        entity.setYRot(yaw);
        entity.yRotO = yaw;
        entity.yBodyRot = yaw;
        entity.yBodyRotO = yaw;
        entity.yHeadRot = yaw;
        entity.yHeadRotO = yaw;
        String hands = performer.mainHand() + "|" + performer.offHand();
        if (!hands.equals(held.put(id, hands))) {
            entity.setItemInHand(InteractionHand.MAIN_HAND, stack(performer.mainHand()));
            entity.setItemInHand(InteractionHand.OFF_HAND, stack(performer.offHand()));
        }
        Driver wanted = null;
        if (performer.stance().isPresent()) {
            SceneFrame.Stance stance = performer.stance().get();
            wanted = driver(stance.driver());
            if (wanted != null) {
                wanted.pose(entity, stance.animation(), (float) stance.progress());
            }
        }
        Driver before = wanted == null ? posed.remove(id) : posed.put(id, wanted);
        if (before != null && before != wanted) {
            before.release(entity);
        }
    }

    private ItemStack stack(String item) {
        return item.isEmpty() ? ItemStack.EMPTY : items.stack(item);
    }

    private static Driver driver(String name) {
        Driver driver = DRIVERS.get(name);
        if (driver == null) {
            LOG.warn("示范要用的动画驱动没有登记：{}", name);
            // 同一个名字只警告一次。
            DRIVERS.put(name, (actor, animation, progress) -> {});
        }
        return driver;
    }

    /** 场景里实际造出来的实体数。 */
    public int count() {
        return entities.size();
    }

    @Override
    public void close() {
        posed.forEach((id, driver) -> driver.release(entities.get(id)));
        posed.clear();
    }

    /** 示范里的玩家模型：每次新造一个不重名的假人，皮肤跟本机玩家走；拿不到本机玩家时用固定的默认皮肤。 */
    private static final class Puppet extends RemotePlayer {
        Puppet(ClientLevel level) {
            super(level, new GameProfile(UUID.randomUUID(), PUPPET_NAME));
        }

        @Override
        public PlayerSkin getSkin() {
            var local = Minecraft.getInstance().player;
            // 假人的 UUID 是随机的，照它挑默认皮肤会每次不一样。
            return local != null ? local.getSkin() : DefaultPlayerSkin.getDefaultSkin();
        }
    }
}
