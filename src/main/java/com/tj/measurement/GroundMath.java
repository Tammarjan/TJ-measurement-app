package com.tj.measurement;

import java.util.*;
/** A planar similarity between gravity-rectified image rays. Coordinates are in units of camera height. */
final class GroundMath {
    static final class Fit {
        final double a,b,tx,ty; final int count; final double rms;
        Fit(double a,double b,double tx,double ty,int n,double rms){this.a=a;this.b=b;this.tx=tx;this.ty=ty;count=n;this.rms=rms;}
        double scale(){return Math.hypot(a,b);}
        double angle(){return Math.atan2(b,a);}
        double error(double[] p,double[] q){return Math.hypot(a*p[0]-b*p[1]+tx-q[0],b*p[0]+a*p[1]+ty-q[1]);}
        // q = (hOld/hNew) R p + t ; camera translation expressed in old camera horizontal axes.
        double[] displacement(double oldHeight){double d=a*a+b*b;return new double[]{-oldHeight*(a*tx+b*ty)/d,-oldHeight*(-b*tx+a*ty)/d};}
    }
    static Fit fit(List<double[]> p,List<double[]> q){
        int n=p.size();if(n<16||q.size()!=n)return null;
        double threshold=.009; Random rng=new Random(61); Fit best=null; int bestN=0; double bestError=Double.MAX_VALUE;
        for(int k=0;k<180;k++){
            int i=rng.nextInt(n),j=rng.nextInt(n);if(i==j)continue;
            double[] u=p.get(i),v=p.get(j),w=q.get(i),z=q.get(j);
            double dx=v[0]-u[0],dy=v[1]-u[1],ex=z[0]-w[0],ey=z[1]-w[1],d=dx*dx+dy*dy;
            if(d<.012)continue;
            double a=(dx*ex+dy*ey)/d,b=(dx*ey-dy*ex)/d;
            Fit candidate=new Fit(a,b,w[0]-a*u[0]+b*u[1],w[1]-b*u[0]-a*u[1],0,0);
            if(candidate.scale()<.65||candidate.scale()>1.5)continue;
            int hits=0;double err=0;for(int l=0;l<n;l++){double e=candidate.error(p.get(l),q.get(l));if(e<threshold){hits++;err+=e*e;}}
            if(hits>bestN||(hits==bestN&&err<bestError)){best=candidate;bestN=hits;bestError=err;}
        }
        if(best==null||bestN<16||bestN<n*.65)return null;
        for(int pass=0;pass<2;pass++){
            double px=0,py=0,qx=0,qy=0;int hits=0;
            for(int i=0;i<n;i++)if(best.error(p.get(i),q.get(i))<threshold){px+=p.get(i)[0];py+=p.get(i)[1];qx+=q.get(i)[0];qy+=q.get(i)[1];hits++;}
            if(hits<16)return null;px/=hits;py/=hits;qx/=hits;qy/=hits;
            double a=0,b=0,d=0,xx=0,yy=0,xy=0;
            for(int i=0;i<n;i++)if(best.error(p.get(i),q.get(i))<threshold){
                double x=p.get(i)[0]-px,y=p.get(i)[1]-py,u=q.get(i)[0]-qx,v=q.get(i)[1]-qy;
                a+=x*u+y*v;b+=x*v-y*u;d+=x*x+y*y;xx+=x*x;yy+=y*y;xy+=x*y;
            }
            if(d<.3||(xx*yy-xy*xy)/(d*d)<.045)return null;
            a/=d;b/=d;best=new Fit(a,b,qx-a*px+b*py,qy-b*px-a*py,hits,0);
        }
        int hits=0;double sq=0;for(int i=0;i<n;i++){double e=best.error(p.get(i),q.get(i));if(e<threshold){hits++;sq+=e*e;}}
        if(hits<16||hits<n*.65)return null;
        Fit f=new Fit(best.a,best.b,best.tx,best.ty,hits,Math.sqrt(sq/hits));
        return f.scale()>=.65&&f.scale()<=1.5&&f.rms<.006?f:null;
    }
    static double dot(double[] a,double[] b){return a[0]*b[0]+a[1]*b[1]+a[2]*b[2];}
    static double[] unit(double[] a){double n=Math.sqrt(dot(a,a));return new double[]{a[0]/n,a[1]/n,a[2]/n};}
    static double[] cross(double[] a,double[] b){return new double[]{a[1]*b[2]-a[2]*b[1],a[2]*b[0]-a[0]*b[2],a[0]*b[1]-a[1]*b[0]};}
    static double[] ray(double u,double v,int orientation,double[] up){
        double x=u,y=-v;
        if(orientation==90){x=-v;y=-u;}else if(orientation==270){x=v;y=u;}else if(orientation==180){x=-u;y=v;}
        double[] r={x,y,-1};double z=-dot(r,up);if(z<.35)return null;
        double[] right=unit(new double[]{1-up[0]*up[0],-up[0]*up[1],-up[0]*up[2]});
        double[] forward=cross(up,right);
        return new double[]{dot(r,right)/z,dot(r,forward)/z};
    }
    static double[] rotate(double x,double y,double a){return new double[]{x*Math.cos(a)-y*Math.sin(a),x*Math.sin(a)+y*Math.cos(a)};}
    static double area(List<double[]> p){double s=0;for(int i=0;i<p.size();i++){double[] a=p.get(i),b=p.get((i+1)%p.size());s+=a[0]*b[1]-a[1]*b[0];}return Math.abs(s)*.5;}
}
