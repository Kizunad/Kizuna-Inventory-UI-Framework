package dev.kizuna.inventoryui.client.scene;

import dev.kizuna.inventoryui.scene.SceneDocument;
import dev.kizuna.inventoryui.scene.SceneParser;
import java.io.IOException;
import java.io.Reader;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * 资源里登记的示范：{@code assets/<命名空间>/scene_demos/<路径>.json} 就是示范 {@code <命名空间>:<路径>}。
 * 各模组和资源包往这个目录放文件就行，不用写代码登记；资源重载时整批重读。
 */
public final class SceneLibrary {
    private static final Logger LOG = LoggerFactory.getLogger("kizuna_inventory_ui/scene");
    private static final String FOLDER = "scene_demos";
    private static final String SUFFIX = ".json";
    private static volatile Map<Identifier, SceneDocument> scenes = Map.of();

    private SceneLibrary() {}

    /** 按名字取示范；没有这段示范，或它的文件写错了，就是空的。 */
    public static Optional<SceneDocument> find(Identifier id) {
        return Optional.ofNullable(scenes.get(id));
    }

    public static Set<Identifier> ids() {
        return scenes.keySet();
    }

    /** 资源重载时调；由本模组的客户端入口登记，别处不用调。 */
    public static void reload(ResourceManager manager) {
        // 写错的文件记下是哪一个、错在哪，跳过去，不连累别的示范。
        Map<Identifier, SceneDocument> loaded = new HashMap<>();
        Map<Identifier, Resource> files = manager.listResources(FOLDER, file -> file.getPath().endsWith(SUFFIX));
        for (Map.Entry<Identifier, Resource> file : files.entrySet()) {
            String path = file.getKey().getPath();
            Identifier id = Identifier.fromNamespaceAndPath(file.getKey().getNamespace(),
                    path.substring(FOLDER.length() + 1, path.length() - SUFFIX.length()));
            try (Reader reader = file.getValue().openAsReader()) {
                loaded.put(id, SceneParser.parse(reader.readAllAsString()));
            } catch (IOException | RuntimeException failure) {
                LOG.error("示范 {} 读不了：{}", file.getKey(), failure.getMessage());
            }
        }
        scenes = Map.copyOf(loaded);
        SceneStructures.clear();
        LOG.info("读到 {} 段示范", loaded.size());
    }
}
