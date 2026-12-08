package dev.kizuna.inventoryui.client.scene;

import dev.kizuna.inventoryui.scene.SceneDocument.Cell;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.ModContainer;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.block.state.BlockState;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * 读结构模板（{@code data/<命名空间>/structure/<路径>.nbt}）里的方块。
 *
 * <p>模板是数据包资源，客户端的资源管理器看不到，这里直接到已装模组的文件里找。数据包覆盖过的模板读不到，
 * 示范画的是模组自带的那一份。读过的模板记在内存里，资源重载时清掉。</p>
 */
public final class SceneStructures {
    private static final Logger LOG = LoggerFactory.getLogger("kizuna_inventory_ui/scene");
    private static final int COORDINATES = 3;
    private static final Map<Identifier, List<Placed>> CACHE = new ConcurrentHashMap<>();

    /** 模板里的一格：相对模板西北底角的位置和方块状态。 */
    public record Placed(Cell at, BlockState state) {}

    private SceneStructures() {}

    /** 模板里所有不是空气的格子，按从下到上、从北到南、从西到东排好；找不到模板时是空表并记一条警告。 */
    public static List<Placed> blocks(Identifier template) {
        return CACHE.computeIfAbsent(template, SceneStructures::read);
    }

    static void clear() {
        CACHE.clear();
    }

    private static List<Placed> read(Identifier template) {
        String file = "data/" + template.getNamespace() + "/structure/" + template.getPath() + ".nbt";
        Optional<Path> found = find(file);
        if (found.isEmpty()) {
            LOG.warn("示范要用的结构模板不在任何已装模组里：{}", file);
            return List.of();
        }
        try (InputStream input = Files.newInputStream(found.get())) {
            return placed(NbtIo.readCompressed(input, NbtAccounter.unlimitedHeap()));
        } catch (IOException failure) {
            LOG.warn("读不了结构模板 {}", file, failure);
            return List.of();
        }
    }

    private static Optional<Path> find(String file) {
        for (ModContainer mod : FabricLoader.getInstance().getAllMods()) {
            Optional<Path> path = mod.findPath(file);
            if (path.isPresent()) {
                return path;
            }
        }
        return Optional.empty();
    }

    private static List<Placed> placed(CompoundTag root) {
        // 调色板先全部解成方块状态，再按每格的下标取；空气格不要。
        ListTag palette = root.getListOrEmpty("palette");
        List<BlockState> states = new ArrayList<>();
        for (int index = 0; index < palette.size(); index++) {
            states.add(NbtUtils.readBlockState(BuiltInRegistries.BLOCK, palette.getCompoundOrEmpty(index)));
        }
        ListTag blocks = root.getListOrEmpty("blocks");
        List<Placed> cells = new ArrayList<>();
        for (int index = 0; index < blocks.size(); index++) {
            CompoundTag block = blocks.getCompoundOrEmpty(index);
            ListTag pos = block.getListOrEmpty("pos");
            int stateIndex = block.getIntOr("state", -1);
            if (pos.size() != COORDINATES || stateIndex < 0 || stateIndex >= states.size()) {
                continue;
            }
            BlockState state = states.get(stateIndex);
            if (!state.isAir()) {
                cells.add(new Placed(new Cell(pos.getIntOr(0, 0), pos.getIntOr(1, 0), pos.getIntOr(2, 0)), state));
            }
        }
        cells.sort(Comparator.comparingInt((Placed cell) -> cell.at().y())
                .thenComparingInt(cell -> cell.at().z())
                .thenComparingInt(cell -> cell.at().x()));
        return List.copyOf(cells);
    }
}
