package com.dsp2.genshinerc.common.core.reaction;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.Shapes;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.PriorityQueue;
import java.util.UUID;

final class HyperbloomFlight {
    private static final double SPEED = 0.62;
    private static final double RADIUS = 0.20;
    private static final double GRID = 0.80;
    private static final double EPSILON = 1.0e-7;
    private static final int SEARCH_LIMIT = 220;
    private static final int[][] DIRECTIONS = {
            {1, 0, 0}, {-1, 0, 0}, {0, 0, 1}, {0, 0, -1}, {0, 1, 0}, {0, -1, 0},
            {1, 0, 1}, {1, 0, -1}, {-1, 0, 1}, {-1, 0, -1},
            {1, 1, 0}, {-1, 1, 0}, {0, 1, 1}, {0, 1, -1},
            {1, -1, 0}, {-1, -1, 0}, {0, -1, 1}, {0, -1, -1}
    };

    record Hit(Vec3 location) {}
    private record Route(List<Vec3> points, double length) {}
    private record GridPoint(int x, int y, int z) {}
    private record Node(GridPoint cell, Vec3 point, @Nullable Node parent, double length, double score) {}

    private enum IdleMode { ORBIT, SEEK_SURFACE }

    private final RandomSource random;
    private final ArrayDeque<Vec3> route = new ArrayDeque<>();
    private Vec3 orbitCenter;
    private Vec3 plannedPosition;
    @Nullable private UUID nearestId;
    @Nullable private UUID followedId;
    @Nullable private Vec3 surfaceGoal;
    @Nullable private IdleMode idle;
    private int nextPlan;
    private double orbitPhase;

    HyperbloomFlight(int seed, Vec3 origin) {
        random = RandomSource.create(seed);
        orbitCenter = origin;
        plannedPosition = origin;
    }

    Vec3 next(ServerLevel level, Vec3 from, @Nullable Entity attacker, @Nullable UUID owner, int age, double range) {
        double radius = Math.max(0.0, range);
        List<LivingEntity> candidates = new ArrayList<>(level.getEntitiesOfClass(LivingEntity.class,
                new AABB(from, from).inflate(radius),
                target -> validTarget(target, attacker, owner)
                        && target.getBoundingBox().getCenter().distanceToSqr(from) <= radius * radius));
        candidates.sort(Comparator.comparingDouble((LivingEntity target) -> target.getBoundingBox().getCenter().distanceToSqr(from))
                .thenComparingInt(Entity::getId));

        if (candidates.isEmpty()) {
            if (nearestId != null || idle == null) beginIdle(level, from, radius);
            nearestId = null;
            followedId = null;
            route.clear();
            return idleStep(level, from);
        }

        idle = null;
        LivingEntity nearest = candidates.get(0);
        LivingEntity followed = null;
        for (LivingEntity candidate : candidates) {
            if (candidate.getUUID().equals(followedId)) {
                followed = candidate;
                break;
            }
        }

        boolean changed = !Objects.equals(nearestId, nearest.getUUID());
        boolean targetMoved = followed != null
                && followed.getBoundingBox().getCenter().distanceToSqr(plannedPosition) > 0.45 * 0.45;
        boolean blocked = !route.isEmpty() && !clear(level, from, stepToward(from, route.peekFirst()));
        if (changed || blocked || (followedId != null && followed == null)
                || (age >= nextPlan && (route.isEmpty() || targetMoved || !Objects.equals(nearestId, followedId)))) {
            nearestId = nearest.getUUID();
            followed = plan(level, from, candidates, age);
        }

        if (!route.isEmpty()) {
            if (followed != null && route.size() == 1) {
                Vec3 destination = followed.getBoundingBox().getCenter();
                if (clear(level, from, destination)) {
                    route.removeLast();
                    route.addLast(destination);
                }
            }

            while (!route.isEmpty() && from.distanceToSqr(route.peekFirst()) <= EPSILON) route.removeFirst();
            if (!route.isEmpty()) {
                Vec3 waypoint = route.getFirst();
                Vec3 step = stepToward(from, waypoint);
                if (step.distanceToSqr(waypoint) <= EPSILON) route.removeFirst();
                return step;
            }
        }

        return localStep(level, from, nearest.getBoundingBox().getCenter().subtract(from));
    }

    @Nullable
    private LivingEntity plan(ServerLevel level, Vec3 from, List<LivingEntity> candidates, int age) {
        route.clear();
        followedId = null;
        nextPlan = age + 5;

        double maximumLength = Math.max(6.0, SPEED * (DendroCoreEntity.FLIGHT_TICKS - age) + 2.0);
        for (int i = 0; i < Math.min(4, candidates.size()); i++) {
            LivingEntity candidate = candidates.get(i);
            Vec3 destination = candidate.getBoundingBox().getCenter();
            if (destination.distanceTo(from) > maximumLength) continue;

            List<Route> options = routes(level, from, destination, maximumLength);
            if (options.isEmpty()) continue;

            options.sort(Comparator.comparingDouble(Route::length));
            double maximumAlternative = options.get(0).length() * 1.30 + 0.60;
            int choices = 1;
            while (choices < options.size() && options.get(choices).length() <= maximumAlternative) choices++;

            route.addAll(options.get(random.nextInt(choices)).points());
            followedId = candidate.getUUID();
            plannedPosition = destination;
            return candidate;
        }
        return null;
    }

    private static List<Route> routes(ServerLevel level, Vec3 from, Vec3 goal, double budget) {
        List<Route> routes = new ArrayList<>();
        Vec3 displacement = goal.subtract(from);
        double distance = displacement.length();

        addRoute(level, from, List.of(goal), budget, routes);
        if (distance < 1.0) return routes;

        Vec3 forward = displacement.scale(1.0 / distance);
        Vec3 horizontal = forward.cross(new Vec3(0.0, 1.0, 0.0)).normalize();
        if (horizontal.lengthSqr() <= EPSILON) horizontal = new Vec3(1.0, 0.0, 0.0);
        Vec3 vertical = horizontal.cross(forward).normalize();

        double[] offsets = {0.85, 1.65, 2.75, 4.25};
        for (double offset : offsets) {
            if (routes.size() >= 8) break;
            for (int i = 0; i < 8; i++) {
                double angle = i * Math.PI / 4.0;
                Vec3 lateral = horizontal.scale(Math.cos(angle) * offset)
                        .add(vertical.scale(Math.sin(angle) * offset));
                Vec3 first = from.add(displacement.scale(0.23)).add(lateral);
                Vec3 last = from.add(displacement.scale(0.77)).add(lateral);
                addRoute(level, from, List.of(first, last, goal), budget, routes);
            }
        }

        if (routes.isEmpty()) gridRoutes(level, from, goal, budget, routes);
        return routes;
    }

    private static void addRoute(ServerLevel level, Vec3 from, List<Vec3> points,
                                 double budget, List<Route> routes) {
        double distance = 0.0;
        Vec3 previous = from;
        for (Vec3 point : points) {
            distance += point.distanceTo(previous);
            previous = point;
        }
        if (distance > budget) return;

        previous = from;
        for (Vec3 point : points) {
            if (!clear(level, previous, point)) return;
            previous = point;
        }
        routes.add(new Route(points, distance));
    }

    private static void gridRoutes(ServerLevel level, Vec3 from, Vec3 goal, double budget, List<Route> routes) {
        GridPoint start = new GridPoint(0, 0, 0);
        PriorityQueue<Node> open = new PriorityQueue<>(Comparator.comparingDouble(Node::score));
        Map<GridPoint, Double> best = new HashMap<>();
        open.add(new Node(start, from, null, 0.0, from.distanceTo(goal)));
        best.put(start, 0.0);

        int expanded = 0;
        while (!open.isEmpty() && expanded < SEARCH_LIMIT && routes.size() < 4) {
            Node current = open.remove();
            if (current.length() > best.getOrDefault(current.cell(), Double.POSITIVE_INFINITY) + EPSILON) continue;
            expanded++;

            double tail = current.point().distanceTo(goal);
            if (current.parent() != null && tail <= 4.5 && current.length() + tail <= budget
                    && clear(level, current.point(), goal)) {
                ArrayDeque<Vec3> points = new ArrayDeque<>();
                for (Node node = current; node.parent() != null; node = node.parent()) points.addFirst(node.point());
                points.addLast(goal);
                List<Vec3> simplified = simplify(level, from, new ArrayList<>(points));
                if (routes.stream().noneMatch(route -> route.points().equals(simplified))) {
                    addRoute(level, from, simplified, budget, routes);
                }
            }

            for (int[] direction : DIRECTIONS) {
                GridPoint cell = new GridPoint(current.cell().x() + direction[0],
                        current.cell().y() + direction[1], current.cell().z() + direction[2]);
                Vec3 point = from.add(cell.x() * GRID, cell.y() * GRID, cell.z() * GRID);
                double length = current.length() + current.point().distanceTo(point);
                double distance = point.distanceTo(goal);
                if (length + distance > budget || length >= best.getOrDefault(cell, Double.POSITIVE_INFINITY)
                        || !clear(level, current.point(), point)) continue;

                best.put(cell, length);
                open.add(new Node(cell, point, current, length, length + distance * 1.08));
            }
        }
    }

    private static List<Vec3> simplify(ServerLevel level, Vec3 from, List<Vec3> points) {
        List<Vec3> result = new ArrayList<>();
        int first = 0;
        while (first < points.size()) {
            int best = first;
            for (int i = points.size() - 1; i > first; i--) {
                if (clear(level, from, points.get(i))) {
                    best = i;
                    break;
                }
            }
            from = points.get(best);
            result.add(from);
            first = best + 1;
        }
        return result;
    }

    private void beginIdle(ServerLevel level, Vec3 from, double range) {
        orbitCenter = from;
        orbitPhase = random.nextDouble() * Math.PI * 2.0;
        idle = random.nextBoolean() ? IdleMode.ORBIT : IdleMode.SEEK_SURFACE;
        surfaceGoal = null;
        if (idle != IdleMode.SEEK_SURFACE) return;

        double reach = Mth.clamp(range, 5.0, 16.0);
        for (int i = 0; i < 28; i++) {
            double yaw = random.nextDouble() * Math.PI * 2.0;
            double vertical = i < 10 ? -0.35 - random.nextDouble() * 0.6 : random.nextDouble() * 1.8 - 0.9;
            Vec3 vector = new Vec3(Math.cos(yaw), vertical, Math.sin(yaw)).normalize();
            Vec3 destination = from.add(vector.scale(reach));
            if (hasSurface(level, from, destination)) {
                surfaceGoal = destination;
                return;
            }
        }
        surfaceGoal = from.add(0.0, -Math.max(16.0, from.y - level.getMinBuildHeight() + 1.0), 0.0);
    }

    private Vec3 idleStep(ServerLevel level, Vec3 from) {
        if (idle == IdleMode.SEEK_SURFACE && surfaceGoal != null) return stepToward(from, surfaceGoal);

        orbitPhase += 0.25;
        Vec3 waypoint = orbitCenter.add(Math.cos(orbitPhase) * 1.55,
                0.70 + Math.sin(orbitPhase * 0.6) * 0.42, Math.sin(orbitPhase) * 1.55);
        return localStep(level, from, waypoint.subtract(from));
    }

    private static Vec3 localStep(ServerLevel level, Vec3 from, Vec3 heading) {
        if (heading.lengthSqr() <= EPSILON) return from;

        Vec3 direct = from.add(heading.normalize().scale(Math.min(SPEED, heading.length())));
        if (clear(level, from, direct)) return direct;

        Vec3 best = from;
        double bestScore = Double.NEGATIVE_INFINITY;
        for (int[] direction : DIRECTIONS) {
            Vec3 vector = new Vec3(direction[0], direction[1], direction[2]).normalize();
            Vec3 point = from.add(vector.scale(SPEED * 0.8));
            double score = vector.dot(heading.normalize());
            if (score <= bestScore || !clear(level, from, point)) continue;
            best = point;
            bestScore = score;
        }
        return best;
    }

    private static Vec3 stepToward(Vec3 from, Vec3 destination) {
        Vec3 offset = destination.subtract(from);
        double length = offset.length();
        return length <= SPEED ? destination : from.add(offset.scale(SPEED / length));
    }

    static boolean validTarget(LivingEntity target, @Nullable Entity attacker, @Nullable UUID owner) {
        return !(target instanceof Player) && !target.getUUID().equals(owner) && ReactionTargets.isEnemy(attacker, target);
    }

    static boolean clearSight(ServerLevel level, Entity missile, Vec3 from, Vec3 to) {
        return from.distanceToSqr(to) <= EPSILON
                || level.clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, missile))
                        .getType() == HitResult.Type.MISS;
    }

    @Nullable
    static Hit firstHit(ServerLevel level, Vec3 from, Vec3 to, @Nullable Entity attacker, @Nullable UUID owner) {
        double obstruction = firstObstruction(level, from, to);
        double entityHit = Double.POSITIVE_INFINITY;
        AABB sweep = new AABB(from, to).inflate(RADIUS + 0.001);

        for (LivingEntity target : level.getEntitiesOfClass(LivingEntity.class, sweep,
                entity -> validTarget(entity, attacker, owner))) {
            double time = clipTime(target.getBoundingBox().inflate(RADIUS), from, to);
            if (time < entityHit) entityHit = time;
        }

        if (obstruction <= 1.0 && obstruction <= entityHit + EPSILON) {
            return new Hit(from.lerp(to, Math.max(0.0, obstruction - 1.0e-4)));
        }
        return entityHit <= 1.0 ? new Hit(from.lerp(to, entityHit)) : null;
    }

    private static boolean clear(ServerLevel level, Vec3 from, Vec3 to) {
        return !hasSurface(level, from, to);
    }

    private static boolean hasSurface(ServerLevel level, Vec3 from, Vec3 to) {
        int segments = Math.max(1, Mth.ceil(from.distanceTo(to) / 1.35));
        Vec3 previous = from;
        for (int i = 1; i <= segments; i++) {
            Vec3 point = from.lerp(to, i / (double) segments);
            if (firstObstruction(level, previous, point) <= 1.0) return true;
            previous = point;
        }
        return false;
    }

    private static double firstObstruction(ServerLevel level, Vec3 from, Vec3 to) {
        AABB sweep = new AABB(from, to).inflate(RADIUS + EPSILON);
        BlockPos low = BlockPos.containing(sweep.minX, sweep.minY - 1.0, sweep.minZ);
        BlockPos high = BlockPos.containing(sweep.maxX, sweep.maxY, sweep.maxZ);
        double earliest = Double.POSITIVE_INFINITY;

        for (BlockPos pos : BlockPos.betweenClosed(low, high)) {
            if (!level.hasChunkAt(pos) || !level.getWorldBorder().isWithinBounds(pos)
                    || level.isOutsideBuildHeight(pos)) {
                earliest = Math.min(earliest, clipTime(new AABB(pos).inflate(RADIUS), from, to));
                continue;
            }

            var state = level.getBlockState(pos);
            if (state.isAir()) continue;
            var shape = state.is(Blocks.POWDER_SNOW) ? Shapes.block() : state.getCollisionShape(level, pos);
            for (AABB part : shape.toAabbs()) {
                AABB expanded = part.move(pos.getX(), pos.getY(), pos.getZ()).inflate(RADIUS);
                earliest = Math.min(earliest, clipTime(expanded, from, to));
            }

            var fluid = state.getFluidState();
            if (!fluid.isEmpty()) {
                double height = fluid.getHeight(level, pos);
                if (height > 0.0) {
                    AABB volume = new AABB(pos.getX(), pos.getY(), pos.getZ(),
                            pos.getX() + 1.0, pos.getY() + height, pos.getZ() + 1.0).inflate(RADIUS);
                    earliest = Math.min(earliest, clipTime(volume, from, to));
                }
            }

            if (earliest <= 0.0) return 0.0;
        }
        return earliest;
    }

    private static double clipTime(AABB box, Vec3 from, Vec3 to) {
        double near = 0.0;
        double far = 1.0;

        for (int axis = 0; axis < 3; axis++) {
            double start = axis == 0 ? from.x : axis == 1 ? from.y : from.z;
            double end = axis == 0 ? to.x : axis == 1 ? to.y : to.z;
            double low = axis == 0 ? box.minX : axis == 1 ? box.minY : box.minZ;
            double high = axis == 0 ? box.maxX : axis == 1 ? box.maxY : box.maxZ;
            double delta = end - start;

            if (Math.abs(delta) <= EPSILON) {
                if (start < low || start > high) return Double.POSITIVE_INFINITY;
                continue;
            }

            double a = (low - start) / delta;
            double b = (high - start) / delta;
            near = Math.max(near, Math.min(a, b));
            far = Math.min(far, Math.max(a, b));
            if (near > far) return Double.POSITIVE_INFINITY;
        }

        return near;
    }
}
