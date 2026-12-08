package dev.kizuna.inventoryui.client.scene;

import dev.kizuna.inventoryui.scene.SceneFrame;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.navigation.ScreenRectangle;

/**
 * 画面由宿主自己画的示范：宿主已经有一幅自己的立体画面（例如一具能转着看的身体），示范就演在那幅画面上，
 * 不另搭方块场景。时间轴、步骤、按键提示、「详细」和播放按钮照旧由示范面板管；宿主每帧拿到这一刻的
 * {@link SceneFrame}，按里面的数值（{@code value} 动作）和按键提示把自己的画面摆成那一刻的样子。
 */
public interface SceneBackdrop {
    /**
     * 画这一帧。
     *
     * @param area 画面占的那一块，界面坐标；面板已经铺好底色并开了裁剪
     * @param frame 示范这一刻的样子
     */
    void paint(GuiGraphicsExtractor graphics, ScreenRectangle area, SceneFrame frame);

    /** 玩家在画面上拖动了这么多界面像素；宿主的画面能转就转。 */
    default void drag(double dx, double dy) {
    }

    /** 玩家在画面上滚了滚轮，正数放大。 */
    default void zoom(double notches) {
    }
}
