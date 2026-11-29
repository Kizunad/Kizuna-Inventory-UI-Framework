package dev.kizuna.inventoryui.client;

import dev.kizuna.inventoryui.window.UiWindowManager.Rect;
import dev.kizuna.inventoryui.workspace.UiVersion;
import java.util.Optional;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;

/**
 * 一版界面叠在 E 背包上的那一层：窗口、这一版的入口和切换按钮。坐标都是背包屏幕的逻辑像素。
 * 输入先问这一层，返回 true 表示它接了，背包不再处理；返回 false 交给背包照原样处理。
 */
interface BackpackOverlay {
    UiVersion version();

    /** 背包初始化或改尺寸后调用；窗口层在这里挂到背包上。 */
    void init(int width, int height);

    /** 画在背包内容之上、手里拿着的物品和物品说明之下。 */
    void extract(GuiGraphicsExtractor context, int mouseX, int mouseY, float delta);

    /** 新版入口列里某一格（按功能 ID 或「外观」的身份）现在的屏幕矩形；旧版和没画出来的为空。 */
    Optional<Rect> entryBounds(String key);

    /** 指针落在这一层画的东西上：背包不显示格子悬停，也不接这一点的点击。 */
    boolean blocksPointer(double x, double y);

    boolean mouseClicked(MouseButtonEvent event, boolean doubleClick);

    boolean mouseDragged(MouseButtonEvent event, double dx, double dy);

    boolean mouseReleased(MouseButtonEvent event);

    boolean mouseScrolled(double x, double y, double scrollX, double scrollY);

    /**
     * Esc 依次取消拖动或菜单、交给活动窗口、关掉最上面的展开窗；都没有时返回 false，由背包自己关掉。
     * 窗口里的输入框正在打字时其余按键也归这一层，不会被背包当成关背包或丢物品。
     */
    boolean keyPressed(KeyEvent event);

    boolean keyReleased(KeyEvent event);

    boolean charTyped(CharacterEvent event);

    /** 背包关闭或换成另一版：撤下窗口层，窗口和锁留在窗口模型里。 */
    void close();
}
