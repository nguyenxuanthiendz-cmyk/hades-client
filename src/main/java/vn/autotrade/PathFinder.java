package vn.autotrade;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraft.core.Direction;

/** Tìm đường A* đi vòng qua block, tới chỗ đủ gần và nhìn thấy đích. */
final class PathFinder {
    private record Node(BlockPos pos, double cost, double total) {}

    private static final int[][] DIRS = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}, {1, 1}, {1, -1}, {-1, 1}, {-1, -1}};

    static java.util.function.Predicate<BlockPos> accept; // điều kiện đích riêng
    static boolean exact; // phải tới đúng ô đích

    static List<BlockPos> find(Level level, Player player, Vec3 goal) {
        BlockPos start = BlockPos.containing(player.getX(), player.getY() + 0.5, player.getZ());
        Map<BlockPos, BlockPos> from = new HashMap<>();
        Map<BlockPos, Double> best = new HashMap<>();
        PriorityQueue<Node> open = new PriorityQueue<>((a, b) -> Double.compare(a.total, b.total));
        best.put(start, 0.0);
        open.add(new Node(start, 0, 0));
        int visited = 0;
        while (!open.isEmpty() && visited++ < (accept != null ? 1500 : 6000)) {
            Node n = open.poll();
            if (n.cost > best.get(n.pos)) continue;
            if (reached(level, player, n.pos, goal)) {
                List<BlockPos> path = new ArrayList<>();
                for (BlockPos p = n.pos; p != null; p = from.get(p)) path.add(p);
                Collections.reverse(path);
                return path;
            }
            for (int[] d : DIRS) {
                BlockPos side = n.pos.offset(d[0], 0, d[1]);
                BlockPos next = null;
                if (d[0] != 0 && d[1] != 0) {
                    // đi chéo chỉ khi hai ô bên cạnh đều trống
                    if (standable(level, side) && standable(level, n.pos.offset(d[0], 0, 0))
                            && standable(level, n.pos.offset(0, 0, d[1]))) next = side;
                } else if (standable(level, side)) {
                    next = side;
                } else if (standable(level, side.above()) && clear(level, n.pos.above(2))) {
                    next = side.above(); // nhảy lên 1 block
                } else if (clear(level, side) && clear(level, side.above())) {
                    if (standable(level, side.below())) next = side.below();
                    else if (clear(level, side.below()) && standable(level, side.below(2))) next = side.below(2);
                }
                if (next == null) continue;
                double cost = n.cost + Math.sqrt(n.pos.distSqr(next));
                if (cost < best.getOrDefault(next, Double.MAX_VALUE)) {
                    best.put(next, cost);
                    from.put(next, n.pos);
                    double h = Math.sqrt(next.distToCenterSqr(goal.x, goal.y, goal.z));
                    open.add(new Node(next, cost, cost + h));
                }
            }
        }
        return null;
    }

    private static boolean reached(Level level, Player player, BlockPos pos, Vec3 goal) {
        if (accept != null) return accept.test(pos);
        double x = pos.getX() + 0.5, z = pos.getZ() + 0.5;
        if (exact) return Math.hypot(goal.x - x, goal.z - z) < 0.5 && Math.abs(goal.y - (pos.getY() + 1.2)) < 1.2;
        double flat = Math.hypot(goal.x - x, goal.z - z), up = goal.y - (pos.getY() + 1.62);
        if (flat > 2.3 || up > 3.3 || up < -2.5 || Math.hypot(flat, up) > 4.0) return false;
        BlockHitResult hit = level.clip(new ClipContext(new Vec3(x, pos.getY() + 1.62, z), goal,
                ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
        return hit.getType() == HitResult.Type.MISS || hit.getBlockPos().equals(BlockPos.containing(goal));
    }

    /** Chiều cao phần cản của block (0 = đi xuyên được). */
    private static double height(Level level, BlockPos pos) {
        VoxelShape s = level.getBlockState(pos).getCollisionShape(level, pos);
        return s.isEmpty() ? 0 : s.max(Direction.Axis.Y);
    }

    private static boolean clear(Level level, BlockPos pos) {
        return height(level, pos) == 0 && !level.getFluidState(pos).is(FluidTags.LAVA);
    }

    private static boolean standable(Level level, BlockPos pos) {
        double feet = height(level, pos);
        if (feet > 0.5 || !clear(level, pos.above()) || level.getFluidState(pos).is(FluidTags.LAVA)) return false;
        double floor = height(level, pos.below());
        return feet > 0 || floor > 0 && floor <= 1; // hàng rào cao 1.5 nên bị loại
    }
}
