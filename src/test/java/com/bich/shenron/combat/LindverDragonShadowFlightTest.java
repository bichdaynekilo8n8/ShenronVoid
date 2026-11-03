package com.bich.shenron.combat;

import com.bich.shenron.combat.LindverDragonShadowFlight.Point;
import com.bich.shenron.combat.LindverDragonShadowFlight.Segment;
import java.util.Random;
import java.util.UUID;

/** Standalone regression suite: run main() with Java 17+; no Minecraft or JUnit dependency. */
public final class LindverDragonShadowFlightTest {
    private static int checks;
    private static int scenarios;

    public static void main(String[] args) {
        run("six axes, diagonals, vertical and negative coordinates", () -> {
            double[][] dirs = {{1,0,0},{-1,0,0},{0,1,0},{0,-1,0},{0,0,1},{0,0,-1},
                    {1,1,1},{-2,3,-4},{0.000001,10,0},{200,0,200}};
            for (double[] d : dirs) verifyFlight(new Point(-105.25, 100.5, -2000.75), new Point(d[0],d[1],d[2]));
        });
        run("exact final step and no post-range movement", () -> {
            var flight = flight(new Point(1,0,0));
            Segment last = null;
            for (int i=0;i<56;i++) last=flight.advance();
            close(last.from().x(),63.25,1E-10);
            close(last.to().x(),64.0,1E-10);
            close(distance(last.from(),last.to()),0.75,1E-10);
            check(flight.isFinished());
            for (int i=0;i<200;i++) check(flight.advance()==null);
            close(flight.travelled(),64.0,0.0);
        });
        run("10,000 randomized fixed rays", () -> {
            Random random = new Random(131313L);
            for (int i=0;i<10000;i++) verifyFlight(new Point(
                    random.nextDouble()*6E7-3E7, random.nextDouble()*200+50, random.nextDouble()*6E7-3E7),
                    new Point(random.nextDouble()*2-1,random.nextDouble()*2-1,random.nextDouble()*2-1));
        });
        run("target movement or death cannot steer a released ray", () -> {
            var flight = flight(new Point(0,0,1));
            Point target = new Point(0,0,20);
            for (int i=0;i<56;i++) {
                if (i==5) target=new Point(90,90,-90);
                if (i==10) target=null;
                Segment s=flight.advance();
                close(s.to().x(),0.0,0.0);
                close(s.to().y(),0.0,0.0);
            }
            check(target==null);
            check(flight.isFinished());
        });
        run("one contact per UUID over overlapping ticks", () -> {
            var flight = flight(new Point(1,0,0));
            UUID a=UUID.randomUUID(), b=UUID.randomUUID();
            check(flight.claimVictim(a));
            for(int i=0;i<100;i++) check(!flight.claimVictim(a));
            check(flight.claimVictim(b));
            check(flight.hasStruck(a) && flight.hasStruck(b));
            check(!flight.claimVictim(null));
        });
        run("simultaneous/new casts have independent victim sets", () -> {
            UUID victim=UUID.randomUUID();
            var a=flight(new Point(1,0,0)); var b=flight(new Point(0,0,1));
            check(a.claimVictim(victim));check(b.claimVictim(victim));
            check(!a.claimVictim(victim));check(!b.claimVictim(victim));
        });
        run("30 + 2 percent target maximum health", () -> {
            close(LindverDragonShadowFlight.baseDamage(20),30.4F,1E-5);
            close(LindverDragonShadowFlight.baseDamage(1000),50.0,0.0);
            close(LindverDragonShadowFlight.baseDamage(2400),78.0,0.0);
            close(LindverDragonShadowFlight.baseDamage(3000),90.0,0.0);
            close(LindverDragonShadowFlight.baseDamage(0),30.0,0.0);
        });
        run("corrupt HP cannot create NaN, infinity or negative damage", () -> {
            for (double hp:new double[]{-5,Double.NaN,Double.POSITIVE_INFINITY,Double.NEGATIVE_INFINITY})
                close(LindverDragonShadowFlight.baseDamage(hp),30.0,0.0);
            check(Float.isFinite(LindverDragonShadowFlight.baseDamage(Double.MAX_VALUE)));
            close(LindverDragonShadowFlight.baseDamage(Double.MAX_VALUE),Float.MAX_VALUE,0.0);
        });
        run("invalid flight origins/directions are rejected", () -> {
            Point zero=new Point(0,0,0);
            for(Point dir:new Point[]{null,zero,new Point(Double.NaN,1,0),new Point(0,Double.POSITIVE_INFINITY,0),new Point(1E-12,0,0)})
                rejects(() -> new LindverDragonShadowFlight(zero,dir));
            rejects(() -> new LindverDragonShadowFlight(null,new Point(1,0,0)));
            rejects(() -> new LindverDragonShadowFlight(new Point(0,0,Double.NaN),new Point(1,0,0)));
        });
        run("swept collision hits thin targets between endpoints", () -> {
            Segment s=flight(new Point(1,0,0)).advance();
            check(hit(s,0.5,-0.001,-0.001,0.501,0.001,0.001));
            check(!hit(s,1.16,-1,-1,2,1,1));
        });
        run("diagonal broad-phase corner is not a hit", () -> {
            Segment s=new Segment(new Point(0,0,0),new Point(10,0,10));
            check(!hit(s,8,-1,1,9,1,2));
            check(hit(s,4.9,-1,4.9,5.1,1,5.1));
        });
        run("parallel, vertical, reverse and start-inside slabs", () -> {
            check(hit(new Segment(new Point(0,0,0),new Point(0,10,0)),-1,5,-1,1,6,1));
            check(!hit(new Segment(new Point(2,0,0),new Point(2,10,0)),-1,5,-1,1,6,1));
            check(hit(new Segment(new Point(10,0,0),new Point(0,0,0)),4,-1,-1,5,1,1));
            check(hit(new Segment(new Point(0,0,0),new Point(10,0,0)),-1,-1,-1,1,1,1));
        });
        run("grazing boundaries and stationary segment", () -> {
            check(hit(new Segment(new Point(0,1,0),new Point(10,1,0)),4,-1,-1,5,1,1));
            check(hit(new Segment(new Point(0,0,0),new Point(0,0,0)),-1,-1,-1,1,1,1));
            check(!hit(new Segment(new Point(2,0,0),new Point(2,0,0)),-1,-1,-1,1,1,1));
        });
        run("invalid collision inputs fail closed", () -> {
            Segment s=new Segment(new Point(0,0,0),new Point(1,0,0));
            check(!hit(null,-1,-1,-1,1,1,1));
            check(!hit(new Segment(null,null),-1,-1,-1,1,1,1));
            check(!hit(s,Double.NaN,-1,-1,1,1,1));
            check(!hit(s,2,-1,-1,1,1,1));
        });
        run("Minkowski-expanded contact, dodge and block corridors", () -> {
            Segment s=new Segment(new Point(0,0,0),new Point(1.15,0,0));
            check(hit(s,0.5-3.8,-1-2.8,3.7-3.8,0.7+3.8,1+2.8,3.8+3.8));
            check(!hit(s,0.5-3.8,-1-2.8,4.0-3.8,0.7+3.8,1+2.8,4.2+3.8));
            check(hit(s,1-2.6,-2.1,-2.6,2+2.6,1+2.1,1+2.6));
        });
        run("sweep agrees with sampled interior contacts on random segments", () -> {
            Random r=new Random(64L);
            for(int i=0;i<10000;i++) {
                Point a=new Point(r.nextDouble()*100,r.nextDouble()*100,r.nextDouble()*100);
                Point b=new Point(a.x()+r.nextDouble()*10-5,a.y()+r.nextDouble()*10-5,a.z()+r.nextDouble()*10-5);
                double t=r.nextDouble();
                Point p=new Point(a.x()+(b.x()-a.x())*t,a.y()+(b.y()-a.y())*t,a.z()+(b.z()-a.z())*t);
                check(hit(new Segment(a,b),p.x()-0.001,p.y()-0.001,p.z()-0.001,p.x()+0.001,p.y()+0.001,p.z()+0.001));
            }
        });
        System.out.println("PASS: "+scenarios+" scenarios; "+checks+" assertions. Core only; no Minecraft/Gradle build.");
    }

    private static LindverDragonShadowFlight flight(Point d) { return new LindverDragonShadowFlight(new Point(0,0,0),d); }
    private static boolean hit(Segment s,double x,double y,double z,double X,double Y,double Z) {
        return LindverDragonShadowFlight.intersects(s,x,y,z,X,Y,Z);
    }
    private static void verifyFlight(Point origin,Point direction) {
        var f=new LindverDragonShadowFlight(origin,direction); int ticks=0;
        while(!f.isFinished()) {
            Segment s=f.advance();ticks++;
            check(distance(s.from(),s.to())<=LindverDragonShadowFlight.SPEED+1E-8);
            check(f.travelled()<=64.0);
            double d=f.travelled();Point n=f.direction();
            close(s.to().x(),origin.x()+n.x()*d,1E-8);
            close(s.to().y(),origin.y()+n.y()*d,1E-8);
            close(s.to().z(),origin.z()+n.z()*d,1E-8);
        }
        check(ticks==LindverDragonShadowFlight.FLIGHT_TICKS);
        close(f.travelled(),64.0,0.0);check(f.advance()==null);
    }
    private static double distance(Point a,Point b) { return Math.hypot(Math.hypot(a.x()-b.x(),a.y()-b.y()),a.z()-b.z()); }
    private static void run(String name,Runnable body) { body.run();scenarios++;System.out.println("PASS "+name); }
    private static void rejects(Runnable body) {
        try {body.run();throw new AssertionError("Expected invalid direction rejection");}
        catch(IllegalArgumentException expected){checks++;}
    }
    private static void close(double actual,double expected,double eps) { check(Math.abs(actual-expected)<=eps); }
    private static void check(boolean value) { checks++;if(!value)throw new AssertionError("Assertion "+checks); }
}
