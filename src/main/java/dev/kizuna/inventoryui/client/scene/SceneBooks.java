package dev.kizuna.inventoryui.client.scene;

import dev.kizuna.inventoryui.scene.SceneBookTag;
import dev.kizuna.inventoryui.scene.SceneDocument;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.Screens;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.BookViewScreen;
import net.minecraft.client.gui.screens.inventory.LecternScreen;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;

/**
 * 成书配了示范时，原版书本界面的两个翻页箭头之间多一个「示范」按钮。配一段的点了直接放，配了几段的先列出来挑；
 * 看完回到书上，页码不变。书配了哪些示范写在物品的自定义数据里，写法见 {@link SceneBookTag}。
 *
 * <p>原版不告诉界面翻开的是哪一本书，这里照原版的开法找：讲台上的书问讲台；拿在手里的，主手是成书就是主手那本，
 * 否则是副手那本。</p>
 */
public final class SceneBooks {
    private static final Component LABEL = Component.translatable("kizuna_inventory_ui.scene.book");
    /** 和原版书本界面一致：书页贴图宽 192，贴图顶边在屏幕上方 2 像素。 */
    private static final int BOOK_WIDTH = 192;
    private static final int BOOK_TOP = 2;
    /** 「上一页」箭头右边到「下一页」箭头左边之间空着的那一段，高度和箭头一样。 */
    private static final int BUTTON_X = 70;
    private static final int BUTTON_Y = 157;
    private static final int BUTTON_WIDTH = 38;
    private static final int BUTTON_HEIGHT = 13;

    private SceneBooks() {
        // 只有静态入口。
    }

    /** 客户端初始化时调一次。 */
    public static void register() {
        ScreenEvents.AFTER_INIT.register((client, screen, width, height) -> {
            // 每次界面初始化都重新摆：窗口变了尺寸、从示范返回，按钮都还在原来的地方。
            // 别的模组自己继承出来的书本界面有自己的按钮，不往上加。
            if (!(screen instanceof BookViewScreen book)
                    || !(screen.getClass() == BookViewScreen.class || screen instanceof LecternScreen)) {
                return;
            }
            List<Identifier> scenes = scenes(opened(client, book));
            if (scenes.isEmpty()) {
                return;
            }
            Screens.getWidgets(screen).add(Button.builder(LABEL, pressed -> open(client, screen, scenes))
                    .bounds((width - BOOK_WIDTH) / 2 + BUTTON_X, BOOK_TOP + BUTTON_Y, BUTTON_WIDTH, BUTTON_HEIGHT)
                    .build());
        });
    }

    /** 这本书配的示范，按书上写的顺序；写得不成形的 ID 和资源里没有的示范不算。 */
    public static List<Identifier> scenes(ItemStack book) {
        CustomData data = book.get(DataComponents.CUSTOM_DATA);
        if (data == null) {
            return List.of();
        }
        List<Identifier> scenes = new ArrayList<>();
        for (String raw : SceneBookTag.ids(data.copyTag().getStringOr(SceneBookTag.KEY, ""))) {
            Identifier id = Identifier.tryParse(raw);
            if (id != null && SceneLibrary.find(id).isPresent()) {
                scenes.add(id);
            }
        }
        return List.copyOf(scenes);
    }

    /** 打开这几段示范：只有一段就直接放，多的先列出来挑；关掉回到 parent。 */
    public static void open(Minecraft client, Screen parent, List<Identifier> scenes) {
        if (scenes.size() == 1) {
            Optional<SceneDocument> scene = SceneLibrary.find(scenes.getFirst());
            scene.ifPresent(document -> client.gui.setScreen(
                    new SceneScreen(SceneScript.of(document), SceneTheme.DARK, parent)));
            return;
        }
        client.gui.setScreen(new SceneChooserScreen(scenes, parent));
    }

    private static ItemStack opened(Minecraft client, BookViewScreen book) {
        if (book instanceof LecternScreen lectern) {
            return lectern.getMenu().getBook();
        }
        if (client.player == null) {
            return ItemStack.EMPTY;
        }
        ItemStack main = client.player.getMainHandItem();
        return main.is(Items.WRITTEN_BOOK) ? main : client.player.getOffhandItem();
    }
}
