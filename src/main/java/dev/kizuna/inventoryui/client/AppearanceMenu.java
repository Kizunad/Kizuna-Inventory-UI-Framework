package dev.kizuna.inventoryui.client;

import dev.kizuna.inventoryui.inventory.ItemAction;
import dev.kizuna.inventoryui.workspace.IconStyle;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;

/**
 * 新版 E 背包「外观」格点开的菜单：图标风格、主题、窗口动画、恢复窗口布局，和整屏工作台外观菜单里的同名几项一样。
 * 背景图只铺在整屏工作台底下，背包里用不到，不列。每次点开现取一遍，标签反映当前选择。
 */
final class AppearanceMenu {
    static final String ICONS_PREFIX = "icons:";
    static final String THEME_PREFIX = "theme:";
    static final String MOTION = "motion";
    static final String RESET = "reset";
    private static final String WORKSPACE_KEY = "kizuna_inventory_ui.workspace.";

    private AppearanceMenu() {}

    static List<ItemAction> actions(ClientRuntime runtime) {
        // 菜单执行一项就收起；下次点开再按新状态生成标签。
        var actions = new ArrayList<ItemAction>();
        for (var style : IconStyle.values()) {
            String label = iconRowLabel(runtime, style);
            actions.add(action(ICONS_PREFIX + style.id(), label, () -> runtime.iconStyle(style)));
        }
        var language = Language.getInstance();
        for (var theme : runtime.catalog().themes().values()) {
            String id = theme.id();
            String name = language.getOrDefault("theme." + id.replace(':', '.'), theme.title());
            actions.add(action(THEME_PREFIX + id, label("theme", name), () -> runtime.theme(id)));
        }
        String motion = label("motion_off");
        if (runtime.motion()) {
            motion = label("motion_on");
        }
        actions.add(action(MOTION, motion, () -> runtime.motion(!runtime.motion())));
        actions.add(action(RESET, label("reset"), runtime::resetWindowLayout));
        return actions;
    }

    /** 图标风格那一行的标签；正在用的那种标上「使用中」。整屏工作台的外观菜单也用它。 */
    static String iconRowLabel(ClientRuntime runtime, IconStyle style) {
        String key = "kizuna_inventory_ui.icons.row";
        if (style == runtime.iconStyle()) {
            key = "kizuna_inventory_ui.icons.row_current";
        }
        return Component.translatable(key, Component.translatable(style.nameKey())).getString();
    }

    private static ItemAction action(String id, String label, Runnable execute) {
        return new ItemAction(id, label, true /* enabled */, "", execute);
    }

    private static String label(String key, Object... args) {
        return I18n.get(WORKSPACE_KEY + key, args);
    }
}
