package com.dsp2.genshinerc.client.render.vfx.lumenfx;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.world.phys.Vec3;

import java.util.List;

/** Sweep a closed UE section. The surface, not just the EF spine, owns shading and UV coordinates. */
final class GercBladeSurface {
    record Row(Vec3 centre, Vec3 width, Vec3 depth) {}
    private final int sides;
    private final double[][] section;
    private final float[] v;

    GercBladeSurface(double[][] controls, int sides) {
        this.sides=sides;
        section=new double[sides][2];
        v=new float[sides+1];
        int n=controls.length;
        // Periodic cubic B-spline. Neither axis nor the UV frame is reset between quads.
        for(int k=0;k<sides;k++) {
            double x=(double)k*n/sides;
            int i=(int)x;
            double t=x-i, a=1-t;
            double[] w={a*a*a,4-6*t*t+3*t*t*t,4-6*a*a+3*a*a*a,t*t*t};
            for(int l=0;l<4;l++) for (int d=0;d<2;d++)
                section[k][d]+=controls[(i+l+n-1)%n][d]*w[l]/6.;
        }
        // Encode the real width coordinate, not the arbitrary numbering of UE profile vertices.
        // Both halves share the same physical ridge. Texture seam is on the invisible inner rail.
        double min=section[0][0], max=section[sides/2][0];
        for(int k=0;k<sides;k++) {
            double x=(section[k][0]-min)/(max-min);
            double angle=Math.acos(Math.max(-1.,Math.min(1.,1.-2.*x)))/(2.*Math.PI);
            v[k]=(float)(k>sides/2 ? 1.-angle : angle);
        }
        v[sides]=1;
    }

    // Filtering the three affine coefficients is equivalent to filtering EVERY generated rail.
    // Physical support is independent of the sample count. Use a common kernel across the section.
    private static Row[] fair(Row[] rows,double length,double blade) {
        int last=rows.length-1;
        int support=Math.min(18,Math.min(last/3,Math.max(3,(int)Math.ceil(.40*blade*last/length))));
        Row[] result=rows.clone();
        for(int i=1;i<last;i++) {
            int r=Math.min(support,Math.min(i,last-i));
            Vec3 centre=Vec3.ZERO,width=Vec3.ZERO,depth=Vec3.ZERO;
            double sum=0;
            for(int k=-r;k<=r;k++) {
                double t=(double)k/(r+1),w=(1.-t*t)*(1.-t*t);
                Row row=rows[i+k];
                centre=centre.add(row.centre.subtract(rows[i].centre).scale(w));
                width=width.add(row.width.scale(w));depth=depth.add(row.depth.scale(w));sum+=w;
            }
            Row input=rows[i];
            Vec3 offset=centre.scale(1./sum),dw=width.scale(1./sum).subtract(input.width),dz=depth.scale(1./sum).subtract(input.depth);
            // Stay near the real blade. Never average across a split or invert a cross section.
            double limit=.09*blade;
            double strain=(offset.length()+.51*dw.length()+.21*dz.length())/limit;
            double mix=1./Math.sqrt(1.+strain*strain);
            Vec3 wide=input.width.add(dw.scale(mix)),normal=input.depth.add(dz.scale(mix));
            Vec3 axis=wide.normalize();normal=normal.subtract(axis.scale(axis.dot(normal)));
            if(wide.dot(input.width)>0 && normal.dot(input.depth)>0)
                result[i]=new Row(input.centre.add(offset.scale(mix)),wide,normal);
        }
        // A second, compact binomial filter on the final rails evens out the transitions
        // into and out of the displacement limit. Keep both endpoints pinned.
        for(int pass=0;pass<3;pass++) {
            Row[] next=result.clone();
            for(int i=1;i<last;i++) {
                Row a=result[i-1], b=result[i], c=result[i+1];
                next[i]=new Row(b.centre.lerp(a.centre.lerp(c.centre,.5),.5),
                        b.width.lerp(a.width.lerp(c.width,.5),.5), b.depth.lerp(a.depth.lerp(c.depth,.5),.5));
            }
            result=next;
        }
        return roundBends(result);
    }

    private static Vec3 blend(Vec3 a, Vec3 b, Vec3 c, Vec3 d, double t) {
        double r=1.-t;
        // Cubic uniform B-spline basis relative to b, for distant world coordinates.
        return b.add(a.subtract(b).scale(r*r*r/6.))
                .add(c.subtract(b).scale((4.-6.*r*r+3.*r*r*r)/6.))
                .add(d.subtract(b).scale(t*t*t/6.));
    }

    private static Vec3 rail(Row r,int flank) {
        return r.centre.add(r.width.scale(.31)).add(r.depth.scale(flank*.105));
    }

    // Budget on the final *two shoulders*, not just the centreline. Both sides get the
    // same extra rows; no T-junctions and no tessellation change across a ring.
    private static Row[] roundBends(Row[] rows) {
        int last=rows.length-1;
        double[] turn=new double[rows.length];
        for(int i=1;i<last;i++) for(int flank=-1;flank<=1;flank+=2) {
            Vec3 p=rail(rows[i],flank);
            Vec3 a=p.subtract(rail(rows[i-1],flank)), b=rail(rows[i+1],flank).subtract(p);
            turn[i]=Math.max(turn[i],Math.atan2(a.cross(b).length(),a.dot(b)));
        }
        var out=new java.util.ArrayList<Row>(rows.length+32);
        int extra=Math.min(64,rows.length/2);
        for(int i=0;i<last;i++) {
            Row a=rows[Math.max(0,i-1)],b=rows[i],c=rows[i+1],d=rows[Math.min(last,i+2)];
            int split=Math.min(extra,Math.min(3,(int)(Math.max(turn[i],turn[i+1])/.0873)));
            if(i==0 || i==last-1)split=0;
            extra-=split;
            for(int m=0;m<=split;m++) {
                double t=(double)m/(split+1);
                out.add(i==0 ? b : new Row(blend(a.centre,b.centre,c.centre,d.centre,t),
                        blend(a.width,b.width,c.width,d.width,t),blend(a.depth,b.depth,c.depth,d.depth,t)));
            }
        }
        out.add(rows[last]);
        return out.toArray(Row[]::new);
    }

    static final class Grid {
        final Vec3[] vertex;
        final float[] incidence, u, arc, side;
        final int[] warp;
        final int count;
        Grid(int rows,int sides) {
            count=rows;vertex=new Vec3[rows*sides];incidence=new float[vertex.length];
            u=new float[rows];arc=new float[rows];side=new float[rows];warp=new int[(rows-1)*sides];
        }
    }

    Grid prepare(Row[] input, double origin, double length, double blade, double scale, Vec3 eye) {
        Row[] rows=fair(input,length,blade);
        int last=rows.length-1;
        Grid grid=new Grid(rows.length,sides);
        Vec3 previous=null;
        double distance=0;
        for(int i=0;i<=last;i++) {
            Row r=rows[i];
            int offset=i*sides;
            for(int k=0;k<sides;k++) grid.vertex[offset+k]=r.centre.add(r.width.scale(section[k][0])).add(r.depth.scale(section[k][1]));
            // Measure U on the finished luminous shoulder, not on the original weapon centre.
            Vec3 shoulder=r.centre.add(r.width.scale(.36));
            if(previous!=null) distance+=Math.max(1.e-7,shoulder.distanceTo(previous));
            previous=shoulder;
            grid.u[i]=(float)distance;
            grid.arc[i]=(float)((origin+distance)/scale);
            grid.side[i]=(float)(.5+.5*r.depth.normalize().dot(eye.subtract(shoulder).normalize()));
        }
        for(int i=0;i<=last;i++) {
            grid.u[i]=(float)Math.min(1.,grid.u[i]/Math.max(1e-7,distance));
            for(int k=0;k<sides;k++) {
                int o=i*sides,p=o+k,q=o+(k+1)%sides;
                Vec3 du=grid.vertex[Math.min(last,i+1)*sides+k].subtract(grid.vertex[Math.max(0,i-1)*sides+k]);
                Vec3 dv=grid.vertex[q].subtract(grid.vertex[o+(k+sides-1)%sides]);
                Vec3 n=du.cross(dv);double nl=n.length();
                grid.incidence[p]=(float)(nl<1.e-10 ? 0. : Math.min(1.,Math.abs(n.dot(eye.subtract(grid.vertex[p]).normalize()))/nl));
                if(i<last) grid.warp[p]=warp(grid.vertex[p],grid.vertex[p+sides],grid.vertex[q],grid.vertex[q+sides]);
            }
        }
        return grid;
    }

    // Q(s,t) = p + s*A + t*B + st*T. Project T into the local patch plane.
    // UV1 is free under NO_OVERLAY: 15 bits per signed coefficient + one corner bit.
    // Reject folded or nearly collinear patches rather than dividing by a tiny Jacobian.
    static int warp(Vec3 p,Vec3 a,Vec3 b,Vec3 d) {
        Vec3 x=a.subtract(p),y=b.subtract(p),z=d.subtract(b).subtract(x);
        double xx=x.lengthSqr(),yy=y.lengthSqr(),xy=x.dot(y),det=xx*yy-xy*xy;
        if (det<=Math.max(1e-19,.002*xx*yy)) return 0;
        double zx=z.dot(x),zy=z.dot(y);
        double m=(zx*yy-zy*xy)/det, n=(zy*xx-zx*xy)/det;
        if (!Double.isFinite(m+n) || Math.min(Math.min(m,n),m+n)<-.83 || Math.max(Math.abs(m),Math.abs(n))>1.95) return 0;
        int first=(int)Math.round(m*8192.)*2,second=(int)Math.round(n*8192.)*2;
        return (first & 65535) | (second<<16);
    }

    private void vertex(Grid g, int i, int k, int warp, int s, int t, int layer, float alpha,
                        PoseStack.Pose pose, VertexConsumer out, Vec3 eye) {
        int id=i*sides+k%sides;
        Vec3 p=g.vertex[id];
        int dist=(int)Math.round(g.arc[i]*2048.);
        out.vertex(pose.pose(),(float)(p.x-eye.x),(float)(p.y-eye.y),(float)(p.z-eye.z))
                .color(g.side[i],g.incidence[id],1f,alpha).uv(layer+g.u[i],v[k])
                .overlayCoords((short)(warp|s),(short)((warp>>>16)|t))
                .uv2((short)dist,dist>>>16).normal(pose.normal(),0,1,0).endVertex();
    }

    int draw(Grid g,int layer,float alpha,PoseStack.Pose pose,VertexConsumer out,Vec3 eye) {
        for(int i=0;i<g.count-1;i++) for(int k=0;k<sides;k++) {
            int w=g.warp[i*sides+k];
            vertex(g,i,k,w,0,0,layer,alpha,pose,out,eye);
            vertex(g,i,k+1,w,0,1,layer,alpha,pose,out,eye);
            vertex(g,i+1,k+1,w,1,1,layer,alpha,pose,out,eye);
            vertex(g,i+1,k,w,1,0,layer,alpha,pose,out,eye);
        }
        return (g.count-1)*sides;
    }
}
