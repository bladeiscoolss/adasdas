package com.enderdev.automine;

import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.Set;

/** Finds blocks to mine and walkable routes to them. */
final class Navigator {
    private static final double REACH = 4.4;
    private static final int MAX_NODES = 600;

    private static final Set<Block> WANTED = Set.of(
            Blocks.STONE, Blocks.COBBLESTONE, Blocks.COAL_ORE, Blocks.DEEPSLATE_COAL_ORE);
    private static final Set<Block> HAZARDS = Set.of(
            Blocks.FIRE, Blocks.SOUL_FIRE, Blocks.COBWEB, Blocks.SWEET_BERRY_BUSH,
            Blocks.POWDER_SNOW, Blocks.MAGMA_BLOCK, Blocks.CAMPFIRE, Blocks.SOUL_CAMPFIRE,
            Blocks.CACTUS);

    /** A wanted block that is not under your feet and has no water or lava next to it. */
    static boolean isSafeTarget(Level level, LocalPlayer player, BlockPos pos) {
        return isSafeTarget(level, player.blockPosition(), pos);
    }

    private static boolean isSafeTarget(Level level, BlockPos feet, BlockPos pos) {
        if (!WANTED.contains(level.getBlockState(pos).getBlock()) || pos.getY() < feet.getY()) {
            return false;
        }
        for (Direction side : Direction.values()) {
            if (!level.getFluidState(pos.relative(side)).isEmpty()) {
                return false;
            }
        }
        return true;
    }

    static boolean canMine(Level level, LocalPlayer player, Vec3 eye, BlockPos pos) {
        return isSafeTarget(level, player, pos) && aimPoint(level, player, eye, pos) != null;
    }

    /** A visible point on the block within reach, or null. */
    static Vec3 aimPoint(Level level, LocalPlayer player, Vec3 eye, BlockPos pos) {
        Vec3 center = Vec3.atCenterOf(pos);
        List<Vec3> points = new ArrayList<>();
        points.add(center);
        for (Direction side : Direction.values()) {
            points.add(center.add(side.getStepX() * 0.45, side.getStepY() * 0.45, side.getStepZ() * 0.45));
        }
        for (Vec3 point : points) {
            if (eye.distanceTo(point) > REACH) {
                continue;
            }
            // Extend slightly past the point so the ray actually enters the block.
            Vec3 end = point.add(point.subtract(eye).normalize().scale(0.1));
            if (pos.equals(clip(level, player, eye, end))) {
                return point;
            }
        }
        return null;
    }

    static BlockPos blockInCrosshair(Level level, LocalPlayer player) {
        Vec3 eye = player.getEyePosition();
        return clip(level, player, eye, eye.add(player.getLookAngle().scale(REACH)));
    }

    private static BlockPos clip(Level level, LocalPlayer player, Vec3 from, Vec3 to) {
        BlockHitResult hit = level.clip(new ClipContext(
                from, to, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, player));
        return hit.getType() == HitResult.Type.MISS ? null : hit.getBlockPos();
    }

    /** Coal first, then whatever is closest. Looks from feet level up to 3 above. */
    static BlockPos nearestTarget(Level level, LocalPlayer player, BlockPos feet, Vec3 eye,
                                  Set<BlockPos> skipped) {
        BlockPos best = null;
        double bestScore = Double.MAX_VALUE;
        for (int x = -4; x <= 4; x++) {
            for (int y = 0; y <= 3; y++) {
                for (int z = -4; z <= 4; z++) {
                    BlockPos pos = feet.offset(x, y, z);
                    if (skipped.contains(pos) || !isSafeTarget(level, feet, pos)) {
                        continue;
                    }
                    Block block = level.getBlockState(pos).getBlock();
                    boolean coal = block == Blocks.COAL_ORE || block == Blocks.DEEPSLATE_COAL_ORE;
                    double score = eye.distanceTo(Vec3.atCenterOf(pos)) - (coal ? 10 : 0);
                    if (score < bestScore && aimPoint(level, player, eye, pos) != null) {
                        best = pos;
                        bestScore = score;
                    }
                }
            }
        }
        return best;
    }

    /** Breadth-first search to the closest standing spot that has something to mine. */
    static List<BlockPos> findPath(Level level, LocalPlayer player, Set<BlockPos> skipped) {
        BlockPos start = player.blockPosition();
        Map<BlockPos, BlockPos> cameFrom = new HashMap<>();
        Queue<BlockPos> queue = new ArrayDeque<>();
        cameFrom.put(start, start);
        queue.add(start);
        double eyeHeight = player.getEyeY() - player.getY();

        while (!queue.isEmpty() && cameFrom.size() < MAX_NODES) {
            BlockPos here = queue.remove();
            Vec3 eye = new Vec3(here.getX() + 0.5, here.getY() + eyeHeight, here.getZ() + 0.5);
            if (!here.equals(start) && !skipped.contains(here)
                    && nearestTarget(level, player, here, eye, skipped) != null) {
                List<BlockPos> route = new ArrayList<>();
                for (BlockPos p = here; !p.equals(start); p = cameFrom.get(p)) {
                    route.add(p);
                }
                Collections.reverse(route);
                return route;
            }
            for (Direction side : Direction.Plane.HORIZONTAL) {
                BlockPos next = step(level, here, here.relative(side));
                if (next != null && !cameFrom.containsKey(next)) {
                    cameFrom.put(next, here);
                    queue.add(next);
                }
            }
        }
        return List.of();
    }

    /** Where you end up walking into a column: level, one up, or up to two down. */
    private static BlockPos step(Level level, BlockPos from, BlockPos side) {
        if (canStand(level, side)) {
            return side;
        }
        if (canStand(level, side.above()) && isOpen(level, from.above(2))) {
            return side.above();
        }
        if (isOpen(level, side) && isOpen(level, side.above())) {
            if (canStand(level, side.below())) {
                return side.below();
            }
            if (isOpen(level, side.below()) && canStand(level, side.below(2))) {
                return side.below(2);
            }
        }
        return null;
    }

    private static boolean canStand(Level level, BlockPos feet) {
        BlockPos below = feet.below();
        BlockState floor = level.getBlockState(below);
        return isOpen(level, feet) && isOpen(level, feet.above())
                && !HAZARDS.contains(floor.getBlock())
                && !floor.getCollisionShape(level, below).isEmpty();
    }

    private static boolean isOpen(Level level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        return level.getFluidState(pos).isEmpty()
                && !HAZARDS.contains(state.getBlock())
                && state.getCollisionShape(level, pos).isEmpty();
    }
}
