package dev.kizuna.inventoryui.client;

import dev.kizuna.inventoryui.inventory.InventoryDragSession;
import dev.kizuna.inventoryui.inventory.ItemAction;
import dev.kizuna.inventoryui.inventory.InventorySnapshot;
import dev.kizuna.inventoryui.protocol.UiWire;
import dev.kizuna.inventoryui.registry.FrameworkCatalog;
import dev.kizuna.inventoryui.window.UiWindowManager;
import dev.kizuna.inventoryui.window.UiWindowManager.Rect;

import io.wispforest.owo.ui.core.UIComponent;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.Supplier;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.resources.Identifier;

/** 一次性、按模块隔离的渲染注册。初始化结束后拒绝继续修改。 */
public final class ClientBindings {
    private final FrameworkCatalog.Module module;
    final Map<String, WindowFactory> windows = new LinkedHashMap<>();
    final Map<String, HudRenderer> huds = new LinkedHashMap<>();
    final Map<String, String> slotBarHuds = new LinkedHashMap<>();
    final Map<String, Function<FrameworkCatalog.Slot, SlotContent>> bars = new LinkedHashMap<>();
    private boolean frozen;
    final List<UiWire.Contract<?>> messages = new ArrayList<>();
    final Map<String, java.util.function.BooleanSupplier> featureAccess = new LinkedHashMap<>();
    final Map<String, java.util.function.Supplier<net.minecraft.network.chat.Component>> lockedReasons =
            new LinkedHashMap<>();
    final Map<String, Consumer<UiWindowManager.WindowState>> featureOpened = new LinkedHashMap<>();

    final Map<String, CompactProvider> summaries = new LinkedHashMap<>();
    final Map<String, CompactSlot> summarySlots = new LinkedHashMap<>();
    final Map<String, RestoreBinding> observers = new LinkedHashMap<>();
    final Map<String, Function<UiWindowManager.WindowState, List<ItemAction>>> windowMenus = new LinkedHashMap<>();
    final Map<String, Supplier<List<Rect>>> keepClear = new LinkedHashMap<>();
    final Map<String, EntryIcon> entries = new LinkedHashMap<>();

    /**
     * 新版 E 背包左侧入口列里的一项：order 小的排在上面，同号按功能 ID；点一下开或关这个功能的窗口。
     * 图标按「图标风格 + 图标 ID」取图，ID 的命名空间是出图的模块（见 {@link ClientRuntime#icon}）。
     * 旧版界面没有入口列，不读这项。
     */
    public void entry(String featureId, int order, Identifier icon) {
        if (order < 0) {
            throw new IllegalArgumentException("negative entry order: " + featureId);
        }
        add(featureId, FrameworkCatalog.Feature.class, entries,
                new EntryIcon(featureId, order, Objects.requireNonNull(icon)));
    }

    /** 新版展开窗的右键菜单：在窗口里按右键时现取一遍动作，空表不弹；登记后右键不再交给窗口内容。 */
    public void windowMenu(String windowType, Function<UiWindowManager.WindowState, List<ItemAction>> actions) {
        add(windowType, FrameworkCatalog.Window.class, windowMenus, actions);
    }

    /**
     * 新版展开窗里别的窗口自动落位时尽量别压住的地方（屏幕坐标），例如底部操作按钮、画布上自绘的开关。
     * 每次落位先排好本窗再现取，返回空表就不让。
     * 只影响自动位置，玩家拖过或存下的位置照旧；旧版界面不读这项。
     */
    public void keepClear(String windowType, Supplier<List<Rect>> areas) {
        add(windowType, FrameworkCatalog.Window.class, keepClear, areas);
    }

    public void compact(String windowType, CompactProvider provider) {
        compact(windowType, CompactSlot.UNORDERED, provider);
    }

    /** 登记摘要并声明它没被拖动时排在哪一列、列内第几个。 */
    public void compact(String windowType, CompactSlot slot, CompactProvider provider) {
        // 同一稳定 ID 只对应一个尺寸，首项用于初始样式和旧样式回退。
        var variants = List.copyOf(provider.variants());
        if (variants.isEmpty() || variants.stream().map(CompactVariant::id).distinct().count() != variants.size()) {
            throw new IllegalArgumentException("empty or duplicate compact variants: " + windowType);
        }
        add(windowType, FrameworkCatalog.Window.class, summaries, provider);
        summarySlots.put(windowType, Objects.requireNonNull(slot));
    }

    public void restore(String featureId, RestoreBinding binding) {
        add(featureId, FrameworkCatalog.Feature.class, observers, binding);
    }

    public void featureOpened(String featureId, Consumer<UiWindowManager.WindowState> action) {
        // 多个入口可以共享一个窗口；每次打开或聚焦后由入口选择对应内容。
        add(featureId, FrameworkCatalog.Feature.class, featureOpened, action);
    }

    public void featureAccess(String featureId, java.util.function.BooleanSupplier access) {
        // 权限只允许绑定本模块声明的功能，不能覆盖其他附属的菜单。
        add(featureId, FrameworkCatalog.Feature.class, featureAccess, access);
    }

    /**
     * 同上，另给一句锁着时的原因：功能打不开时，新版入口列的灰图标悬停在名字下面多一行这句话。
     * 原因每次悬停现取，可以随进度变；返回 null 就不显示这一行。
     */
    public void featureAccess(String featureId, java.util.function.BooleanSupplier access,
            java.util.function.Supplier<net.minecraft.network.chat.Component> lockedReason) {
        featureAccess(featureId, access);
        lockedReasons.put(featureId, Objects.requireNonNull(lockedReason));
    }

    public void message(UiWire.Contract<?> contract) {
        // 消息归属精确到模块，不允许同命名空间的另一个模块接管接收器。
        if (frozen || !contract.route().moduleId().equals(module.id())) {
            throw new IllegalArgumentException(
                    "message registration is closed or outside module: " + module.id());
        }
        messages.add(Objects.requireNonNull(contract));
    }

    ClientBindings(FrameworkCatalog.Module module) {
        this.module = module;
    }

    public void window(String id, WindowFactory factory) {
        add(id, FrameworkCatalog.Window.class, windows, factory);
    }

    public void hud(String id, HudRenderer renderer) {
        if (slotBarHuds.containsKey(id)) {
            throw new IllegalArgumentException("duplicate HUD binding: " + id);
        }
        add(id, FrameworkCatalog.Hud.class, huds, renderer);
    }

    public void slotBarHud(String hudId, String barId) {
        // HUD 必须独立声明，投影复用同一栏位供应器，不复制业务绑定状态。
        if (huds.containsKey(hudId)
                || module.entries().stream()
                        .noneMatch(
                                entry ->
                                        entry instanceof FrameworkCatalog.SlotBar
                                                && entry.id().equals(barId))) {
            throw new IllegalArgumentException("duplicate HUD or undeclared slot bar: " + barId);
        }
        add(hudId, FrameworkCatalog.Hud.class, slotBarHuds, barId);
    }

    public void slotBar(String id, Function<FrameworkCatalog.Slot, SlotContent> content) {
        add(id, FrameworkCatalog.SlotBar.class, bars, content);
    }

    private <T> void add(String id, Class<?> kind, Map<String, T> target, T value) {
        // 只允许给本模块已声明的同类型扩展绑定实现，不能接管其他模块的注册项。
        if (frozen) {
            throw new IllegalStateException("module registration is closed: " + module.id());
        }
        if (module.entries().stream()
                .noneMatch(entry -> entry.id().equals(id) && kind.isInstance(entry))) {
            throw new IllegalArgumentException("undeclared binding in " + module.id() + ": " + id);
        }
        if (target.putIfAbsent(id, Objects.requireNonNull(value)) != null) {
            throw new IllegalArgumentException("duplicate binding: " + id);
        }
    }

    /** 新版没有另外绑定的窗口工厂、入口权限、入口动作和绘制器，沿用同一模块在旧版里绑的。 */
    void inherit(ClientBindings classic) {
        for (var entry : module.entries()) {
            String id = entry.id();
            inherit(classic.windows, windows, id);
            inherit(classic.featureAccess, featureAccess, id);
            inherit(classic.lockedReasons, lockedReasons, id);
            inherit(classic.featureOpened, featureOpened, id);
            inherit(classic.huds, huds, id);
            inherit(classic.slotBarHuds, slotBarHuds, id);
            inherit(classic.bars, bars, id);
            inherit(classic.entries, entries, id);
        }
    }

    private static <T> void inherit(Map<String, T> classic, Map<String, T> own, String id) {
        T bound = classic.get(id);
        if (bound != null) {
            own.putIfAbsent(id, bound);
        }
    }

    void freeze() {
        // 需要运行时实现的声明必须全部有绑定；初始化结束后关闭注册，防止目录与实现漂移。
        for (var entry : module.entries()) {
            boolean present =
                    !(entry instanceof FrameworkCatalog.Window) || windows.containsKey(entry.id());
            present &=
                    !(entry instanceof FrameworkCatalog.Hud)
                            || huds.containsKey(entry.id())
                            || slotBarHuds.containsKey(entry.id());
            present &= !(entry instanceof FrameworkCatalog.SlotBar) || bars.containsKey(entry.id());
            if (!present) {
                throw new IllegalArgumentException(
                        "missing renderer in " + module.id() + ": " + entry.id());
            }
        }
        frozen = true;
    }

    @FunctionalInterface
    public interface WindowFactory {
        /** 订阅清理注册到 state.scope()；每个窗口实例使用独立的组件树。 */
        UIComponent create(ClientRuntime runtime, UiWindowManager.WindowState state);
    }

    @FunctionalInterface
    public interface HudRenderer {
        /** 坐标原点已移到 HUD 左上角，尺寸为定义中的逻辑尺寸。 */
        void render(GuiGraphicsExtractor context, int width, int height, float tickDelta);
    }

    public record SlotContent(
            String label,
            Runnable activate,
            InventorySnapshot.Item item,
            Predicate<InventoryDragSession.Payload> accepts,
            Consumer<InventoryDragSession.Payload> drop,
            Runnable clear) {
        public SlotContent(String label, Runnable activate) {
            // 旧的动作槽没有库存落点能力，默认拒绝拖放，避免把绑定误当成移动。
            this(label, activate, null, payload -> false, payload -> {}, () -> {});
        }

        public SlotContent {
            // 槽位始终提供可显示内容与激活动作，空槽行为由模块显式定义。
            Objects.requireNonNull(label);
            Objects.requireNonNull(activate);
            Objects.requireNonNull(accepts);
            Objects.requireNonNull(drop);
            Objects.requireNonNull(clear);
        }
    }
}
