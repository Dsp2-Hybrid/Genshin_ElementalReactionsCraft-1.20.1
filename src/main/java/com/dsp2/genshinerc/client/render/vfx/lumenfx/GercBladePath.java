package com.dsp2.genshinerc.client.render.vfx.lumenfx;

import net.minecraft.world.phys.Vec3;
import yesman.epicfight.client.particle.AbstractTrailParticle.TrailEdge;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.RandomAccess;

/** A bounded visual reconstruction; never edits EF collision edges or the animation clock. */
final class GercBladePath {
    private static final double EPS = 1e-5;
    private static final int MAX_SAMPLES = 160;
    record Point(Vec3 root, Vec3 span, double distance) {
        Vec3 at(double fraction) { return root.add(span.scale(fraction)); }
    }
    record Stroke(List<Point> points, double origin) {}

    // Keep material phase on persistent EF edges, even as the leading expired samples are removed.
    static final class Anchor {
        private final IdentityHashMap<TrailEdge, Double> distances = new IdentityHashMap<>();
        void capture(List<TrailEdge> edges, float base, float tip) {
            if (edges.isEmpty() || edges.size() > 512) { distances.clear(); return; }
            double arc = distances.getOrDefault(edges.get(0), 0.0);
            distances.clear();
            TrailEdge last = null;
            for (var edge : edges) {
                if (last != null) arc = connected(last,edge) ? arc + step(last,edge,base,tip) : 0;
                distances.put(edge, arc);
                last = edge;
            }
        }
        double offset(TrailEdge edge) { return distances.getOrDefault(edge, 0.0); }
    }

    private GercBladePath() {}

    // One visual interpolation contract for every EF-driven Niagara weapon, independent of palette.
    static boolean continuous(Vec3 a, Vec3 b, Vec3 c, Vec3 d) {
        Vec3 x=b.subtract(a), y=d.subtract(c);
        double len=Math.max(x.lengthSqr(),y.lengthSqr());
        return len<=256. && x.lengthSqr()>=1.e-8 && y.lengthSqr()>=1.e-8
                && x.dot(y)>0. && a.distanceToSqr(c)<Math.min(64.,1.+len)
                && b.distanceToSqr(d)<Math.min(64.,1.+2.*len);
    }

    static boolean connected(TrailEdge a, TrailEdge b) {
        return a!=null && b!=null && a.start!=null && a.end!=null && b.start!=null && b.end!=null
                && continuous(a.start,a.end,b.start,b.end);
    }
    private static double step(TrailEdge a, TrailEdge b, float base, float tip) {
        double f = base + .78*(tip-base);
        return Math.max(a.start.lerp(a.end,f).distanceTo(b.start.lerp(b.end,f)),
                .34*(tip-base)*a.end.subtract(a.start).distanceTo(b.end.subtract(b.start)));
    }

    // Parameterize the two rails together. A long movement of the tip must not collapse
    // to zero when the sword is turning about its centre.
    private static double metric(Point a, Point b) {
        return Math.max(a.at(.78).distanceTo(b.at(.78)), .34*a.span.distanceTo(b.span));
    }
    private static Point key(TrailEdge edge, float base, float tip) {
        Vec3 root = edge.start.lerp(edge.end, base);
        return new Point(root,edge.start.lerp(edge.end,tip).subtract(root),0);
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
        if (a.span.dot(b.span)<=0) return t<.5 ? a : b;
        if (!continuous(prev.root,prev.at(1),a.root,a.at(1))) prev=a;
        if (!continuous(b.root,b.at(1),next.root,next.at(1))) next=b;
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

    private static double angle(Vec3 a,Vec3 b) {
        return Math.atan2(a.cross(b).length(),a.dot(b));
    }

    // Shorter blades retain detail; a polearm does not gain a dozen extra UV repeats.
    static double textureScale(double blade) {
        return Math.max(.52,Math.min(2.5,Math.pow(blade/1.45,.79)));
    }

    // Transport a single cross-section frame, then remove local torsion without moving either rail.
    static Vec3[] normals(List<Point> p) {
        int last=p.size()-1;
        Vec3[] n=new Vec3[p.size()];
        Vec3 carry=Vec3.ZERO;
        for (int i=0;i<=last;i++) {
            Vec3 axis=p.get(i).span.normalize();
            Vec3 v=p.get(Math.min(last,i+3)).at(.8).subtract(p.get(Math.max(0,i-3)).at(.8));
            Vec3 target=axis.cross(v);
            carry=carry.subtract(axis.scale(carry.dot(axis))).normalize();
            if (target.lengthSqr()>Math.max(1.e-8,.015*v.lengthSqr())) {
                target=target.normalize();
                if (carry.dot(target)<0.) target=target.scale(-1.);
                carry=carry.lengthSqr()<.5 ? target : carry.lerp(target,.21).normalize();
            } else if (carry.lengthSqr()<.5) {
                carry=axis.cross(Math.abs(axis.y)<.85 ? new Vec3(0,1,0) : new Vec3(1,0,0)).normalize();
            }
            n[i]=carry;
        }
        for (int i=last-1;i>=0;i--) {
            Vec3 axis=p.get(i).span.normalize();
            Vec3 v=n[i].lerp(n[i+1],.65);
            Vec3 flat=v.subtract(axis.scale(v.dot(axis)));
            if (flat.lengthSqr()>.01) n[i]=flat.normalize();
        }
        return n;
    }

    // Solve (I - h * D2) x = input on equally spaced stations. Fixed ends are the
    // visible EF samples, not extrapolated handles. Reuse the factorization for every
    // coordinate and pass: O(n), including very short and very densely sampled swings.
    private static void diffuse(double[][] channels, double sigma) {
        int last=channels[0].length-1;
        int passes=4;
        double h=sigma*sigma/(2.*passes);
        double[] inverse=new double[last];
        for (int i=1;i<last;i++) inverse[i]=1./(1.+2.*h-h*h*inverse[i-1]);
        for (double[] x : channels) {
            for (int pass=0;pass<passes;pass++) {
                for (int i=1;i<last;i++) x[i]=(x[i]+h*x[i-1])*inverse[i];
                for (int i=last-1;i>0;i--) x[i]+=h*inverse[i]*x[i+1];
            }
        }
    }

    // Round a turn over a physical distance, rather than forcing the rendered lip through
    // every EF knot. The same spatial kernel filters the grip, unit blade direction
    // and their dot product. Work relative to the first grip even far from world zero.
    private static List<Point> fair(List<Point> samples, double length, double blade) {
        int last=samples.size()-1;
        Vec3 origin=samples.get(0).root;
        double[][] v=new double[7][last+1];
        for (int i=0;i<=last;i++) {
            Point p=samples.get(i);
            Vec3 c=p.root.subtract(origin), axis=p.span.normalize();
            v[0][i]=c.x; v[1][i]=c.y; v[2][i]=c.z;
            v[3][i]=axis.x; v[4][i]=axis.y; v[5][i]=axis.z;
            v[6][i]=c.dot(axis);
        }
        // A soft minimum avoids changing the amount of rounding abruptly as the tail expires.
        double radius=.44*blade;
        double ratio=radius/(.21*length);
        double sigma=radius/Math.sqrt(Math.sqrt(1.+ratio*ratio*ratio*ratio));
        diffuse(v,sigma*last/length);
        var curve=new ArrayList<Point>(last+1);
        curve.add(samples.get(0));
        double distance=0;
        for (int i=1;i<=last;i++) {
            Point p=samples.get(i);
            Vec3 axis=new Vec3(v[3][i],v[4][i],v[5][i]);
            if (i<last && axis.lengthSqr()>.01 && axis.dot(p.span)>0.) {
                Vec3 grip=new Vec3(v[0][i],v[1][i],v[2][i]);
                // Local rotation: grip ~ pivot + lever * axis. Cov(grip, axis) / Var(axis)
                // estimates the signed lever without a weapon-specific pivot. Restore only
                // the lost radial component; a pure translation retains the rounded corner.
                double variance=Math.max(0.,1.-axis.lengthSqr());
                double lever=(v[6][i]-grip.dot(axis))/(variance+1.e-7);
                double reach=p.span.length();
                lever=Math.max(-reach,Math.min(.7*reach,lever));
                Vec3 unit=axis.normalize();
                Vec3 correction=unit.subtract(axis).scale(lever);
                p=new Point(origin.add(grip).add(correction),unit.scale(reach),0);
            }
            distance+=metric(curve.get(i-1),p);
            curve.add(new Point(p.root,p.span,distance));
        }
        // Corner cutting changes speed. Re-space the finished rails so section widths,
        // normals, UVs and satellite positions all see the same distance parameter.
        return resample(curve,distance,last);
    }

    private static List<Point> resample(List<Point> curve, double length, int count) {
        var result=new ArrayList<Point>(count+1);
        result.add(curve.get(0));
        int at=1;
        for (int k=1;k<count;k++) {
            double arc=length*k/count;
            while (at<curve.size()-1 && curve.get(at).distance<arc) at++;
            Point a=curve.get(at-1), b=curve.get(at);
            double t=(arc-a.distance)/Math.max(1.e-12,b.distance-a.distance);
            Vec3 span=a.span.lerp(b.span,t).normalize().scale(a.span.length()*(1-t)+b.span.length()*t);
            result.add(new Point(a.root.lerp(b.root,t),span,arc));
        }
        result.add(curve.get(curve.size()-1));
        return result;
    }

    static List<Stroke> build(List<TrailEdge> edges, float start, float end, float base, float tip, Anchor anchor) {
        var result = new ArrayList<Stroke>();
        if (edges.size()<2 || edges.size()>512 || !(end>start) || !Float.isFinite(start)
                || !Float.isFinite(end) || !(tip>base) || !Float.isFinite(tip-base)) return result;
        var path = edges instanceof RandomAccess ? edges : new ArrayList<>(edges);
        int first = Math.max(0,(int)Math.floor(start));
        int last = Math.min(path.size()-1,(int)Math.ceil(end));
        int budget=MAX_SAMPLES;
        // Reserve enough intervals for later strokes after a break instead of losing the new head.
        int remaining=last-first;
        // Scan every original interval, even if a long trail will be downsampled later.
        for (int lo=first; lo<last && budget>=4;) {
            if (!connected(path.get(lo),path.get(lo+1))) { lo++; remaining--; continue; }
            var knots=new ArrayList<Point>();
            knots.add(key(path.get(lo),base,tip));
            int hi=lo;
            Vec3 previous=null;
            while (hi<last && connected(path.get(hi),path.get(hi+1))) {
                Point b=key(path.get(hi+1),base,tip), a=knots.get(knots.size()-1);
                Vec3 velocity=b.at(.78).subtract(a.at(.78));
                if (velocity.lengthSqr()>1.e-6) {
                    if (previous!=null && previous.dot(velocity)<-.50*previous.length()*velocity.length()) break;
                    previous=velocity;
                }
                knots.add(b); hi++;
            }
            double skip = Math.max(0.,start-lo), stop = Math.min(hi,end)-lo;
            double origin=anchor==null ? 0 : anchor.offset(path.get(lo));
            if (skip>0.) origin+=skip*step(path.get(lo),path.get(lo+1),base,tip);
            // Clip on the curve rather than moving endpoints linearly along its chord.
            var dense=new ArrayList<Point>();
            double length=0, turn=0;
            double blade=Math.max(.04,knots.get(knots.size()/2).span.length());
            double pitch=Math.min(.060,Math.max(.016,blade*.025));
            Vec3 travel=null;
            for (int k=0;k<knots.size()-1;k++) {
                double left=Math.max(0.,skip-k), right=Math.min(1.,stop-k);
                if (right<=left) continue;
                Point from=knots.get(k), to=knots.get(k+1);
                double angle=angle(from.span,to.span);
                int parts=Math.min(36, Math.max(1,(int)Math.ceil(Math.max(metric(from,to)/pitch,angle/.042))));
                for (int m=0;m<=parts;m++) {
                    if (m==0 && !dense.isEmpty()) continue;
                    Point x=sample(knots,k,left+(right-left)*m/parts);
                    if (!dense.isEmpty()) {
                        double delta=metric(dense.get(dense.size()-1),x);
                        if (delta<EPS) continue;
                        Point prior=dense.get(dense.size()-1);
                        Vec3 movement=x.at(.86).subtract(prior.at(.86));
                        if (movement.lengthSqr()>1.e-9) {
                            if (travel!=null) turn+=angle(travel,movement);
                            travel=movement;
                        }
                        length+=delta;
                    }
                    dense.add(new Point(x.root,x.span,length));
                }
            }
            int intervals=hi-lo;
            remaining-=intervals;
            lo=hi;
            if (length<.012 || dense.size()<2) continue;
            int target=(int)Math.ceil(Math.max(length/pitch,turn/.024));
            int reserve=Math.min(budget/3,remaining*6);
            int count=Math.min(budget-reserve,Math.max(20,target));
            budget-=count;
            var smooth=fair(resample(dense,length,count),length,blade);
            double measured=smooth.get(count).distance;
            if (measured>.01) result.add(new Stroke(smooth,origin));
        }
        return result;
    }
}
