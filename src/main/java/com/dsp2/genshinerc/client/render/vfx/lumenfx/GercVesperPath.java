package com.dsp2.genshinerc.client.render.vfx.lumenfx;

import net.minecraft.world.phys.Vec3;
import yesman.epicfight.client.particle.AbstractTrailParticle.TrailEdge;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.RandomAccess;

/** A bounded visual reconstruction; never edits EF collision edges or the animation clock. */
final class GercVesperPath {
    private static final double EPS = 1e-5;
    private static final int MAX_SAMPLES = 96;
    record Point(Vec3 root, Vec3 span, double distance) {
        Vec3 at(double fraction) { return root.add(span.scale(fraction)); }
    }
    record Stroke(List<Point> points, double origin) {}

    // Keep material phase on persistent EF edges, even as the leading expired samples are removed.
    static final class Anchor {
        private final IdentityHashMap<TrailEdge, Double> distances = new IdentityHashMap<>();
        void capture(List<TrailEdge> edges, GercSlashTrails.Sheet sheet) {
            if (edges.isEmpty() || edges.size() > 512) { distances.clear(); return; }
            double arc = distances.getOrDefault(edges.get(0), 0.0);
            distances.clear();
            TrailEdge last = null;
            for (var edge : edges) {
                if (last != null) arc = connected(last,edge) ? arc + step(last,edge,sheet) : 0;
                distances.put(edge, arc);
                last = edge;
            }
        }
        double offset(TrailEdge edge) { return distances.getOrDefault(edge, 0.0); }
    }

    private static boolean connected(TrailEdge a, TrailEdge b) {
        return a != null && b != null && GercSweptMesh.valid(a,b) && GercSweptMesh.continuous(a,b);
    }
    private static double step(TrailEdge a, TrailEdge b, GercSlashTrails.Sheet sheet) {
        double f = sheet.base() + .78*(sheet.tip()-sheet.base());
        return Math.max(a.start.lerp(a.end,f).distanceTo(b.start.lerp(b.end,f)),
                .34*(sheet.tip()-sheet.base())*a.end.subtract(a.start).distanceTo(b.end.subtract(b.start)));
    }

    // Parameterize the two rails together. A long movement of the tip must not collapse
    // to zero when the sword is turning about its centre.
    private static double metric(Point a, Point b) {
        return Math.max(a.at(.78).distanceTo(b.at(.78)), .34*a.span.distanceTo(b.span));
    }
    private static Point key(TrailEdge edge, GercSlashTrails.Sheet sheet) {
        Vec3 root = edge.start.lerp(edge.end, sheet.base());
        return new Point(root,edge.start.lerp(edge.end,sheet.tip()).subtract(root),0);
    }
    private static Vec3 slope(Vec3 a, Vec3 b, Vec3 c, double da, double db) {
        Vec3 left = b.subtract(a), right = c.subtract(b);
        if (left.dot(right) <= 0.) return Vec3.ZERO;
        return left.scale(db/da).add(right.scale(da/db)).scale(1./(da+db));
    }
    private static Vec3 hermite(Vec3 a, Vec3 b, Vec3 m, Vec3 n, double t, double dt) {
        double w = t*(1.-t)*dt;
        return a.lerp(b,t*t*(3.-2.*t)).add(m.scale(w*(1.-t))).subtract(n.scale(w*t));
    }

    // Centripetal knots and one-sided endpoint tangents. Renormalise the span separately
    // so that a wide angular step doesn't shorten the weapon halfway through the turn.
    static Point sample(List<Point> p, int i, double t) {
        Point a=p.get(i), b=p.get(i+1);
        if (t <= 0.) return a;
        if (t >= 1.) return b;
        Point prev=i>0 ? p.get(i-1) : a, next=i+2<p.size() ? p.get(i+2) : b;
        if (prev.span.dot(a.span)<=0 || metric(prev,a)>2.0*a.span.length()) prev=a;
        if (next.span.dot(b.span)<=0 || metric(next,b)>2.0*b.span.length()) next=b;
        double dt=Math.sqrt(Math.max(EPS,metric(a,b)));
        double before=Math.sqrt(Math.max(EPS,metric(prev,a))), after=Math.sqrt(Math.max(EPS,metric(b,next)));
        Vec3 dr=b.root.subtract(a.root).scale(1./dt), ds=b.span.subtract(a.span).scale(1./dt);
        Vec3 root=hermite(a.root,b.root,prev==a ? dr : slope(prev.root,a.root,b.root,before,dt),
                next==b ? dr : slope(a.root,b.root,next.root,dt,after),t,dt);
        Vec3 blade=hermite(a.span,b.span,prev==a ? ds : slope(prev.span,a.span,b.span,before,dt),
                next==b ? ds : slope(a.span,b.span,next.span,dt,after),t,dt);
        double len=a.span.length()*(1.-t)+b.span.length()*t;
        return new Point(root,blade.normalize().scale(len),0);
    }

    static List<Stroke> build(List<TrailEdge> edges, float start, float end, GercSlashTrails.Sheet sheet, Anchor anchor) {
        var result = new ArrayList<Stroke>();
        if (edges.size()<2 || edges.size()>512 || !(end>start)) return result;
        var path = edges instanceof RandomAccess ? edges : new ArrayList<>(edges);
        int first = Math.max(0,(int)Math.floor(start));
        int last = Math.min(path.size()-1,(int)Math.ceil(end));
        int budget=MAX_SAMPLES;
        // Scan every original interval, even if a long trail will be downsampled later.
        for (int lo=first; lo<last && budget>=4;) {
            if (!connected(path.get(lo),path.get(lo+1))) { lo++; continue; }
            var knots=new ArrayList<Point>();
            knots.add(key(path.get(lo),sheet));
            int hi=lo;
            Vec3 previous=null;
            while (hi<last && connected(path.get(hi),path.get(hi+1))) {
                Point b=key(path.get(hi+1),sheet), a=knots.get(knots.size()-1);
                Vec3 velocity=b.at(.78).subtract(a.at(.78));
                if (velocity.lengthSqr()>1.e-6) {
                    if (previous!=null && previous.dot(velocity)<-.50*previous.length()*velocity.length()) break;
                    previous=velocity;
                }
                knots.add(b); hi++;
            }
            double skip = Math.max(0.,start-lo), stop = Math.min(hi,end)-lo;
            double origin=anchor==null ? 0 : anchor.offset(path.get(lo));
            if (skip>0.) origin+=skip*step(path.get(lo),path.get(lo+1),sheet);
            // Clip on the curve rather than moving endpoints linearly along its chord.
            var dense=new ArrayList<Point>();
            double length=0;
            for (int k=0;k<knots.size()-1;k++) {
                double left=Math.max(0.,skip-k), right=Math.min(1.,stop-k);
                if (right<=left) continue;
                int parts=Math.min(12,1+(int)(metric(knots.get(k),knots.get(k+1))/.052));
                for (int m=0;m<=parts;m++) {
                    if (m==0 && !dense.isEmpty()) continue;
                    Point x=sample(knots,k,left+(right-left)*m/parts);
                    if (!dense.isEmpty()) {
                        double delta=metric(dense.get(dense.size()-1),x);
                        if (delta<EPS) continue;
                        length+=delta;
                    }
                    dense.add(new Point(x.root,x.span,length));
                }
            }
            lo=hi;
            if (length<.012 || dense.size()<2) continue;
            int count=Math.min(budget,Math.max(16,(int)Math.ceil(length/.062)));
            budget-=count;
            var samples=new ArrayList<Point>(count+1);
            int at=1;
            for (int k=0;k<=count;k++) {
                double arc=length*k/count;
                while (at<dense.size()-1 && dense.get(at).distance<arc) at++;
                Point a=dense.get(at-1),b=dense.get(at);
                double t=(arc-a.distance)/(b.distance-a.distance);
                samples.add(new Point(a.root.lerp(b.root,t),a.span.lerp(b.span,t).normalize().scale(
                        a.span.length()*(1-t)+b.span.length()*t),arc));
            }
            // A short, symmetric spatial filter removes EF tick kinks. Do not lag the tip or tail.
            int width=Math.min(count/5,Math.max(1,(int)Math.round(.115*count/length)));
            var smooth=new ArrayList<Point>(samples);
            for (int k=1;k<count;k++) {
                int w=Math.min(width,Math.min(k,count-k));
                Point x=samples.get(k); Vec3 dr=Vec3.ZERO,ds=Vec3.ZERO;
                double weight=0;
                for (int n=-w;n<=w;n++) {
                    double f=w+1-Math.abs(n);Point y=samples.get(k+n);
                    dr=dr.add(y.root.subtract(x.root).scale(f));ds=ds.add(y.span.scale(f));weight+=f;
                }
                Vec3 average=ds.normalize().scale(x.span.length());
                double correction=dr.length()/weight+average.distanceTo(x.span);
                double blend=Math.min(1.,.045*x.span.length()/Math.max(EPS,correction));
                smooth.set(k,new Point(x.root.add(dr.scale(blend/weight)),x.span.lerp(average,blend).normalize().scale(x.span.length()),x.distance));
            }
            result.add(new Stroke(smooth,origin));
        }
        return result;
    }
}
