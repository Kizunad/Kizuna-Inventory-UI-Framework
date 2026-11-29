package dev.kizuna.inventoryui.client;

import static dev.kizuna.inventoryui.client.WorkspaceMetrics.*;

import dev.kizuna.inventoryui.client.component.ItemDropTarget;
import dev.kizuna.inventoryui.window.UiWindowManager;

import io.wispforest.owo.ui.container.UIContainers;
import io.wispforest.owo.ui.container.FlowLayout;
import io.wispforest.owo.ui.core.UIComponent;
import io.wispforest.owo.ui.core.OwoUIAdapter;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.input.KeyEvent;

/** 独立 owo 组件树，业务订阅由窗口 scope 管理，渲染资源随视图释放。 */
final class OwoWindowView implements AutoCloseable {
    final OwoUIAdapter<FlowLayout> adapter;
    private UiWindowManager.Rect previous;
    private final UIComponent content;
    private final int headerHeight;

    OwoWindowView(
            ClientRuntime runtime,
            UiWindowManager.WindowState state,
            ClientBindings.WindowFactory factory) {
        // 标题栏由工作台绘制，owo 子树只占用窗口内容区并采用局部坐标。
        var bounds = state.bounds();
        headerHeight = runtime.headerHeight();
        adapter =
                OwoUIAdapter.createWithoutScreen(
                        bounds.x() + WINDOW_BORDER,
                        bounds.y() + headerHeight,
                        Math.max(1, bounds.width() - 2 * WINDOW_BORDER),
                        Math.max(1, bounds.height() - headerHeight - WINDOW_BORDER),
                        UIContainers::verticalFlow);
        try {
            adapter.rootComponent.allowOverflow(false);
            content = factory.create(runtime, state);
            adapter.rootComponent.child(content);
            adapter.inflateAndMount();
        } catch (RuntimeException | Error failure) {
            // 部分构建的组件树也可能持有资源，挂载失败时先释放再传播异常。
            adapter.dispose();
            throw failure;
        }
        previous = bounds;
    }

    void layout(UiWindowManager.Rect bounds) {
        // 外框位置或尺寸变化时同步适配器，保证绘制与输入使用同一内容区域。
        if (!bounds.equals(previous)) {
            adapter.moveAndResize(
                    bounds.x() + WINDOW_BORDER,
                    bounds.y() + headerHeight,
                    Math.max(1, bounds.width() - 2 * WINDOW_BORDER),
                    Math.max(1, bounds.height() - headerHeight - WINDOW_BORDER));
            previous = bounds;
        }
    }

    void render(
            GuiGraphicsExtractor context, UiWindowManager.Rect bounds, int mouseX, int mouseY, float delta) {
        layout(bounds);
        // owo 0.13 把 tooltip 拆成单独调用；紧跟内容绘制，tooltip 仍属于本窗口层，与旧版层叠一致。
        adapter.extractRenderState(context, mouseX, mouseY, delta);
        adapter.drawTooltip(context, mouseX, mouseY, delta);
    }

    MouseButtonEvent local(MouseButtonEvent event) {
        // 适配器按内容区局部坐标分发鼠标事件，按键与修饰键保持原样。
        return new MouseButtonEvent(event.x() - adapter.x(), event.y() - adapter.y(), event.buttonInfo());
    }

    void cancelInput() {
        // 清除组件焦点会触发库存组件的失焦处理，从而取消组件内部拖动。
        var focus = adapter.rootComponent.focusHandler();
        if (focus != null) {
            focus.focus(null, UIComponent.FocusSource.MOUSE_CLICK);
        }
        if (content instanceof WindowInputHandler handler) {
            handler.cancelInput();
        }
    }

    boolean keyPressed(KeyEvent event) {
        // 先交给编辑框等聚焦控件；只有未消费输入才触发窗口补充快捷键。
        if (adapter.keyPressed(event)) {
            return true;
        }
        return content instanceof WindowInputHandler handler && handler.keyPressed(event);
    }

    /** 窗口里有输入框拿着焦点、正在打字。 */
    boolean typing() {
        var focus = adapter.rootComponent.focusHandler();
        return focus != null && focus.focused() instanceof EditBox box && box.canConsumeInput();
    }

    void keyReleased(KeyEvent event) {
        // 失焦窗口也必须清理按下记录，避免重新聚焦后永久误判为长按。
        if (content instanceof WindowInputHandler handler) {
            handler.keyReleased(event);
        }
    }

    boolean dropItem(double x, double y) {
        // childAt 返回实际最上层叶子；向父级寻找落点，支持容器包装后的自定义组件。
        if (x < adapter.x()
                || y < adapter.y()
                || x >= adapter.x() + adapter.width()
                || y >= adapter.y() + adapter.height()) {
            return false;
        }
        var component = adapter.rootComponent.childAt((int) x, (int) y);
        while (component != null) {
            if (component instanceof ItemDropTarget target) {
                return target.dropItem(x, y);
            }
            component = component.parent();
        }
        return false;
    }

    @Override
    public void close() {
        // 先终止交互，再释放组件树，避免释放后的组件仍被当作输入目标。
        cancelInput();
        adapter.dispose();
    }
}
