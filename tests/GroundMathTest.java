package com.tj.measurement;
import java.util.*;
public class GroundMathTest {
    public static void main(String[] args){
        check(0,0,1.25,.0);check(.01,0,1,0);check(0,.01,1,0);check(.12,-.04,1.2,.13);check(0,0,1,.3);
        double area=GroundMath.area(Arrays.asList(new double[]{0,0},new double[]{10,0},new double[]{10,5},new double[]{0,5}));
        if(Math.abs(area-50)>1e-9)throw new AssertionError("Polygon area");
        System.out.println("PASS: vertical scale, 1 cm horizontal, rotation, combined motion, area");
    }
    static void check(double dx,double dy,double newH,double angle){
        List<double[]> p=new ArrayList<>(),q=new ArrayList<>();
        for(int i=-4;i<=4;i++)for(int j=-3;j<=3;j++){
            double x=i*.08,y=j*.08;p.add(new double[]{x,y});
            double[] a=GroundMath.rotate((x-dx)/newH,(y-dy)/newH,angle);q.add(a);
        }
        GroundMath.Fit f=GroundMath.fit(p,q);if(f==null)throw new AssertionError("Fit rejected");
        double[] d=f.displacement(1);if(Math.hypot(d[0]-dx,d[1]-dy)>1e-8||Math.abs(1/f.scale()-newH)>1e-8)throw new AssertionError("Displacement");
    }
}
