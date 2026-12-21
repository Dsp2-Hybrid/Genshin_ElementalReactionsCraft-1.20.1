package com.dsp2.genshinerc.client.render.vfx.lumenfx;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

/** Distance-emitted world-space particles. One bounded pool per hand/trail; no render-pass spawning. */
final class GercVesperEmitters {
    private static final int LIMIT = 36;
    private record Particle(Vec3 origin, Vec3 tangent, Vec3 axis, Vec3 normal, double size,
                            double seed, double birth, double lifetime, boolean arc) {}
    private final List<Particle> live = new ArrayList<>(LIMIT);
    private double lastTime = Double.NEGATIVE_INFINITY;
    private double next = Double.NaN;
    private Vec3 lastHead;
    private int serial;

    private void emit(GercBladePath.Stroke stroke, double time) {
        var path = stroke.points();
        int last = path.size()-1;
        double length = path.get(last).distance();
        double start = stroke.origin(), end = start+length;
        double blade = path.get(last).span().length();
        double scale = Math.max(.32,Math.min(2.2,blade));
        Vec3 head = path.get(last).at(.86);
        boolean reset = lastHead == null || lastHead.distanceTo(head)>1.4*scale+.45 || end<next-.6*scale;
        if (reset) next=start+Math.min(.045*scale,.5*length);
        lastHead=head;
        next=Math.max(next,start);
        // The first event is a little cluster even on a short sheathing motion.
        int cursor=1;
        for (int events=0; next<=end && events<12; events++) {
            double local=next-start;
            while (cursor<last && path.get(cursor).distance()<local) cursor++;
            var a=path.get(cursor-1);var b=path.get(cursor);
            double f=(local-a.distance())/Math.max(.000001,b.distance()-a.distance());
            Vec3 axis=a.span().lerp(b.span(),f).normalize();
            Vec3 tangent=b.at(.86).subtract(a.at(.86)).normalize();
            Vec3 normal=axis.cross(tangent).normalize();
            boolean small=length<.52*scale;
            double seed=serial++*2.399963;
            next+=scale*(small ? .16 : .255);
            if (normal.lengthSqr()<.5) continue;
            Vec3 origin=a.at(.895).lerp(b.at(.895),f);
            int burst=small ? 4 : 2;
            for (int i=0;i<burst && live.size()<LIMIT;i++) {
                boolean arc=i==0 && (small || serial%3==1);
                double phase=seed+i*2.094;
                Vec3 offset=origin.add(normal.scale(scale*(.085+.05*i)*Math.cos(phase)))
                        .add(axis.scale(scale*(.045+.09*Math.sin(phase))));
                live.add(new Particle(offset,tangent,axis,normal,scale,phase,time,
                        arc ? 4.6 : 5.4+1.4*Math.cos(phase),arc));
            }
        }
    }

    void advance(List<GercBladePath.Stroke> strokes,double time) {
        if (time==lastTime) return;
        if (time<lastTime || time-lastTime>8) { live.clear();lastHead=null; }
        lastTime=time;
        live.removeIf(p -> time-p.birth>=p.lifetime);
        if (!strokes.isEmpty()) emit(strokes.get(strokes.size()-1),time);
    }

    private static void vertex(VertexConsumer out,PoseStack.Pose pose,Vec3 eye,Vec3 p,int layer,
                               float u,float v,float light,float alpha) {
        GercSweptMesh.vertex(out,pose,eye,p,layer+u,v,light,.84f,1f,alpha);
    }

    // Faceted, tumbling four-sided bipyramids. No camera-facing quads.
    private static int prism(Particle p,Vec3 c,double age,float alpha,VertexConsumer out,PoseStack.Pose pose,Vec3 eye) {
        double spin=p.seed+age*3.7;
        Vec3 longAxis=p.tangent.scale(Math.cos(spin)).add(p.normal.scale(Math.sin(spin))).normalize();
        Vec3 side=p.axis.cross(longAxis).normalize();
        Vec3 across=side.cross(longAxis).normalize();
        double radius=p.size*(.006+.005*(1.-age));
        Vec3 tip=longAxis.scale(radius*(2.6+1.25*Math.cos(p.seed)));
        Vec3[] ring={side.scale(radius),across.scale(radius),side.scale(-radius),across.scale(-radius)};
        for (int i=0;i<4;i++) {
            float light=(float)(.53+.42*Math.cos(spin+i*Math.PI/2));
            vertex(out,pose,eye,c.add(tip),26,0,.5f,1,alpha);
            vertex(out,pose,eye,c.add(ring[i]),26,.48f,0,light,alpha);
            vertex(out,pose,eye,c.subtract(tip),26,1,.5f,.37f,alpha);
            vertex(out,pose,eye,c.add(ring[(i+1)%4]),26,.48f,1,light,alpha);
        }
        return 4;
    }

    // Detached, tapered crescent tubes. Curvature is local to the particle, not UV on the blade.
    private static int crescent(Particle p,Vec3 c,double age,float alpha,VertexConsumer out,PoseStack.Pose pose,Vec3 eye) {
        double phase=p.seed+age*1.7;
        Vec3 side=p.normal.scale(Math.cos(phase)).add(p.axis.scale(Math.sin(phase))).normalize();
        Vec3 front=p.tangent.cross(side).normalize();
        if (front.lengthSqr()<.5) return 0;
        Vec3[] previous=null;
        for(int i=0;i<=12;i++) {
            float u=i/12f;
            double angle=(u-.5)*2.48;
            Vec3 radial=p.tangent.scale(Math.sin(angle)).add(side.scale(Math.cos(angle)));
            Vec3 centre=c.add(radial.scale(p.size*(.084+.05*age)));
            double width=p.size*.0055*Math.sin(Math.PI*u);
            Vec3[] ring={centre.add(radial.scale(width)),centre.add(front.scale(width)),
                    centre.subtract(radial.scale(width)),centre.subtract(front.scale(width))};
            if(previous!=null) for(int k=0;k<4;k++) {
                int l=(k+1)%4;float v=k*.25f,w=(k+1)*.25f;
                vertex(out,pose,eye,previous[k],28,(i-1)/12f,v,1,alpha);
                vertex(out,pose,eye,previous[l],28,(i-1)/12f,w,1,alpha);
                vertex(out,pose,eye,ring[l],28,u,w,1,alpha);
                vertex(out,pose,eye,ring[k],28,u,v,1,alpha);
            }
            previous=ring;
        }
        return 48;
    }

    int draw(PoseStack.Pose pose,VertexConsumer out,Vec3 eye,double time,float fade) {
        int count=0;
        for (var p:live) {
            double t=Math.max(0.,Math.min(1.,(time-p.birth)/p.lifetime));
            double drift=t*(1.6-.6*t);
            Vec3 c=p.origin.add(p.tangent.scale(p.size*drift*.16))
                    .add(p.normal.scale(p.size*drift*.26*Math.cos(p.seed)))
                    .add(p.axis.scale(p.size*drift*.16*Math.sin(p.seed)));
            float alpha=fade*(float)((1.-t*t)*(.73+.27*Math.sin(p.seed+t*4.)));
            count+=p.arc ? crescent(p,c,t,alpha,out,pose,eye) : prism(p,c,t,alpha,out,pose,eye);
        }
        return count;
    }
}
