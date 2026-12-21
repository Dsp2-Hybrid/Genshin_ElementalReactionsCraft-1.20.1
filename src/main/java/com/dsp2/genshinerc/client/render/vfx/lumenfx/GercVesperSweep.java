package com.dsp2.genshinerc.client.render.vfx.lumenfx;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import yesman.epicfight.client.particle.AbstractTrailParticle.TrailEdge;

import java.util.ArrayList;
import java.util.List;
import java.util.RandomAccess;

/** EF playback of the two closed /Game/GERC/VFX/Weapons/SlashTrail/VesperBloom ribbon profiles. */
final class GercVesperSweep {
    private static final double[][] BODY = {
            {-0.3950000, -0.0640000},
            {-0.3505351, 0.0148567},
            {-0.2259469, 0.0944762},
            {-0.0459119, 0.1467423},
            {0.1539119, 0.1561347},
            {0.3339469, 0.1266948},
            {0.4585350, 0.0767812},
            {0.5030000, 0.0260000},
            {0.4585349, -0.0159981},
            {0.3339469, -0.0511222},
            {0.1539118, -0.0847623},
            {-0.0459121, -0.1154236},
            {-0.2259471, -0.1311318},
            {-0.3505351, -0.1162479}
    };
    private static final double[][] ECHO = {
            {-0.0150000, -0.1840000},
            {0.0406497, -0.1486863},
            {0.1750000, -0.1200000},
            {0.3093503, -0.1147452},
            {0.3650000, -0.1360000},
            {0.3093503, -0.1713137},
            {0.1750000, -0.2000000},
            {0.0406497, -0.2052548}
    };

    private GercVesperSweep() {}

    private record Ring(Vec3[] vertices, float age, double distance) {}

    private static Ring ring(double[][] shape, Vec3 mid, Vec3 axis, Vec3 normal, float age, double arc) {
        Vec3[] points = new Vec3[shape.length];
        for (int i = 0; i < points.length; ++i) {
            points[i] = mid.add(axis.scale(shape[i][0])).add(normal.scale(shape[i][1]));
        }
        return new Ring(points, age, arc);
    }

    private static void vertex(VertexConsumer out, PoseStack.Pose pose, Vec3 eye, Ring ring, int index,
                               int layer, float opacity) {
        var point = ring.vertices[index % ring.vertices.length];
        // UV0: lifetime + azimuth. UV2.x is a signed short carrying physical arc length, not a light map.
        out.vertex(pose.pose(), (float)(point.x-eye.x), (float)(point.y-eye.y), (float)(point.z-eye.z))
                .color(1f, 1f, 1f, opacity).uv(layer + ring.age, (float)index/ring.vertices.length)
                .overlayCoords(0, 0).uv2((int)Math.min(32767, Math.round(512*ring.distance)), 0)
                .normal(pose.normal(), 0f, 1f, 0f).endVertex();
    }

    private static int connect(VertexConsumer out, PoseStack.Pose pose, Vec3 eye, Ring a, Ring b,
                               int layer, float opacity) {
        if (a == null) return 0;
        for (int i = 0; i < a.vertices.length; ++i) {
            vertex(out, pose, eye, a, i, layer, opacity);
            vertex(out, pose, eye, a, i+1, layer, opacity);
            vertex(out, pose, eye, b, i+1, layer, opacity);
            vertex(out, pose, eye, b, i, layer, opacity);
        }
        return a.vertices.length;
    }

    // Three short, tapered prisms. Their centres cross the rim and change sides in the swing frame;
    // a second texture ribbon on the blade cannot produce these silhouettes from a grazing angle.
    private static Ring comet(int lane, Vec3 pivot, Vec3 span, Vec3 normal, double depth,
                              double arc, float u, double time) {
        double phase = 2.39996 * lane - time * (.081 + lane * .013);
        double centre = .26 + .235*lane + .112*Math.sin(phase);
        double progress = (u - centre) / (lane == 1 ? .18 : .154) + .5;
        if (progress < 0 || progress > 1) return null;
        double roll = phase + (lane == 1 ? -1 : 1) * 2.48 * progress;
        double radial = lane == 1 ? .13 : .378;
        Vec3 location = pivot.add(span.scale(radial + .094*Math.cos(roll)))
                .add(normal.scale(depth * (.198*Math.sin(roll) + (lane == 1 ? -.105 : .103))));
        double swell = Math.sin(Math.PI*progress) * (.32 + .68*progress);
        Vec3 a = span.scale(.009 * swell), b = normal.scale(.007 * depth * swell);
        return new Ring(new Vec3[]{location.add(a), location.add(b), location.subtract(a), location.subtract(b)},
                (float)progress, arc);
    }

    private static void spark(Ring a, Ring b, int channel, double depth, PoseStack.Pose pose, VertexConsumer out,
                              Vec3 eye, float fade) {
        // Intersect the chosen point along the moving prism, not the nearest trajectory sample.
        double fraction = (.69 - a.age) / (b.age - a.age);
        Vec3 centre = a.vertices[0].lerp(a.vertices[2], .5).lerp(b.vertices[0].lerp(b.vertices[2], .5), fraction);
        Vec3 view = eye.subtract(centre).normalize();
        Vec3 axis = Math.abs(view.y) > .93 ? new Vec3(1,0,0) : new Vec3(0,1,0);
        double radius = Math.min(.114, .083*depth);
        Vec3 right = axis.cross(view).normalize().scale(radius), up = view.cross(right);
        GercSweptMesh.vertex(out, pose, eye, centre.subtract(right).subtract(up), channel, 0, 1, 1, 1, fade);
        GercSweptMesh.vertex(out, pose, eye, centre.subtract(right).add(up), channel, 1, 1, 1, 1, fade);
        GercSweptMesh.vertex(out, pose, eye, centre.add(right).add(up), channel + 1, 1, 1, 1, 1, fade);
        GercSweptMesh.vertex(out, pose, eye, centre.add(right).subtract(up), channel + 1, 0, 1, 1, 1, fade);
    }

    static int draw(List<TrailEdge> edges, float start, float end, float fade, GercSlashTrails.Sheet sheet,
                    PoseStack.Pose pose, VertexConsumer out, Vec3 eye, double time) {
        var path = edges instanceof RandomAccess ? edges : new ArrayList<>(edges);
        int steps = Mth.clamp((int)Math.ceil((end-start)*2), 24, 80);
        Vec3 lastMid = null, lastNormal = null;
        Ring body = null, echo = null;
        int count = 0;
        Ring[] comets = new Ring[3];
        int previousEdge = -1;
        double arc = 0;
        for (int i = 0; i <= steps; ++i) {
            float u = (float)i/steps;
            double sample = start + (end-start)*u;
            int left = Math.min(path.size()-2, (int)sample);
            var a = path.get(left);
            var b = path.get(left+1);
            for (int k = previousEdge + 1; previousEdge >= 0 && k < left; k++) {
                if (!GercSweptMesh.valid(path.get(k), path.get(k+1)) || !GercSweptMesh.continuous(path.get(k), path.get(k+1))) {
                    body = echo = null;
                    lastMid = lastNormal = null;
                    break;
                }
            }
            previousEdge = left;
            if (!GercSweptMesh.valid(a,b) || !GercSweptMesh.continuous(a,b)) {
                body = echo = null;
                lastMid = lastNormal = null;
                continue;
            }
            Vec3 root = a.start.lerp(b.start, sample-left);
            Vec3 tip = a.end.lerp(b.end, sample-left);
            Vec3 span = tip.subtract(root).scale(sheet.tip()-sheet.base());
            double length = span.length();
            if (length < .01) { body = echo = null; lastMid = lastNormal = null; continue; }
            Vec3 axis = span.scale(1/length);
            Vec3 mid = root.lerp(tip, sheet.base()).add(span.scale(.50));
            Vec3 travel = lastMid == null ? b.end.subtract(a.end) : mid.subtract(lastMid);
            if (lastMid != null && travel.length() > .54*length+.16) {
                body = echo = null; lastMid = lastNormal = null;
            }
            if (lastMid != null && travel.lengthSqr() < 1e-10) continue;
            if (lastMid == null) {
                arc = 0;
                java.util.Arrays.fill(comets, null);
                travel = b.end.subtract(a.end);
            }
            if (lastMid != null) arc += travel.length();
            Vec3 normal = axis.cross(travel);
            if (normal.lengthSqr() < 1e-8) {
                normal = lastNormal == null ? Vec3.ZERO : lastNormal.subtract(axis.scale(lastNormal.dot(axis)));
                if (normal.lengthSqr() < 1e-8)
                    normal = axis.cross(Math.abs(axis.y) < .85 ? new Vec3(0,1,0) : new Vec3(1,0,0));
            }
            normal = normal.normalize();
            if (lastNormal != null) {
                if (normal.dot(lastNormal) < 0) normal = normal.scale(-1);
                Vec3 blend = lastNormal.lerp(normal, .47);
                normal = blend.subtract(axis.scale(blend.dot(axis))).normalize();
            }
            double envelope = Math.sqrt(Math.max(0., Math.sin(Math.PI*u)));
            double phase = 4.23*arc - time*.137;
            double depth = Math.min(length, 2.35) * (.38+.62*envelope);
            Vec3 pivot = mid.add(normal.scale(.026*depth*Math.sin(phase)));
            Vec3 scale = span.scale(.55+.45*envelope);
            pivot = pivot.add(span.subtract(scale).scale(.32));
            Ring next = ring(BODY, pivot, scale, normal.scale(depth), u, arc);
            count += connect(out,pose,eye,body,next,10,fade);
            body = next;
            // Shorter independent wake: precess about the blade with a different rate and radius.
            float v = (u-.30f)/.70f;
            if (v >= 0) {
                double swirl = phase*.79 + .62;
                Vec3 center = pivot.add(normal.scale(depth*(.15+.22*Math.cos(swirl))))
                        .add(span.scale(.056*Math.sin(swirl)));
                Ring wake = ring(ECHO, center, scale, normal.scale(depth), v, arc);
                count += connect(out,pose,eye,echo,wake,12,fade);
                echo = wake;
            }
            for (int k = 0; k < comets.length; k++) {
                Ring head = comet(k, pivot, scale, normal, depth, arc, u, time);
                if (head != null) count += connect(out, pose, eye, comets[k], head, k == 1 ? 18 : 16, fade);
                if (head != null && comets[k] != null && comets[k].age < .69 && head.age >= .69) {
                    spark(comets[k], head, k == 1 ? 22 : 20, depth, pose, out, eye, fade * (float)envelope);
                    count++;
                }
                comets[k] = head;
            }
            lastNormal = normal;
            lastMid = mid;
        }
        return count;
    }
}
