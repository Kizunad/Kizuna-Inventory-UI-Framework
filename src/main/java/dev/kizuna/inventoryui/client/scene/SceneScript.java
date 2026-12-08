package dev.kizuna.inventoryui.client.scene;

import dev.kizuna.inventoryui.scene.SceneDocument;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

/**
 * 准备好可以放的一段示范：数据，加上每一步要显示的字和占位物品。
 *
 * <p>资源里的示范直接用 {@link #of}，字按语言键取。宿主要按当场的情况拼步骤时（例如照某张药方的投料顺序），
 * 自己排好步骤、写好每步的字，再用构造器交进来。</p>
 *
 * @param title 标题
 * @param captions 每一步的一行短字，和步骤一一对应
 * @param details 每一步收在「详细」里的长说明，空的表示这一步没有
 * @param items 占位名对应的物品，数据里写作 {@code $名字}
 */
public record SceneScript(
        SceneDocument document,
        Component title,
        List<Component> captions,
        List<Component> details,
        Map<String, ItemStack> items) {

    public SceneScript {
        captions = List.copyOf(captions);
        details = List.copyOf(details);
        items = Map.copyOf(items);
        int steps = document.steps().size();
        if (captions.size() != steps || details.size() != steps) {
            throw new IllegalArgumentException("每一步都要有一行字和一份详细说明（可以是空的）");
        }
    }

    /** 字都按数据里的语言键取，没有占位物品。 */
    public static SceneScript of(SceneDocument document) {
        List<Component> captions = new ArrayList<>();
        List<Component> details = new ArrayList<>();
        for (SceneDocument.Step step : document.steps()) {
            captions.add(translated(step.text()));
            details.add(translated(step.detail()));
        }
        return new SceneScript(document, translated(document.title()), captions, details, Map.of());
    }

    private static Component translated(String key) {
        return key.isEmpty() ? Component.empty() : Component.translatable(key);
    }
}
