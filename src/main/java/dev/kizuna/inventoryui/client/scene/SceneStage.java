package dev.kizuna.inventoryui.client.scene;

import com.mojang.blaze3d.vertex.QuadInstance;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import dev.kizuna.inventoryui.scene.SceneDocument;
import dev.kizuna.inventoryui.scene.SceneDocument.Cell;
import dev.kizuna.inventoryui.scene.SceneFrame;
import dev.kizuna.inventoryui.scene.SceneFrame.Reveal;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.OptionalInt;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.BiomeColors;
import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.client.renderer.block.ModelBlockRenderer;
import net.minecraft.client.renderer.block.dispatch.BlockStateModel;
import net.minecraft.client.renderer.block.dispatch.BlockStateModelPart;
import net.minecraft.client.renderer.chunk.ChunkSectionLayer;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.commands.arguments.blocks.BlockStateParser;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.CardinalLighting;
import net.minecraft.world.level.ColorResolver;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.lighting.LevelLightEngine;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.AABB;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * 一段示范的方块舞台：把结构模板和逐格写的方块摆进场景坐标，按某一时刻的样子算出看得见哪些格，
 * 再排成可以直接画的四边形。
 *
 * <p>排四边形用原版的方块排版器，喂给它一个只有这些方块的小世界：相邻的实心面会剔掉，环境光遮蔽和朝向明暗
 * 也照原版算，光照一律按最亮。看得见的格子没变时不重排。</p>
 */
public final class SceneStage {
    private static final Logger LOG = LoggerFactory.getLogger("kizuna_inventory_ui/scene");
    private static final int VERTICES = 4;
    private static final int FULL_LIGHT = 15;
    private static final int WORLD_HEIGHT = 384;
    private static final int WORLD_MIN_Y = -64;
    private static final int GRASS_COLOR = 0xFF91BD59;
    private static final int FOLIAGE_COLOR = 0xFF77AB2F;
    private static final int DRY_FOLIAGE_COLOR = 0xFF7B5334;
    private static final int WATER_COLOR = 0xFF3F76E4;
    private static final int WHITE = 0xFFFFFFFF;

    /** 一块结构摆进场景以后的格子，顺序和模板里一样：从下到上、逐行。 */
    private record Laid(String id, int baseY, List<Cell> cells, List<BlockState> states) {}

    /** 排好的一个四边形：所在格、几何、四个顶点的颜色和光照。 */
    public record Quad(BlockPos at, BakedQuad geometry, int[] colors, int[] lights) {}

    /** 没有普通方块模型、要按特殊模型画的一格（例如箱子）。 */
    public record Special(BlockPos at, BlockState state) {}

    /**
     * 某一时刻排好的全部方块。
     *
     * @param signature 看得见的格子的指纹，用来判断要不要重排
     */
    public record Mesh(int signature, List<Quad> solid, List<Quad> cutout, List<Quad> translucent,
                       List<Special> specials, int blockCount) {}

    private final List<Laid> structures = new ArrayList<>();
    private final Map<Cell, BlockState> fixed = new LinkedHashMap<>();
    private final Map<String, BlockState> parsed = new HashMap<>();
    private final AABB bounds;
    private final int minLayer;
    private final int maxLayer;
    private Mesh mesh;

    public SceneStage(SceneDocument document) {
        // 结构和逐格方块都换算成场景坐标；包围盒把步骤里会出现的格子也算进去，镜头从头到尾不用改适配。
        for (SceneDocument.Structure structure : document.structures()) {
            structures.add(lay(structure));
        }
        for (SceneDocument.Block block : document.blocks()) {
            fixed.put(block.at(), state(block.state()));
        }
        Extent extent = new Extent();
        structures.forEach(laid -> laid.cells().forEach(extent::include));
        fixed.keySet().forEach(extent::include);
        for (SceneDocument.Step step : document.steps()) {
            for (SceneDocument.Action action : step.actions()) {
                if (action instanceof SceneDocument.SetBlock set) {
                    extent.include(set.at());
                }
            }
        }
        document.actors().forEach(actor -> extent.include(actor.at()));
        bounds = extent.box();
        minLayer = extent.minY();
        maxLayer = extent.maxY();
    }

    private static Laid lay(SceneDocument.Structure structure) {
        List<SceneStructures.Placed> placed = SceneStructures.blocks(Identifier.parse(structure.template()));
        List<Cell> cells = new ArrayList<>();
        List<BlockState> states = new ArrayList<>();
        Cell origin = structure.at();
        for (SceneStructures.Placed block : placed) {
            Cell local = block.at();
            cells.add(new Cell(origin.x() + local.x(), origin.y() + local.y(), origin.z() + local.z()));
            states.add(block.state());
        }
        return new Laid(structure.id(), origin.y(), cells, states);
    }

    private BlockState state(String text) {
        // 写错的方块状态记一条警告，用空气顶上，示范照常能放。
        return parsed.computeIfAbsent(text, key -> {
            try {
                return BlockStateParser.parseForBlock(BuiltInRegistries.BLOCK, key, false /* allowNbt */).blockState();
            } catch (CommandSyntaxException invalid) {
                LOG.warn("示范里的方块状态写错了：{}（{}）", key, invalid.getMessage());
                return Blocks.AIR.defaultBlockState();
            }
        });
    }

    /** 整个场景的包围盒，场景坐标。 */
    public AABB bounds() {
        return bounds;
    }

    /** 最低和最高的方块层，单层查看在这两者之间选。 */
    public int minLayer() {
        return minLayer;
    }

    public int maxLayer() {
        return maxLayer;
    }

    public boolean hasBlocks() {
        return !structures.isEmpty() || !fixed.isEmpty();
    }

    /**
     * 某一时刻排好的方块。
     *
     * @param soloLayer 只看这一层时填层高；填了就不管搭到哪，直接看搭完以后的这一层
     */
    public Mesh mesh(SceneFrame frame, OptionalInt soloLayer) {
        Map<BlockPos, BlockState> visible = visible(frame, soloLayer);
        int signature = visible.hashCode();
        if (mesh == null || mesh.signature() != signature) {
            mesh = tessellate(visible, signature);
        }
        return mesh;
    }

    private Map<BlockPos, BlockState> visible(SceneFrame frame, OptionalInt soloLayer) {
        // 先摆结构（搭到哪摆到哪），再盖逐格方块和步骤改过的格子；最后按单层过滤。
        Map<BlockPos, BlockState> blocks = new HashMap<>();
        for (Laid laid : structures) {
            List<Reveal> reveals = frame.reveals().get(laid.id());
            if (reveals == null || soloLayer.isPresent()) {
                putAll(blocks, laid, 0, laid.cells().size());
                continue;
            }
            for (Reveal reveal : reveals) {
                reveal(blocks, laid, reveal);
            }
        }
        fixed.forEach((cell, state) -> put(blocks, cell, state));
        frame.blocks().forEach((cell, text) -> put(blocks, cell, state(text)));
        if (soloLayer.isPresent()) {
            int layer = soloLayer.getAsInt();
            blocks.keySet().removeIf(pos -> pos.getY() != layer);
        }
        return blocks;
    }

    private static void reveal(Map<BlockPos, BlockState> blocks, Laid laid, Reveal reveal) {
        // 模板里的格子已按层排好：找出这几层占的那一段，按比例取前面一截。
        int first = -1;
        int last = -1;
        for (int index = 0; index < laid.cells().size(); index++) {
            int layer = laid.cells().get(index).y() - laid.baseY();
            if (layer >= reveal.fromLayer() && layer <= reveal.toLayer()) {
                if (first < 0) {
                    first = index;
                }
                last = index;
            }
        }
        if (first < 0) {
            return;
        }
        int count = (int) Math.ceil((last - first + 1) * reveal.fraction());
        putAll(blocks, laid, first, first + count);
    }

    private static void putAll(Map<BlockPos, BlockState> blocks, Laid laid, int from, int to) {
        for (int index = from; index < to; index++) {
            put(blocks, laid.cells().get(index), laid.states().get(index));
        }
    }

    private static void put(Map<BlockPos, BlockState> blocks, Cell cell, BlockState state) {
        BlockPos pos = new BlockPos(cell.x(), cell.y(), cell.z());
        if (state.isAir()) {
            blocks.remove(pos);
        } else {
            blocks.put(pos, state);
        }
    }

    private static Mesh tessellate(Map<BlockPos, BlockState> visible, int signature) {
        // 排版器每个四边形都复用同一个颜色、光照对象，这里当场抄一份；按原版的三种图层分开存。
        Minecraft client = Minecraft.getInstance();
        var models = client.getModelManager().getBlockStateModelSet();
        var renderer = new ModelBlockRenderer(true /* ambientOcclusion */, true /* cull */, client.getBlockColors());
        World world = new World(visible);
        List<Quad> solid = new ArrayList<>();
        List<Quad> cutout = new ArrayList<>();
        List<Quad> translucent = new ArrayList<>();
        List<Special> specials = new ArrayList<>();
        for (Map.Entry<BlockPos, BlockState> entry : visible.entrySet()) {
            BlockPos pos = entry.getKey();
            BlockState state = entry.getValue();
            // 箱子、床、牌子这类方块在世界里靠方块实体画，方块状态模型一个面都没有：记下来，改用展示用的模型画。
            BlockStateModel model = models.get(state);
            if (state.getRenderShape() != RenderShape.MODEL || faceless(model, state.getSeed(pos))) {
                specials.add(new Special(pos, state));
                continue;
            }
            renderer.tesselateBlock((x, y, z, quad, instance) -> {
                Quad copy = new Quad(pos, quad, colors(instance), lights(instance));
                ChunkSectionLayer layer = quad.materialInfo().layer();
                if (layer == ChunkSectionLayer.TRANSLUCENT) {
                    translucent.add(copy);
                } else if (layer == ChunkSectionLayer.CUTOUT) {
                    cutout.add(copy);
                } else {
                    solid.add(copy);
                }
            }, 0, 0, 0, world, pos, state, model, state.getSeed(pos));
        }
        return new Mesh(signature, solid, cutout, translucent, specials, visible.size());
    }

    private static boolean faceless(BlockStateModel model, long seed) {
        // 看模型本身有没有面，不看排出来的结果：被四周挡死的普通方块排出来也是零个面，那不算。
        List<BlockStateModelPart> parts = new ArrayList<>();
        model.collectParts(RandomSource.create(seed), parts);
        for (BlockStateModelPart part : parts) {
            if (!part.getQuads(null /* unculled */).isEmpty()) {
                return false;
            }
            for (Direction side : Direction.values()) {
                if (!part.getQuads(side).isEmpty()) {
                    return false;
                }
            }
        }
        return true;
    }

    private static int[] colors(QuadInstance instance) {
        int[] colors = new int[VERTICES];
        for (int vertex = 0; vertex < VERTICES; vertex++) {
            colors[vertex] = instance.getColor(vertex);
        }
        return colors;
    }

    private static int[] lights(QuadInstance instance) {
        int[] lights = new int[VERTICES];
        for (int vertex = 0; vertex < VERTICES; vertex++) {
            lights[vertex] = instance.getLightCoords(vertex);
        }
        return lights;
    }

    /** 攒包围盒：格子占满一整格，点只占自己。 */
    private static final class Extent {
        private double minX = Double.MAX_VALUE;
        private double minY = Double.MAX_VALUE;
        private double minZ = Double.MAX_VALUE;
        private double maxX = -Double.MAX_VALUE;
        private double maxY = -Double.MAX_VALUE;
        private double maxZ = -Double.MAX_VALUE;
        private int lowest = Integer.MAX_VALUE;
        private int highest = Integer.MIN_VALUE;

        void include(Cell cell) {
            grow(cell.x(), cell.y(), cell.z(), cell.x() + 1, cell.y() + 1, cell.z() + 1);
            lowest = Math.min(lowest, cell.y());
            highest = Math.max(highest, cell.y());
        }

        void include(SceneDocument.Point point) {
            // 实体按一格宽、两格高留地方。
            grow(point.x() - 0.5, point.y(), point.z() - 0.5, point.x() + 0.5, point.y() + 2, point.z() + 0.5);
        }

        private void grow(double x0, double y0, double z0, double x1, double y1, double z1) {
            minX = Math.min(minX, x0);
            minY = Math.min(minY, y0);
            minZ = Math.min(minZ, z0);
            maxX = Math.max(maxX, x1);
            maxY = Math.max(maxY, y1);
            maxZ = Math.max(maxZ, z1);
        }

        AABB box() {
            if (minX > maxX) {
                return new AABB(0, 0, 0, 1, 1, 1);
            }
            return new AABB(minX, minY, minZ, maxX, maxY, maxZ);
        }

        int minY() {
            return lowest == Integer.MAX_VALUE ? 0 : lowest;
        }

        int maxY() {
            return highest == Integer.MIN_VALUE ? 0 : highest;
        }
    }

    /** 只装着示范里这些方块的小世界，给方块排版器看邻居、取染色和光照。 */
    private record World(Map<BlockPos, BlockState> blocks) implements BlockAndTintGetter {
        @Override
        public BlockState getBlockState(BlockPos pos) {
            return blocks.getOrDefault(pos, Blocks.AIR.defaultBlockState());
        }

        @Override
        public FluidState getFluidState(BlockPos pos) {
            return getBlockState(pos).getFluidState();
        }

        @Override
        public BlockEntity getBlockEntity(BlockPos pos) {
            return null;
        }

        @Override
        public LevelLightEngine getLightEngine() {
            return LevelLightEngine.EMPTY;
        }

        @Override
        public int getBrightness(LightLayer layer, BlockPos pos) {
            return FULL_LIGHT;
        }

        @Override
        public int getRawBrightness(BlockPos pos, int darkening) {
            return FULL_LIGHT;
        }

        @Override
        public boolean canSeeSky(BlockPos pos) {
            return true;
        }

        @Override
        public CardinalLighting cardinalLighting() {
            return CardinalLighting.DEFAULT;
        }

        @Override
        public int getBlockTint(BlockPos pos, ColorResolver resolver) {
            // 没有生物群系：草、叶、水各用平原上的颜色。
            if (resolver == BiomeColors.GRASS_COLOR_RESOLVER) {
                return GRASS_COLOR;
            }
            if (resolver == BiomeColors.FOLIAGE_COLOR_RESOLVER) {
                return FOLIAGE_COLOR;
            }
            if (resolver == BiomeColors.DRY_FOLIAGE_COLOR_RESOLVER) {
                return DRY_FOLIAGE_COLOR;
            }
            if (resolver == BiomeColors.WATER_COLOR_RESOLVER) {
                return WATER_COLOR;
            }
            return WHITE;
        }

        @Override
        public int getHeight() {
            return WORLD_HEIGHT;
        }

        @Override
        public int getMinY() {
            return WORLD_MIN_Y;
        }
    }
}
