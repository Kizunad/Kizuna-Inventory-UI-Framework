package dev.kizuna.inventoryui.demo;

import com.mojang.blaze3d.platform.NativeImage;
import dev.kizuna.inventoryui.client.scene.ScenePane;
import dev.kizuna.inventoryui.client.scene.SceneRenderer;
import dev.kizuna.inventoryui.client.scene.SceneScreen;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.OptionalInt;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.resources.Identifier;
import org.lwjgl.glfw.GLFW;

/**
 * 示范组件的冒烟：打开演示模组带的一段示范，在搭到一半、标出框、倒水、点火四个时刻各截一张图，
 * 核对场景里该有的东西都在、画面上确实画出了东西，再试一遍单层查看、跳步和暂停。
 */
final class SceneSmoke {
    private static final Identifier SCENE = Identifier.fromNamespaceAndPath("kiui_demo", "sample");
    private static final int STOVE_BLOCKS = 16;
    private static final int BOTTOM_LAYER_BLOCKS = 9;
    private static final int BUILD_STEP = 0;
    private static final int MARKS_STEP = 1;
    private static final int POUR_STEP = 2;
    private static final int FIRE_STEP = 3;
    /** 各步走到这个进度再截图：搭到一半、框淡入完、水倒进去了、火苗冒起来了。 */
    private static final double BUILD_MOMENT = 0.4;
    private static final double BUILD_DONE_MOMENT = 0.9;
    private static final double MARKS_MOMENT = 0.5;
    private static final double POUR_MOMENT = 0.75;
    private static final double FIRE_MOMENT = 0.3;
    /** 画面背景是上下渐变，同一行的像素本来一样；一行里出现这么多种颜色才算这一行画了东西。 */
    private static final int COLORS_FOR_DRAWN_ROW = 3;
    private static final int MIN_DRAWN_ROWS = 24;
    private static final int EDGE_INSET = 4;

    private final List<String> captured = new ArrayList<>();
    private final List<Long> fingerprints = new ArrayList<>();
    private final List<String> problems = new ArrayList<>();
    private SceneScreen screen;
    private Stage stage = Stage.BUILD;
    /** 切到只看一层之前画的最后一帧；等到画出比它新的一帧再核对。 */
    private SceneRenderer.Shot beforeSolo;
    private int pending;

    private enum Stage { BUILD, MARKS, POUR, FIRE, LAYER, CONTROLS, DONE }

    /**
     * 每个客户端刻调一次。
     *
     * @return 全部核对完、截图也都落盘了
     */
    boolean tick(Minecraft client) {
        // 跟着示范自己的进度走，不数刻：机器慢、帧数低时示范放得慢，核对的时刻跟着往后挪。
        if (screen == null) {
            require(SceneScreen.open(SCENE), "演示模组的示范没读到：" + SCENE);
            screen = (SceneScreen) client.gui.screen();
            return false;
        }
        ScenePane pane = screen.pane();
        if (pane.view().lastShot().isEmpty()) {
            return false;
        }
        SceneRenderer.Shot shot = pane.view().lastShot().get();
        switch (stage) {
            case BUILD -> {
                if (reached(pane, BUILD_STEP, BUILD_MOMENT)) {
                    // 帧数很低时可能已经快搭完了；只在确实还在半途时要求方块不全。
                    int blocks = shot.mesh().blockCount();
                    boolean halfway = pane.view().timeline().stepProgress(0) < BUILD_DONE_MOMENT;
                    expect(blocks > 0 && (!halfway || blocks < STOVE_BLOCKS),
                            "搭到一半应该只有一部分方块，现在有 " + blocks);
                    capture(client, pane, "scene-build");
                    stage = Stage.MARKS;
                }
            }
            case MARKS -> {
                if (reached(pane, MARKS_STEP, MARKS_MOMENT)) {
                    expect(shot.mesh().blockCount() == STOVE_BLOCKS, "搭完应该有全部方块");
                    expect(shot.specials().size() == 1, "箱子要按特殊方块画");
                    expect(shot.frame().highlights().size() == 2, "这一步有两个高亮框");
                    capture(client, pane, "scene-marks");
                    stage = Stage.POUR;
                }
            }
            case POUR -> {
                if (reached(pane, POUR_STEP, POUR_MOMENT)) {
                    expect(!shot.frame().liquids().isEmpty() && shot.frame().liquids().get(0).level() > 0,
                            "倒水以后要有液面");
                    expect(!shot.frame().emitters().isEmpty(), "倒水时有水花");
                    capture(client, pane, "scene-pour");
                    stage = Stage.FIRE;
                }
            }
            case FIRE -> {
                if (reached(pane, FIRE_STEP, FIRE_MOMENT)) {
                    expect(shot.frame().emitters().size() == 2, "点火以后有火苗和烟");
                    expect(shot.frame().prompts().size() == 1, "点火这一步有按键提示");
                    ScreenRectangle prompts = pane.view().promptArea();
                    expect(prompts.height() > 0 && prompts.top() >= pane.stageArea().bottom(),
                            "按键提示要排在场景下面自己的一条里，不压在场景上");
                    capture(client, pane, "scene-fire");
                    beforeSolo = shot;
                    pane.view().soloLayer(OptionalInt.of(pane.view().stage().minLayer()));
                    stage = Stage.LAYER;
                }
            }
            case LAYER -> {
                // 等切层以后真的又画过一帧，不数刻：帧数很低时几个刻里一帧都没画，拿到的还是切层之前的画面。
                if (shot != beforeSolo) {
                    expect(shot.mesh().blockCount() == BOTTOM_LAYER_BLOCKS, "只看最底层应该是九块");
                    expect(shot.frame().liquids().isEmpty() && shot.frame().emitters().isEmpty(),
                            "只看最底层时，上面几层的水面、火苗和烟不该还画着");
                    int steps = pane.view().timeline().stepCount();
                    for (int step = 0; step < steps; step++) {
                        expect(pane.stepCenter(step).isPresent(), "步骤列表里第 " + (step + 1) + " 步应该整行看得见");
                    }
                    capture(client, pane, "scene-layer");
                    stage = Stage.CONTROLS;
                }
            }
            case CONTROLS -> {
                // 等前面的截图都落盘再试按键：按键核对不过会直接停，图要先留下。
                if (pending == 0) {
                    pane.view().soloLayer(OptionalInt.empty());
                    controls(pane);
                    stage = Stage.DONE;
                }
            }
            case DONE -> { }
        }
        if (stage != Stage.DONE || pending > 0) {
            return false;
        }
        require(problems.isEmpty(), "示范画面核对没过：" + String.join("；", problems));
        require(captured.size() == 5, "应该截到五张图，实际 " + captured);
        require(fingerprints.stream().distinct().count() == fingerprints.size(), "几个时刻的画面应该各不相同");
        client.gui.setScreen(null);
        return true;
    }

    private static boolean reached(ScenePane pane, int step, double moment) {
        // 还没到这一步就等；已经过了这一步说明帧数低到整步都没赶上，直接报出来。
        var timeline = pane.view().timeline();
        require(timeline.step() <= step, "第 " + (step + 1) + " 步还没来得及核对就放过去了");
        return timeline.step() == step && timeline.stepProgress(0) >= moment;
    }

    private static void controls(ScenePane pane) {
        // 点步骤列表第一行跳回第一步；空格暂停；右方向键单步到这一步的末尾。
        var first = pane.stepCenter(0).orElseThrow(() -> new IllegalStateException("这么宽应该排出步骤列表"));
        require(pane.mouseClicked(first.x(), first.y(), GLFW.GLFW_MOUSE_BUTTON_LEFT), "点步骤列表要有反应");
        require(pane.view().timeline().step() == 0 && pane.view().timeline().playing(), "点第一行应该从第一步重放");
        require(pane.keyPressed(GLFW.GLFW_KEY_SPACE) && !pane.view().timeline().playing(), "空格应该暂停");
        require(pane.keyPressed(GLFW.GLFW_KEY_RIGHT), "右方向键应该单步");
        require(pane.view().timeline().stepProgress(0) == 1, "单步停在这一步做完的样子");
        ScreenRectangle stage = pane.stageArea();
        require(pane.mouseScrolled(stage.left() + stage.width() / 2.0, stage.top() + stage.height() / 2.0, 1),
                "在画面上滚轮要能缩放");
    }

    private void capture(Minecraft client, ScenePane pane, String name) {
        // 读回整屏，存一张图给人看，再在示范画面那一块里数有多少行画了东西。
        ScreenRectangle stage = pane.stageArea();
        int guiScale = client.getWindow().getGuiScale();
        pending++;
        Consumer<NativeImage> check = image -> {
            try (image) {
                Path file = client.gameDirectory.toPath().resolve("screenshots").resolve(name + ".png");
                Files.createDirectories(file.getParent());
                image.writeToFile(file);
                int left = (stage.left() + EDGE_INSET) * guiScale;
                int right = (stage.right() - EDGE_INSET) * guiScale;
                int top = (stage.top() + EDGE_INSET) * guiScale;
                int bottom = (stage.bottom() - EDGE_INSET) * guiScale;
                int drawnRows = 0;
                long fingerprint = 0;
                for (int y = top; y < bottom; y++) {
                    List<Integer> colors = new ArrayList<>();
                    for (int x = left; x < right; x++) {
                        int color = image.getPixel(x, y);
                        fingerprint = fingerprint * 31 + color;
                        if (colors.size() < COLORS_FOR_DRAWN_ROW && !colors.contains(color)) {
                            colors.add(color);
                        }
                    }
                    if (colors.size() >= COLORS_FOR_DRAWN_ROW) {
                        drawnRows++;
                    }
                }
                expect(drawnRows >= MIN_DRAWN_ROWS, name + "：示范画面里几乎没画出东西，只有 " + drawnRows + " 行有内容");
                captured.add(name);
                fingerprints.add(fingerprint);
            } catch (IOException failure) {
                throw new UncheckedIOException(failure);
            } finally {
                pending--;
            }
        };
        Screenshot.takeScreenshot(client.gameRenderer.mainRenderTarget(), check);
    }

    private void expect(boolean condition, String message) {
        // 场景内容不对先记下来接着走，把后面几个时刻的图都截到，最后一起报：一趟就能看全哪里不对。
        if (!condition) {
            problems.add(message);
        }
    }

    private static void require(boolean condition, String message) {
        if (!condition) {
            throw new IllegalStateException(message);
        }
    }
}
