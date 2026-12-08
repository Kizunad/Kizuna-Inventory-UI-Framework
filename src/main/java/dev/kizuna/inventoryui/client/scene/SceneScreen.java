package dev.kizuna.inventoryui.client.scene;

import dev.kizuna.inventoryui.scene.SceneDocument;
import java.util.Optional;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.resources.Identifier;

/** 单独占一屏放一段示范；关掉回到打开它的界面。 */
public final class SceneScreen extends Screen {
    /** 底板最宽这么多；屏幕窄时两边各留 {@link #SCREEN_MARGIN}。放宽出来的地方给了右边的步骤列表。 */
    private static final int MAX_WIDTH = 600;
    private static final int MAX_HEIGHT = 300;
    private static final int SCREEN_MARGIN = 16;
    private static final int PADDING = 8;
    private static final int TITLE_HEIGHT = 14;
    private final ScenePane pane;
    private final SceneTheme theme;
    private final Screen parent;

    public SceneScreen(SceneScript script, SceneTheme theme, Screen parent) {
        super(script.title());
        this.pane = new ScenePane(script, theme);
        this.theme = theme;
        this.parent = parent;
    }

    /**
     * 打开资源里登记的一段示范，关掉以后回到现在的界面。
     *
     * @return 有这段示范并且打开了
     */
    public static boolean open(Identifier scene) {
        Optional<SceneDocument> document = SceneLibrary.find(scene);
        if (document.isEmpty()) {
            return false;
        }
        Minecraft client = Minecraft.getInstance();
        client.gui.setScreen(new SceneScreen(SceneScript.of(document.get()), SceneTheme.DARK, client.gui.screen()));
        return true;
    }

    public ScenePane pane() {
        return pane;
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        // 居中一块底板：上面一行标题，下面全给示范面板。
        super.extractRenderState(graphics, mouseX, mouseY, partialTick);
        int panelWidth = Math.min(MAX_WIDTH, width - SCREEN_MARGIN * 2);
        int panelHeight = Math.min(MAX_HEIGHT, height - SCREEN_MARGIN * 2);
        int left = (width - panelWidth) / 2;
        int top = (height - panelHeight) / 2;
        graphics.fill(left, top, left + panelWidth, top + panelHeight, theme.panel());
        graphics.outline(left, top, panelWidth, panelHeight, theme.frame());
        graphics.text(font, title, left + PADDING, top + PADDING, theme.text(), false /* shadow */);
        int paneTop = top + PADDING + TITLE_HEIGHT;
        pane.extract(graphics, left + PADDING, paneTop, panelWidth - PADDING * 2,
                top + panelHeight - PADDING - paneTop, mouseX, mouseY);
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        return pane.mouseClicked(event.x(), event.y(), event.button()) || super.mouseClicked(event, doubleClick);
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
        return pane.mouseDragged(dx, dy) || super.mouseDragged(event, dx, dy);
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        return pane.mouseReleased() || super.mouseReleased(event);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        return pane.mouseScrolled(mouseX, mouseY, scrollY)
                || super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        return pane.keyPressed(event.key()) || super.keyPressed(event);
    }

    @Override
    public void onClose() {
        minecraft.gui.setScreen(parent);
    }

    @Override
    public void removed() {
        pane.close();
        super.removed();
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
