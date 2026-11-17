package com.bich.shenron.world.altar;

import java.util.List;

/** Integer voxel geometry, independent of Level/chunk loading and Minecraft bootstrap. */
public final class AltarGeometry {
    private AltarGeometry() { }
    public enum Zone { CORE, DESTRUCTIBLE, DECORATIVE }
    public enum Material {
        AIR, BEDROCK, BLACKSTONE, BLACKSTONE_BRICKS, CRACKED_BLACKSTONE, BASALT, POLISHED_BASALT,
        STONE_BRICKS, CRACKED_STONE, COBBLESTONE, ANDESITE, CHISELED_STONE,
        STAIRS_NORTH, STAIRS_SOUTH, STAIRS_EAST, STAIRS_WEST,
        DARK_STAIRS_NORTH, DARK_STAIRS_SOUTH, DARK_STAIRS_EAST, DARK_STAIRS_WEST
    }
    public record Point(double x,double z) { }
    public record Bounds(int minX,int minY,int minZ,int maxX,int maxY,int maxZ) {
        public boolean contains(int x,int y,int z){return x>=minX&&x<=maxX&&y>=minY&&y<=maxY&&z>=minZ&&z<=maxZ;}
        public boolean intersectsChunk(int cx,int cz){return maxX>=cx*16&&minX<=cx*16+15&&maxZ>=cz*16&&minZ<=cz*16+15;}
    }
    public record Palette(Material stone,Material secondary,Material worn,Material trim) {
        public Material at(int x,int y,int z,long seed){int n=Math.floorMod(hash(x,y,z,seed),100);
            return n<16?secondary:n<29?worn:stone;}
        public Material stairs(double dx,double dz){Material step=AltarGeometry.stairs(dx,dz);
            return stone==Material.BLACKSTONE||stone==Material.BLACKSTONE_BRICKS
                    ?Material.values()[step.ordinal()+4]:step;}
    }
    public interface Module {
        String id(); Bounds bounds(); Zone zone();
        /** Null leaves other modules untouched; AIR is an explicit original corridor void. */
        Material sample(int x,int y,int z);
    }
    public record PolygonPlatform(String id,List<Point> vertices,int top,int minDepth,int maxDepth,
                                  Palette palette,Zone zone,long seed) implements Module {
        public PolygonPlatform { vertices=List.copyOf(vertices);if(vertices.size()<3||minDepth<1||maxDepth<minDepth)throw new IllegalArgumentException("platform"); }
        @Override public Bounds bounds(){return polygonBounds(vertices,top-maxDepth+1,top);}
        @Override public Material sample(int x,int y,int z){
            if(y>top||y<top-maxDepth+1||!inside(vertices,x,z))return null;
            double edge=edgeDistance(vertices,x,z);
            int depth=Math.clamp(minDepth+(int)(edge*.32)+(hash(x>>2,0,z>>2,seed)&3),minDepth,maxDepth);
            return y>=top-depth+1?palette.at(x,y,z,seed):null;
        }
    }
    public record BrokenArc(String id,int centerX,int centerZ,int innerRadius,int outerRadius,
                            double startDegrees,double endDegrees,int top,int depth,
                            Palette palette,Zone zone,long seed) implements Module {
        public BrokenArc {if(innerRadius<1||outerRadius<=innerRadius||endDegrees<=startDegrees||endDegrees-startDegrees>=180)throw new IllegalArgumentException("broken arc");}
        @Override public Bounds bounds(){return new Bounds(centerX-outerRadius,top-depth+1,centerZ-outerRadius,centerX+outerRadius,top,centerZ+outerRadius);}
        @Override public Material sample(int x,int y,int z){
            if(y>top||y<top-depth+1)return null;
            double dx=x-centerX,dz=z-centerZ,r=Math.hypot(dx,dz),a=Math.toDegrees(Math.atan2(dz,dx));
            while(a<startDegrees)a+=360;
            if(a>endDegrees)return null;
            double taper=Math.min(1,Math.min(a-startDegrees,endDegrees-a)/4);
            double middle=(innerRadius+outerRadius)*.5,half=(outerRadius-innerRadius)*.5;
            if(Math.abs(r-middle)>half*taper)return null;
            int cut=Math.floorMod(hash(x>>1,0,z>>1,seed),3);
            return y>=top-depth+1+cut?palette.at(x,y,z,seed):null;
        }
    }
    public record Bridge(String id,Point from,int fromY,Point to,int toY,int width,int depth,
                         Palette palette,Zone zone,long seed) implements Module {
        public Bridge {if(width<3||depth<1||from.equals(to))throw new IllegalArgumentException("bridge");}
        @Override public Bounds bounds(){int r=(width+1)/2;return new Bounds((int)Math.floor(Math.min(from.x,to.x))-r,
                Math.min(fromY,toY)-depth+1,(int)Math.floor(Math.min(from.z,to.z))-r,
                (int)Math.ceil(Math.max(from.x,to.x))+r,Math.max(fromY,toY)+4,(int)Math.ceil(Math.max(from.z,to.z))+r);}
        @Override public Material sample(int x,int y,int z){
            double dx=to.x-from.x,dz=to.z-from.z,len2=dx*dx+dz*dz,t=((x-from.x)*dx+(z-from.z)*dz)/len2;
            if(t<0||t>1||Math.abs((x-from.x)*dz-(z-from.z)*dx)/Math.sqrt(len2)>width*.5)return null;
            int top=(int)Math.round(fromY+(toY-fromY)*t);
            // Cut a grounded ramp through a higher landing, instead of hiding the bridge
            // beneath an island lip. Four clear blocks also accommodate the existing bosses.
            if(y>top&&y<=top+4)return Material.AIR;
            if(y>top||y<top-depth+1)return null;
            int previous=(int)Math.round(fromY+(toY-fromY)*(t-1/Math.sqrt(len2)));
            if(y==top&&top!=previous)return palette.stairs(dx*(toY>=fromY?1:-1),dz*(toY>=fromY?1:-1));
            return palette.at(x,y,z,seed);
        }
    }
    public record Wall(String id,Point from,Point to,int base,int height,int thickness,int doorway,
                       Palette palette,Zone zone,long seed) implements Module {
        @Override public Bounds bounds(){int r=thickness+1;return new Bounds((int)Math.min(from.x,to.x)-r,base,(int)Math.min(from.z,to.z)-r,
                (int)Math.max(from.x,to.x)+r,base+height,(int)Math.max(from.z,to.z)+r);}
        @Override public Material sample(int x,int y,int z){
            double dx=to.x-from.x,dz=to.z-from.z,length=Math.hypot(dx,dz),along=((x-from.x)*dx+(z-from.z)*dz)/length;
            if(along<0||along>length||Math.abs((x-from.x)*dz-(z-from.z)*dx)/length>thickness*.5||y<base)return null;
            // A collapsed bay and a usable archway are structural gaps, not surface noise.
            if(along>length*.66&&along<length*.78)return null;
            if(doorway>0&&Math.abs(along-length*.35)<doorway*.5&&y<base+5)return null;
            int roof=base+height-1-Math.floorMod(hash((int)(along/3),0,0,seed),height/3+1);
            return y<=roof?((int)along%5<=1&&y>=roof-1?palette.trim:palette.at(x,y,z,seed)):null;
        }
    }
    public record Pillar(String id,int x,int base,int z,int radius,int height,int fracture,
                         Palette palette,Zone zone,long seed) implements Module {
        @Override public Bounds bounds(){return new Bounds(x-radius-1,base,z-radius-1,x+radius+1,base+height-1,z+radius+1);}
        @Override public Material sample(int px,int y,int pz){
            int dy=y-base,dx=Math.abs(px-x),dz=Math.abs(pz-z),r=dy<2?radius+1:radius;
            if(dy<0||dy>=height||dx>r||dz>r||dx+dz>r*1.7)return null;
            int cut=fracture==0?0:Math.floorMod(hash(px,0,pz,seed),fracture+1);
            if(dy>=height-cut)return null;
            return dy<2||dy>=height-2?palette.trim:palette.at(px,y,pz,seed);
        }
    }
    public record Staircase(String id,int x,int base,int z,int dirX,int dirZ,int width,int steps,int run,
                            Palette palette,Zone zone,long seed) implements Module {
        public Staircase {if(Math.abs(dirX)+Math.abs(dirZ)!=1||run<1||steps<1)throw new IllegalArgumentException("stairs");}
        @Override public Bounds bounds(){int length=steps*run,r=width/2+1;return new Bounds(Math.min(x,x+dirX*length)-r,base-2,
                Math.min(z,z+dirZ*length)-r,Math.max(x,x+dirX*length)+r,base+steps,Math.max(z,z+dirZ*length)+r);}
        @Override public Material sample(int px,int y,int pz){
            int along=(px-x)*dirX+(pz-z)*dirZ,across=(px-x)*dirZ-(pz-z)*dirX;
            if(along<0||along>=steps*run||Math.abs(across)>width/2||y<base-2)return null;
            int top=base+1+along/run;
            if(y>top)return null;
            return y==top&&along%run==0?palette.stairs(dirX,dirZ):palette.at(px,y,pz,seed);
        }
    }
    public record FloatingDebris(String id,int x,int y,int z,int radiusX,int radiusY,int radiusZ,
                                Palette palette,Zone zone,long seed) implements Module {
        @Override public Bounds bounds(){return new Bounds(x-radiusX,y-radiusY,z-radiusZ,x+radiusX,y+radiusY,z+radiusZ);}
        @Override public Material sample(int px,int py,int pz){
            double dx=(px-x)/(double)radiusX,dy=(py-y)/(double)radiusY,dz=(pz-z)/(double)radiusZ;
            if(dx*dx+dy*dy+dz*dz>1||dx+dy*.7-dz>.95)return null;
            return palette.at(px,py,pz,seed);
        }
    }
    /** A tilted, hollow architectural shell with floor, broken walls and window voids. */
    public static final class RuinFragment implements Module {
        private final String id;private final int x,y,z,width,height,length,thickness;
        private final double[] rotation;private final Bounds bounds;
        private final Palette palette;private final Zone zone;private final long seed;
        public RuinFragment(String id,int x,int y,int z,int width,int height,int length,int thickness,
                            double pitch,double yaw,double roll,Palette palette,Zone zone,long seed){
            this.id=id;this.x=x;this.y=y;this.z=z;this.width=width;this.height=height;this.length=length;this.thickness=thickness;
            this.palette=palette;this.zone=zone;this.seed=seed;
            double a=Math.toRadians(pitch),b=Math.toRadians(yaw),c=Math.toRadians(roll);
            double ca=Math.cos(a),sa=Math.sin(a),cb=Math.cos(b),sb=Math.sin(b),cc=Math.cos(c),sc=Math.sin(c);
            rotation=new double[]{cc*cb,cc*sb*sa-sc*ca,cc*sb*ca+sc*sa,sc*cb,sc*sb*sa+cc*ca,sc*sb*ca-cc*sa,-sb,cb*sa,cb*ca};
            double ex=(Math.abs(rotation[0])*width+Math.abs(rotation[1])*height+Math.abs(rotation[2])*length)*.5+1;
            double ey=(Math.abs(rotation[3])*width+Math.abs(rotation[4])*height+Math.abs(rotation[5])*length)*.5+1;
            double ez=(Math.abs(rotation[6])*width+Math.abs(rotation[7])*height+Math.abs(rotation[8])*length)*.5+1;
            bounds=new Bounds((int)Math.floor(x-ex),(int)Math.floor(y-ey),(int)Math.floor(z-ez),(int)Math.ceil(x+ex),(int)Math.ceil(y+ey),(int)Math.ceil(z+ez));
        }
        @Override public String id(){return id;}@Override public Bounds bounds(){return bounds;}@Override public Zone zone(){return zone;}
        @Override public Material sample(int px,int py,int pz){
            double dx=px-x,dy=py-y,dz=pz-z;
            double a=rotation[0]*dx+rotation[3]*dy+rotation[6]*dz,b=rotation[1]*dx+rotation[4]*dy+rotation[7]*dz,
                    c=rotation[2]*dx+rotation[5]*dy+rotation[8]*dz;
            if(Math.abs(a)>width*.5||Math.abs(b)>height*.5||Math.abs(c)>length*.5)return null;
            if(b>height*.5-1-(a/width+.5)*4)return null;
            boolean floor=b<-height*.5+thickness,wall=Math.abs(a)>width*.5-thickness||Math.abs(c)>length*.5-thickness;
            if(!floor&&!wall)return null;
            if(wall&&!floor&&Math.abs(a)<2.5&&b>-height*.5+3&&b<-height*.5+8)return null;
            return palette.at(px,py,pz,seed);
        }
    }
    public static Material stairs(double dx,double dz){return Math.abs(dx)>Math.abs(dz)?dx>0?Material.STAIRS_EAST:Material.STAIRS_WEST:dz>0?Material.STAIRS_SOUTH:Material.STAIRS_NORTH;}
    public static int hash(int x,int y,int z,long seed){long n=seed^x*0x632BE59BD9B4E019L^y*0x9E3779B97F4A7C15L^z*0x85157AF5D66D9B27L;
        n=(n^(n>>>30))*0xBF58476D1CE4E5B9L;n=(n^(n>>>27))*0x94D049BB133111EBL;return (int)(n^(n>>>31));}
    public static boolean inside(List<Point> polygon,double x,double z){boolean result=false;
        for(int i=0,j=polygon.size()-1;i<polygon.size();j=i++) {Point a=polygon.get(i),b=polygon.get(j);
            if((a.z>z)!=(b.z>z)&&x<(b.x-a.x)*(z-a.z)/(b.z-a.z)+a.x)result=!result;}return result;}
    private static double edgeDistance(List<Point> polygon,double x,double z){double best=Double.MAX_VALUE;
        for(int i=0;i<polygon.size();i++){Point a=polygon.get(i),b=polygon.get((i+1)%polygon.size());double dx=b.x-a.x,dz=b.z-a.z;
            double t=Math.clamp(((x-a.x)*dx+(z-a.z)*dz)/(dx*dx+dz*dz),0,1);best=Math.min(best,Math.hypot(x-a.x-t*dx,z-a.z-t*dz));}return best;}
    private static Bounds polygonBounds(List<Point> p,int bottom,int top){return new Bounds((int)Math.floor(p.stream().mapToDouble(Point::x).min().orElseThrow()),bottom,
            (int)Math.floor(p.stream().mapToDouble(Point::z).min().orElseThrow()),(int)Math.ceil(p.stream().mapToDouble(Point::x).max().orElseThrow()),top,(int)Math.ceil(p.stream().mapToDouble(Point::z).max().orElseThrow()));}
}
