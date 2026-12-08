package dev.kizuna.inventoryui.client.scene;

import dev.kizuna.inventoryui.scene.SceneDocument;
import java.util.List;
import java.util.Optional;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

/** 几段示范排成一列按钮，按钮上写各段的标题；点一段去看，看完回到这里，再关掉回到打开它的界面。 */
public final class SceneChooserScreen extends Screen {
    private static final Component TITLE = Component.translatable("kizuna_inventory_ui.scene.choose");
    private static final int BUTTON_WIDTH = 200;
    private static final int BUTTON_HEIGHT = 20;
    private static final int ROW_HEIGHT = 24;
    private static final int TITLE_SPACE = 20;
    private static final int TEXT_COLOR = 0xFFFFFFFF;
    private final List<Identifier> scenes;
    private final Screen parent;

    public SceneChooserScreen(List<Identifier> scenes, Screen parent) {
        super(TITLE);
        this.scenes = List.copyOf(scenes);
        this.parent = parent;
    }

    @Override
    protected void init() {
        // 整列竖着居中：上面标题，中间每段一个按钮，最下面是「返回」。
        int left = (width - BUTTON_WIDTH) / 2;
        int top = top() + TITLE_SPACE;
        for (Identifier id : scenes) {
            Optional<SceneDocument> scene = SceneLibrary.find(id);
            if (scene.isEmpty()) {
                continue;
            }
            SceneScript script = SceneScript.of(scene.get());
            addRenderableWidget(Button.builder(script.title(),
                            pressed -> minecraft.gui.setScreen(new SceneScreen(script, SceneTheme.DARK, this)))
                    .bounds(left, top, BUTTON_WIDTH, BUTTON_HEIGHT)
                    .build());
            top += ROW_HEIGHT;
        }
        addRenderableWidget(Button.builder(CommonComponents.GUI_BACK, pressed -> onClose())
                .bounds(left, top, BUTTON_WIDTH, BUTTON_HEIGHT)
                .build());
    }

    private int top() {
        int rows = scenes.size() + 1;
        return Math.max(0, (height - TITLE_SPACE - rows * ROW_HEIGHT) / 2);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        super.extractRenderState(graphics, mouseX, mouseY, partialTick);
        graphics.centeredText(font, title, width / 2, top(), TEXT_COLOR);
    }

    @Override
    public void onClose() {
        minecraft.gui.setScreen(parent);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
