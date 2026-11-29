package dev.kizuna.inventoryui.client;

import java.util.Comparator;

/** 新版 E 背包入口列里的一格：模块登记的功能入口，或框架自己的「外观」。 */
sealed interface RailItem permits EntryIcon, AppearanceItem {
    /** 排位小的在上，同号按身份排。 */
    Comparator<RailItem> RAIL_ORDER = Comparator.comparingInt(RailItem::order).thenComparing(RailItem::key);

    int order();

    /** 稳定身份：功能入口是功能 ID，外观是 {@link AppearanceItem#KEY}；验收也按它找格子。 */
    String key();
}
