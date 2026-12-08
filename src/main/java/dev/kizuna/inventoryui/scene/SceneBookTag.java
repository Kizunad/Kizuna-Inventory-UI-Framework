package dev.kizuna.inventoryui.scene;

import java.util.ArrayList;
import java.util.List;

/**
 * 成书的物品自定义数据里怎么写它配的示范：键 {@link #KEY} 下一串示范 ID，空格隔开，例如
 * {@code "example:notes/first example:notes/second"}。顺序就是玩家挑的时候看到的顺序。
 */
public final class SceneBookTag {
    public static final String KEY = "kizuna_inventory_ui:scenes";

    private SceneBookTag() {
        // 只有静态入口。
    }

    /** 把写在数据里的那一串拆成一个个 ID；多打的空格不算，重复的只留头一个。 */
    public static List<String> ids(String raw) {
        List<String> ids = new ArrayList<>();
        for (String part : raw.trim().split("\\s+")) {
            if (!part.isEmpty() && !ids.contains(part)) {
                ids.add(part);
            }
        }
        return List.copyOf(ids);
    }
}
