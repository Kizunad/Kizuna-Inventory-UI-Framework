package dev.kizuna.inventoryui.client;

import net.minecraft.resources.Identifier;

/**
 * 新版入口列里由模块登记的一项。
 *
 * @param feature 点下去开关的功能 ID
 * @param order 排位，小的在上
 * @param icon 图标 ID，按当前图标风格解析成贴图
 */
record EntryIcon(String feature, int order, Identifier icon) implements RailItem {
    @Override
    public String key() {
        return feature;
    }
}
