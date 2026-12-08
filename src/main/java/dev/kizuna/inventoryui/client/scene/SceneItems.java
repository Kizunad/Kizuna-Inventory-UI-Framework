package dev.kizuna.inventoryui.client.scene;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * 示范里的物品：数据里写物品的资源名；以 {@code $} 开头的是占位名，由打开示范的一方在 {@link SceneScript}
 * 里给出真正的物品（例如「这张方的辅料」）。
 */
final class SceneItems {
    private static final Logger LOG = LoggerFactory.getLogger("kizuna_inventory_ui/scene");
    private static final String BINDING_PREFIX = "$";
    private final Map<String, ItemStack> bindings;
    private final Map<String, ItemStack> resolved = new HashMap<>();

    SceneItems(Map<String, ItemStack> bindings) {
        this.bindings = Map.copyOf(bindings);
    }

    ItemStack stack(String name) {
        // 物品的数据组件要进了世界才有；在主菜单打开示范时造不出物品堆，这时给空的，物品就不画。
        if (!Items.BARRIER.builtInRegistryHolder().areComponentsBound()) {
            return ItemStack.EMPTY;
        }
        // 写错的名字记一条警告，用屏障顶上，一眼看得出哪里不对。
        return resolved.computeIfAbsent(name, key -> {
            if (key.startsWith(BINDING_PREFIX)) {
                ItemStack bound = bindings.get(key.substring(BINDING_PREFIX.length()));
                if (bound == null) {
                    LOG.warn("示范里的物品占位名没有给出物品：{}", key);
                    return new ItemStack(Items.BARRIER);
                }
                return bound;
            }
            Optional<Item> item = BuiltInRegistries.ITEM.getOptional(Identifier.parse(key));
            if (item.isEmpty()) {
                LOG.warn("示范里的物品不存在：{}", key);
                return new ItemStack(Items.BARRIER);
            }
            return new ItemStack(item.get());
        });
    }
}
