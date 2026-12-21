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

    private static Vec3 normal(List<GercVesperPath.Point> points, int index, Vec3 axis, Vec3 last) {
        int end=points.size()-1;
        Vec3 travel=points.get(Math.min(end,index+2)).at(.78).subtract(points.get(Math.max(0,index-2)).at(.78));
        Vec3 candidate=axis.cross(travel);
        Vec3 carried=last==null ? Vec3.ZERO : last.subtract(axis.scale(last.dot(axis))).normalize();
        if (candidate.lengthSqr()<Math.max(1.e-8,.016*travel.lengthSqr())) {
            if (carried.lengthSqr()>.5) return carried;
            return axis.cross(Math.abs(axis.y)<.85 ? new Vec3(0,1,0) : new Vec3(1,0,0)).normalize();
        }
        candidate=candidate.normalize();
        if (carried.lengthSqr()<.5) return candidate;
        if (carried.dot(candidate)<0) candidate=candidate.scale(-1);
        return carried.lerp(candidate,.32).normalize();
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

    private static int satellites(List<GercVesperPath.Point> points, Vec3[] normals, double origin,
                                  PoseStack.Pose pose, VertexConsumer out, Vec3 eye, double time, float fade) {
        int last=points.size()-1;
        double length=points.get(last).distance();
        double scale=Math.min(2.,points.get(last/2).span().length());
        double spacing=Math.max(.24,.30*scale);
        int first=(int)Math.ceil(origin/spacing-.35), count=0;
        Vec3 prior=null;
        for (int n=first; n<first+14; n++) {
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
            if (prior!=null && n%4!=0 && star.distanceTo(prior)<1.86*spacing) {
                Vec3 w=star.subtract(prior).cross(eye.subtract(star)).normalize().scale(.0065);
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
                point(out,pose,eye,p,14,(.012+i*.006)*scale,alpha*.67f);count++;
            }
        }
        return count;
    }

    static int draw(List<GercVesperPath.Stroke> strokes, float fade, PoseStack.Pose pose,
                    VertexConsumer out, Vec3 eye, double time) {
        int count=0;
        for (var stroke : strokes) {
            var points=stroke.points();int last=points.size()-1;
            Vec3[] normals=new Vec3[points.size()];
            Ring body=null, echo=null;
            Ring[] comets=new Ring[3];
            double length=points.get(last).distance();
            double blade=points.get(last/2).span().length();
            float opacity=fade*(float)Math.min(1.,length/Math.max(.16,.42*blade));
            if (opacity<.005f) continue;
            for (int i=0;i<=last;i++) {
                var x=points.get(i);Vec3 span=x.span();
                float u=(float)i/last;
                double arc=stroke.origin()+x.distance();
                Vec3 normal=normal(points,i,span.normalize(),i>0?normals[i-1]:null);
                normals[i]=normal;
                double swell=Math.pow(Math.max(0.,Math.sin(Math.PI*u)),.56);
                double phase=2.26*arc-time*.081;
                double depth=Math.min(Math.min(span.length(),2.05),length*.83)*(.24+.76*swell);
                Vec3 width=span.scale((.30+.54*swell)*(.965+.035*Math.cos(phase)));
                Vec3 pivot=x.at(.968).subtract(width.scale(.50)).add(normal.scale(.017*depth*Math.sin(phase)));
                Ring next=ring(BODY,pivot,width,normal.scale(.86*depth),u,arc);
                count+=connect(out,pose,eye,body,next,10,opacity);body=next;
                float v=(u-.18f)/.77f;
                if (v>=0 && v<=1) {
                    double twist=phase*.62+1.23;
                    Vec3 centre=x.at(.58+.095*Math.sin(twist)).add(normal.scale(depth*(.15+.22*Math.cos(twist))));
                    Ring wake=ring(ECHO,centre,width.scale(.84),normal.scale(depth),v,arc);
                    count+=connect(out,pose,eye,echo,wake,12,opacity);echo=wake;
                }
                for (int k=0;k<comets.length;k++) {
                    Ring head=comet(k,pivot,width,normal,depth,arc,u,time);
                    if (head!=null) count+=connect(out,pose,eye,comets[k],head,k==1?18:16,opacity);
                    if (head!=null && comets[k]!=null && comets[k].age<.69 && head.age>=.69) {
                        spark(comets[k],head,k==1?22:20,depth,pose,out,eye,opacity*(float)swell);count++;
                    }
                    comets[k]=head;
                }
            }
            count+=satellites(points,normals,stroke.origin(),pose,out,eye,time,opacity);
        }
        return count;
    }
}
