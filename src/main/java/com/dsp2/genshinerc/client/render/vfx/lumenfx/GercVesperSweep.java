package com.dsp2.genshinerc.client.render.vfx.lumenfx;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.world.phys.Vec3;

import java.util.List;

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

    private record Ring(Vec3[] vertices, float age, double distance, float side) {}

    private static Ring ring(double[][] shape, Vec3 mid, Vec3 axis, Vec3 normal, float age, double arc, float side) {
        Vec3[] points = new Vec3[shape.length];
        for (int i = 0; i < points.length; ++i) {
            points[i] = mid.add(axis.scale(shape[i][0])).add(normal.scale(shape[i][1]));
        }
        return new Ring(points, age, arc, side);
    }

    private static void vertex(VertexConsumer out, PoseStack.Pose pose, Vec3 eye, Ring ring, int index,
                               int layer, float opacity) {
        var point = ring.vertices[index % ring.vertices.length];
        // UV0: lifetime + azimuth. UV2.x is a signed short carrying scale-normalized arc length, not a light map.
        out.vertex(pose.pose(), (float)(point.x-eye.x), (float)(point.y-eye.y), (float)(point.z-eye.z))
                .color(ring.side, 1f, 1f, opacity).uv(layer + ring.age, (float)index/ring.vertices.length)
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

    // Shrink only the inside of a bend where the inner rail is about to turn back.
    // Matching the two motion vectors is more robust than an angle-only rule near the hilt.
    private static double[] widths(List<GercBladePath.Point> points, double blade, double length) {
        int last=points.size()-1;
        double[] limits=new double[last+1];
        double reach=Math.min(1.,Math.sqrt(length/(.82*blade)));
        for (int i=0;i<=last;i++) {
            var a=points.get(Math.max(0,i-3));var b=points.get(Math.min(last,i+3));
            Vec3 outer=b.at(.97).subtract(a.at(.97));
            Vec3 turn=b.span().subtract(a.span());
            double slope=outer.dot(turn)/Math.max(1.e-9,outer.lengthSqr());
            // At most 85% of the local radius; retain a legible narrow core for a sheathing flick.
            limits[i]=Math.min(.18+.66*reach,Math.max(.13,.85/Math.max(1.,slope)));
        }
        // Propagate restrictions both ways: a one-sample pinch should not become a sharp notch.
        for(int i=1;i<=last;i++) limits[i]=Math.min(limits[i],limits[i-1]+.028);
        for(int i=last-1;i>=0;i--) limits[i]=Math.min(limits[i],limits[i+1]+.028);
        return limits;
    }

    private static void point(VertexConsumer out, PoseStack.Pose pose, Vec3 eye, Vec3 p,
                              int layer, double size, float opacity) {
        Vec3 view=eye.subtract(p).normalize();
        Vec3 right=(Math.abs(view.y)>.94 ? new Vec3(1,0,0) : new Vec3(0,1,0)).cross(view).normalize().scale(size);
        Vec3 up=view.cross(right);
        GercSweptMesh.vertex(out,pose,eye,p.subtract(right).subtract(up),layer,0,1,1,1,opacity);
        GercSweptMesh.vertex(out,pose,eye,p.subtract(right).add(up),layer,1,1,1,1,opacity);
        GercSweptMesh.vertex(out,pose,eye,p.add(right).add(up),layer+1,1,1,1,1,opacity);
        GercSweptMesh.vertex(out,pose,eye,p.add(right).subtract(up),layer+1,0,1,1,1,opacity);
    }

    // Lit miniatures sit outside the lip. The view and light affect shading, not their positions.
    private static int planet(VertexConsumer out, PoseStack.Pose pose, Vec3 eye, Vec3 centre,
                              Vec3 light, double radius, float alpha, boolean amber) {
        Vec3 view=eye.subtract(centre).normalize();
        Vec3 right=(Math.abs(view.y)>.94 ? new Vec3(1,0,0) : new Vec3(0,1,0)).cross(view).normalize();
        Vec3 up=view.cross(right);
        Vec3 direction=light.subtract(centre);
        Vec3 across=direction.subtract(view.scale(direction.dot(view)));
        if (across.lengthSqr()<1.e-6) across=right;
        Vec3 sun=across.normalize().subtract(view.scale(.32)).normalize();
        Vec3[] rim=new Vec3[14];
        for (int i=0;i<rim.length;i++) {
            double a=2*Math.PI*i/rim.length;
            rim[i]=right.scale(Math.cos(a)).add(up.scale(Math.sin(a)));
        }
        Vec3[] last=null;
        for (int band=0;band<=4;band++) {
            double a=band*Math.PI/8;
            Vec3[] next=new Vec3[rim.length];
            for (int i=0;i<rim.length;i++) next[i]=view.scale(Math.cos(a)).add(rim[i].scale(Math.sin(a)));
            if (last!=null) for (int i=0;i<rim.length;i++) {
                int k=(i+1)%rim.length;
                for (Vec3 n : new Vec3[]{last[i],last[k],next[k],next[i]}) {
                    float sunward=(float)Math.max(0,n.dot(sun)), edge=(float)(1.-Math.max(0,n.dot(view)));
                    GercSweptMesh.vertex(out,pose,eye,centre.add(n.scale(radius)),24,edge,sunward,amber?1:0,1,alpha);
                }
            }
            last=next;
        }
        return 4*rim.length;
    }

    private static int satellites(List<GercBladePath.Point> points, Vec3[] normals, double origin,
                                  PoseStack.Pose pose, VertexConsumer out, Vec3 eye, double time, float fade) {
        int last=points.size()-1;
        double length=points.get(last).distance();
        double scale=Math.min(2.,points.get(last/2).span().length());
        double spacing=Math.max(.18,.34*scale);
        int first=(int)Math.ceil(origin/spacing-.35), count=0;
        Vec3 prior=null;
        for (int n=first; n<first+11; n++) {
            double d=(n+.35)*spacing-origin;
            if (d>=length) break;
            double u=Math.max(0,d/length), t=u*last;
            int k=Math.min(last-1,(int)t);
            var a=points.get(k);var b=points.get(k+1);
            Vec3 span=a.span().lerp(b.span(),t-k);
            Vec3 normal=normals[k].lerp(normals[k+1],t-k).normalize();
            double phase=n*2.39+time*.047;
            float alpha=fade*(float)Math.min(1.,Math.sin(Math.PI*u)*2.1);
            Vec3 lip=a.at(.955).lerp(b.at(.955),t-k);
            Vec3 star=lip.add(span.scale(.043+.054*Math.sin(n*4.1)))
                    .add(normal.scale(scale*(.13*Math.sin(.87*n+time*.043)+.044*Math.sin(phase))));
            if (prior!=null && n%3!=0 && star.distanceTo(prior)<1.86*spacing) {
                Vec3 w=star.subtract(prior).cross(eye.subtract(star)).normalize().scale(.0045);
                GercSweptMesh.vertex(out,pose,eye,prior.subtract(w),3,0,1,1,1,alpha);
                GercSweptMesh.vertex(out,pose,eye,prior.add(w),3,1,1,1,1,alpha);
                GercSweptMesh.vertex(out,pose,eye,star.add(w),3,1,1,1,1,alpha);
                GercSweptMesh.vertex(out,pose,eye,star.subtract(w),3,0,1,1,1,alpha);
                count++;
            }
            point(out,pose,eye,star,4,Math.min(.113,scale*.069)*(.83+.17*Math.sin(phase*1.7)),alpha);
            prior=star;count++;
            if (n%4==1) {
                Vec3 planet=lip.add(span.scale(.047+.074*Math.sin(phase)))
                        .add(normal.scale(scale*(.166+.056*Math.cos(phase))*(n%8==1 ? -1 : 1)));
                count+=planet(out,pose,eye,planet,lip,scale*(.025+.007*Math.sin(n*1.53)),alpha,n%8!=1);
            }
            for (int i=0;i<3;i++) {
                double orbit=phase+i*2.094+time*.051;
                Vec3 p=lip.add(span.scale(-.083+.132*Math.sin(orbit)))
                        .add(normal.scale(scale*(.19+.047*i)*Math.cos(orbit)));
                point(out,pose,eye,p,i==1?30:14,(.012+i*.006)*scale,alpha*.67f);count++;
            }
        }
        return count;
    }

    static int draw(List<GercBladePath.Stroke> strokes, float fade, PoseStack.Pose pose,
                    VertexConsumer out, Vec3 eye, double time) {
        return draw(strokes,fade,pose,out,eye,time,false);
    }

    static int draw(List<GercBladePath.Stroke> strokes, float fade, PoseStack.Pose pose,
                    VertexConsumer out, Vec3 eye, double time, boolean volt) {
        int count=0;
        for (var stroke : strokes) {
            var points=stroke.points();int last=points.size()-1;
            Vec3[] normals=GercBladePath.normals(points);
            Ring body=null, echo=null;
            double length=points.get(last).distance();
            double blade=points.get(last/2).span().length();
            double[] widthLimit=widths(points,blade,length);
            double scale=GercBladePath.textureScale(blade);
            float opacity=fade*(float)Math.min(1.,Math.sqrt(length/Math.max(.12,.39*blade)));
            if (opacity<.005f) continue;
            for (int i=0;i<=last;i++) {
                var x=points.get(i);Vec3 span=x.span();
                float u=(float)(x.distance()/length);
                double arc=(stroke.origin()+x.distance())/scale;
                Vec3 normal=normals[i];
                double swell=Math.sin(Math.PI*u);
                double phase=1.77*arc-time*.076;
                double depth=Math.min(span.length(),Math.min(2.35,length*1.22))*(.11+.89*swell);
                Vec3 width=span.scale(widthLimit[i]*(.13+.87*swell));
                Vec3 lip=x.at(.968);
                Vec3 pivot=lip.subtract(width.scale(.50)).add(normal.scale(.013*depth*Math.sin(phase)));
                // A closed section has two flanks. Share a single crest across them, including at grazing incidence.
                float side=(float)(.5+.5*Math.max(-1.,Math.min(1.,normal.dot(eye.subtract(lip).normalize()))));
                Ring next=ring(BODY,pivot,width,normal.scale(.78*depth),u,arc,side);
                count+=connect(out,pose,eye,body,next,volt ? 32 : 10,opacity);body=next;
                float v=(u-.16f)/.78f;
                if (v>=0 && v<=1) {
                    double twist=phase*.58+1.23;
                    Vec3 centre=lip.subtract(width.scale(.60-.075*Math.sin(twist)))
                            .add(normal.scale(depth*(.16+.19*Math.cos(twist))));
                    Ring wake=ring(ECHO,centre,width.scale(.68),normal.scale(depth),v,arc,side);
                    count+=connect(out,pose,eye,echo,wake,volt ? 34 : 12,opacity);echo=wake;
                }
            }
            if (!volt) count+=satellites(points,normals,stroke.origin(),pose,out,eye,time,opacity);
        }
        return count;
    }
}
