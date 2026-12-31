package me.server.myth;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayDeque;
import java.util.LinkedHashMap;
import java.util.Map;

// قبة المجال: تتبنى بالتدريج، وكي تتكسر يرجع العالم كيما كان
final class Domain {
    static final int RADIUS = 50; // القطر 100 بلوكة
    private static final int PER_TICK = 6000;

    private record Placement(BlockPos pos, BlockState state) {}

    final ServerLevel level;
    final BlockPos center;
    private final ArrayDeque<Placement> queue = new ArrayDeque<>();
    private final Map<BlockPos, BlockState> plan = new LinkedHashMap<>();
    private final Map<BlockPos, BlockState> original = new LinkedHashMap<>();

    Domain(ServerLevel level, BlockPos center) {
        this.level = level;
        this.center = center;
        BlockState black = Blocks.BLACK_CONCRETE.defaultBlockState();
        BlockState blue = Blocks.BLUE_CONCRETE.defaultBlockState();
        BlockState glass = Blocks.BLUE_STAINED_GLASS.defaultBlockState();
        BlockState light = Blocks.SEA_LANTERN.defaultBlockState();
        BlockState bolt = Blocks.LIGHT_BLUE_CONCRETE.defaultBlockState();

        for (int x = -RADIUS; x <= RADIUS; x++) {
            for (int z = -RADIUS; z <= RADIUS; z++) {
                int flat = x * x + z * z;
                if (flat > RADIUS * RADIUS) continue;
                // البحر
                boolean wave = Math.floorMod(x + (int) Math.round(3 * Math.sin(z / 4.0)), 9) == 0;
                add(x, -1, z, (x * 7 + z * 13) % 41 == 0 ? light : wave ? bolt : blue);
                // القبة: مسكرة من كل الجهات
                for (int y = 0; y <= RADIUS; y++) {
                    int d = flat + y * y;
                    if (d > RADIUS * RADIUS || d <= (RADIUS - 1.6) * (RADIUS - 1.6)) continue;
                    add(x, y, z, (x + y + z) % 29 == 0 ? light : y % 8 < 2 ? glass : black);
                }
            }
        }
        // البنايات
        for (int i = 0; i < 16; i++) {
            double a = i * Math.PI / 8 + Math.PI / 16;
            int distance = i % 2 == 0 ? 26 : 38;
            int bx = (int) Math.round(Math.cos(a) * distance);
            int bz = (int) Math.round(Math.sin(a) * distance);
            int height = 8 + (i * 5) % 13;
            for (int x = -2; x <= 2; x++) {
                for (int z = -2; z <= 2; z++) {
                    boolean wall = Math.abs(x) == 2 || Math.abs(z) == 2;
                    for (int y = 0; y < height; y++) {
                        if (wall) add(bx + x, y, bz + z, y % 4 == 2 && (x == 0 || z == 0) ? light : black);
                    }
                    add(bx + x, height, bz + z, blue);
                }
            }
        }
        // 4 سيوف برق عملاقة
        for (int[] side : new int[][]{{10, 0}, {-10, 0}, {0, 10}, {0, -10}}) {
            int sx = side[0], sz = side[1];
            for (int y = 0; y < 14; y++) {
                for (int w = -1; w <= 1; w++) {
                    if (y < 3 && w != 0) continue;
                    add(sx + (sz != 0 ? w : 0), y, sz + (sx != 0 ? w : 0), w == 0 ? light : bolt);
                }
            }
            for (int w = -3; w <= 3; w++) add(sx + (sz != 0 ? w : 0), 14, sz + (sx != 0 ? w : 0), blue);
            for (int y = 15; y < 19; y++) add(sx, y, sz, black);
            add(sx, 19, sz, light);
        }
        prepare();
    }

    private void add(int x, int y, int z, BlockState state) {
        plan.put(center.offset(x, y, z), state);
    }

    // نمسحو كل البلوكات اللي داخل القبة (الصناديق والبيدروك يبقاو)
    private void prepare() {
        BlockState air = Blocks.AIR.defaultBlockState();
        for (int y = 0; y < RADIUS; y++) {
            for (int x = -RADIUS; x <= RADIUS; x++) {
                for (int z = -RADIUS; z <= RADIUS; z++) {
                    if (x * x + y * y + z * z <= RADIUS * RADIUS) plan.putIfAbsent(center.offset(x, y, z), air);
                }
            }
        }
        plan.forEach((pos, state) -> {
            if (!level.isInWorldBounds(pos)) return;
            BlockState current = level.getBlockState(pos);
            if (current.hasBlockEntity() || current.is(Blocks.BEDROCK) || current == state) return;
            queue.add(new Placement(pos, state));
        });
        plan.clear();
    }

    void build() {
        for (int i = 0; i < PER_TICK && !queue.isEmpty(); i++) {
            Placement p = queue.poll();
            original.putIfAbsent(p.pos(), level.getBlockState(p.pos()));
            level.setBlock(p.pos(), p.state(), 18);
        }
    }

    void restore() {
        queue.clear();
        original.forEach((pos, state) -> level.setBlock(pos, state, 18));
        original.clear();
    }

    boolean owns(BlockPos pos) {
        return original.containsKey(pos);
    }
}
