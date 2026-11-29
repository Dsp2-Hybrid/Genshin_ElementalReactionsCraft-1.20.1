package com.dsp2.genshinerc.common.core.element.apply.probe;

import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import yesman.epicfight.api.utils.math.OpenMatrix4f;

import java.util.ArrayList;
import java.util.List;

public final class SwingVolume {
    private static final double MARGIN = 0.55;
    private static final double EPS = 1.0e-8;
    private static final Vec3 X = new Vec3(1.0, 0.0, 0.0);
    private static final Vec3 Y = new Vec3(0.0, 1.0, 0.0);
    private static final Vec3 Z = new Vec3(0.0, 0.0, 1.0);

    public final Vec3 worldCenter;
    public final double radius;
    private final AABB bounds;
    private final OpenMatrix4f inverse;
    private final double cx, cy, cz, hx, hy, hz;
    private final List<Axis> axes;

    private record Axis(double x, double y, double z, double extent) {}

    public SwingVolume(OpenMatrix4f world, double cx, double cy, double cz, double hx, double hy, double hz) {
        this.cx = cx;
        this.cy = cy;
        this.cz = cz;
        inverse = new OpenMatrix4f(world).invert();
        worldCenter = transform(world, new Vec3(cx, cy, cz));

        Vec3 origin = transform(world, Vec3.ZERO);
        Vec3 dx = transform(world, X).subtract(origin);
        Vec3 dy = transform(world, Y).subtract(origin);
        Vec3 dz = transform(world, Z).subtract(origin);
        this.hx = Math.abs(hx) + MARGIN / Math.max(0.05, dx.length());
        this.hy = Math.abs(hy) + MARGIN / Math.max(0.05, dy.length());
        this.hz = Math.abs(hz) + MARGIN / Math.max(0.05, dz.length());

        Vec3 ex = dx.scale(this.hx);
        Vec3 ey = dy.scale(this.hy);
        Vec3 ez = dz.scale(this.hz);
        double rx = Math.abs(ex.x) + Math.abs(ey.x) + Math.abs(ez.x);
        double ry = Math.abs(ex.y) + Math.abs(ey.y) + Math.abs(ez.y);
        double rz = Math.abs(ex.z) + Math.abs(ey.z) + Math.abs(ez.z);
        radius = Math.sqrt(rx * rx + ry * ry + rz * rz);
        bounds = new AABB(worldCenter, worldCenter).inflate(rx + EPS, ry + EPS, rz + EPS);

        var separating = new ArrayList<Axis>(12);
        addAxis(separating, dy.cross(dz), ex, ey, ez);
        addAxis(separating, dz.cross(dx), ex, ey, ez);
        addAxis(separating, dx.cross(dy), ex, ey, ez);
        Vec3[] edges = {dx, dy, dz};
        for (Vec3 edge : edges) {
            addAxis(separating, edge.cross(X), ex, ey, ez);
            addAxis(separating, edge.cross(Y), ex, ey, ez);
            addAxis(separating, edge.cross(Z), ex, ey, ez);
        }
        axes = List.copyOf(separating);
    }

    public AABB bounds() {
        return bounds;
    }

    public boolean contains(double x, double y, double z) {
        Vec3 local = OpenMatrix4f.transform(inverse, new Vec3(-x, y, -z));
        return Math.abs(local.x - cx) <= hx + EPS
                && Math.abs(local.y - cy) <= hy + EPS
                && Math.abs(local.z - cz) <= hz + EPS;
    }

    public boolean intersects(AABB box) {
        if (!bounds.intersects(box)) return false;

        double x = (box.minX + box.maxX) * 0.5 - worldCenter.x;
        double y = (box.minY + box.maxY) * 0.5 - worldCenter.y;
        double z = (box.minZ + box.maxZ) * 0.5 - worldCenter.z;
        double bx = (box.maxX - box.minX) * 0.5;
        double by = (box.maxY - box.minY) * 0.5;
        double bz = (box.maxZ - box.minZ) * 0.5;

        for (Axis axis : axes) {
            double distance = Math.abs(x * axis.x + y * axis.y + z * axis.z);
            double projected = bx * Math.abs(axis.x) + by * Math.abs(axis.y) + bz * Math.abs(axis.z);
            if (distance > axis.extent + projected + EPS) return false;
        }
        return true;
    }

    private static Vec3 transform(OpenMatrix4f matrix, Vec3 point) {
        Vec3 transformed = OpenMatrix4f.transform(matrix, point);
        return new Vec3(-transformed.x, transformed.y, -transformed.z);
    }

    private static void addAxis(List<Axis> axes, Vec3 axis, Vec3 ex, Vec3 ey, Vec3 ez) {
        double length = axis.length();
        if (length <= EPS) return;
        Vec3 n = axis.scale(1.0 / length);
        double extent = Math.abs(n.dot(ex)) + Math.abs(n.dot(ey)) + Math.abs(n.dot(ez));
        axes.add(new Axis(n.x, n.y, n.z, extent));
    }
}
