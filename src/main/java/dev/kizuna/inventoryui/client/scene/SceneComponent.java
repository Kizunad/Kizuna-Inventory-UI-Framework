package dev.kizuna.inventoryui.client.scene;

import io.wispforest.owo.ui.base.BaseUIComponent;
import io.wispforest.owo.ui.core.OwoUIGraphics;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;

/** 把一段示范当成 owo 界面里的一个组件用；大小由布局给。 */
public final class SceneComponent extends BaseUIComponent {
    private final ScenePane pane;

    public SceneComponent(SceneScript script, SceneTheme theme) {
        this.pane = new ScenePane(script, theme);
    }

    public ScenePane pane() {
        return pane;
    }

    @Override
    public void draw(OwoUIGraphics context, int mouseX, int mouseY, float partialTicks, float delta) {
        pane.extract(context, x, y, width, height, mouseX, mouseY);
    }

    @Override
    public boolean canFocus(FocusSource source) {
        return true;
    }

    @Override
    public boolean onMouseDown(MouseButtonEvent click, boolean doubled) {
        // owo 给的是相对组件左上角的位置，面板要的是界面上的位置。
        return pane.mouseClicked(x + click.x(), y + click.y(), click.button());
    }

    @Override
    public boolean onMouseDrag(MouseButtonEvent click, double dx, double dy) {
        return pane.mouseDragged(dx, dy);
    }

    @Override
    public boolean onMouseUp(MouseButtonEvent click) {
        return pane.mouseReleased();
    }

    @Override
    public boolean onMouseScroll(double mouseX, double mouseY, double amount) {
        return pane.mouseScrolled(x + mouseX, y + mouseY, amount);
    }

    @Override
    public boolean onKeyPress(KeyEvent input) {
        return pane.keyPressed(input.key()) || super.onKeyPress(input);
    }

    @Override
    public void onFocusLost() {
        pane.mouseReleased();
        super.onFocusLost();
    }

    @Override
    public void dismount(DismountReason reason) {
        if (reason == DismountReason.REMOVED) {
            pane.close();
        }
        super.dismount(reason);
    }
}
