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

    private static final GercBladeSurface MAIN = new GercBladeSurface(BODY, 28);
    private static final GercBladeSurface WAKE = new GercBladeSurface(ECHO, 12);

    record Geometry(GercBladeSurface.Grid body, GercBladeSurface.Grid echo,
                    GercBladePath.Stroke stroke, Vec3[] normals, float alpha) {}

    // Shrink only the inside of a bend where the inner rail is about to turn back.
    // Matching the two motion vectors is more robust than an angle-only rule near the hilt.
    private static double[] widths(List<GercBladePath.Point> points, double blade, double length) {
        int last=points.size()-1;
        double[] limits=new double[last+1];
        double reach=Math.min(1.,length/(.79*blade));
        for (int i=0;i<=last;i++) {
            var a=points.get(Math.max(0,i-3));var b=points.get(Math.min(last,i+3));
            Vec3 outer=b.at(.97).subtract(a.at(.97));
            Vec3 turn=b.span().subtract(a.span());
            double slope=outer.dot(turn)/Math.max(1.e-9,outer.lengthSqr());
            // At most 85% of the local radius; retain a legible narrow core for a sheathing flick.
            limits[i]=Math.min(.055+.785*reach,Math.max(.09,.85/Math.max(1.,slope)));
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

    static List<Geometry> prepare(List<GercBladePath.Stroke> strokes, Vec3 eye, double time) {
        var result = new java.util.ArrayList<Geometry>(strokes.size());
        for (var stroke : strokes) {
            var points=stroke.points();int last=points.size()-1;
            Vec3[] normals=GercBladePath.normals(points);
            double length=points.get(last).distance();
            double blade=points.get(last/2).span().length();
            if (blade<.001 || length<.01) continue;
            double[] widthLimit=widths(points,blade,length);
            double scale=GercBladePath.textureScale(blade);
            float opacity=(float)Math.min(1.,Math.sqrt(length/Math.max(.12,.39*blade)));
            var rows=new GercBladeSurface.Row[points.size()];
            var tail=new java.util.ArrayList<GercBladeSurface.Row>();
            double tailStart=0;
            for (int i=0;i<=last;i++) {
                var x=points.get(i);
                double u=x.distance()/length;
                double arc=(stroke.origin()+x.distance())/scale;
                double swell=Math.sin(Math.PI*u),phase=1.42*arc-time*.064;
                // Thickness must shrink with the inner rail at a tight turn, not bulge through it.
                double depth=Math.min(Math.min(x.span().length(),length*1.08),2.35)
                        *(.14+.86*swell)*Math.min(1.,widthLimit[i]/.57);
                Vec3 width=x.span().scale(widthLimit[i]*(.17+.83*swell));
                Vec3 lip=x.at(.983);
                Vec3 pivot=lip.subtract(width.scale(.49));
                rows[i]=new GercBladeSurface.Row(pivot,width,normals[i].scale(.72*depth));
                if (u>.13 && u<.93 && length>.30*blade) {
                    if(tail.isEmpty()) tailStart=x.distance();
                    double twist=.61*phase+1.21;
                    Vec3 centre=lip.subtract(width.scale(.60-.061*Math.sin(twist)))
                            .add(normals[i].scale(depth*(.13+.19*Math.cos(twist))));
                    tail.add(new GercBladeSurface.Row(centre,width.scale(.67),normals[i].scale(depth)));
                }
            }
            var body=MAIN.prepare(rows,stroke.origin(),length,blade,scale,eye);
            var echo=tail.size()<5 ? null : WAKE.prepare(tail.toArray(GercBladeSurface.Row[]::new),
                    stroke.origin()+tailStart,length*.80,blade,scale,eye);
            result.add(new Geometry(body,echo,stroke,normals,opacity));
        }
        return result;
    }

    static int draw(List<Geometry> prepared, float fade, PoseStack.Pose pose,
                    VertexConsumer out, Vec3 eye, double time, boolean volt, boolean accents) {
        int count=0;
        for(var geometry:prepared) {
            float alpha=fade*geometry.alpha;
            count+=MAIN.draw(geometry.body,volt?32:10,alpha,pose,out,eye);
            if(geometry.echo!=null) count+=WAKE.draw(geometry.echo,volt?34:12,alpha,pose,out,eye);
            if(!volt && accents) count+=satellites(geometry.stroke.points(),geometry.normals,
                    geometry.stroke.origin(),pose,out,eye,time,alpha);
        }
        return count;
    }
}
