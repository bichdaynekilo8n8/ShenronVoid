package com.bich.shenron.world.altar;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import com.bich.shenron.world.altar.AltarGeometry.Module;

import static com.bich.shenron.world.altar.AltarGeometry.*;

/** Versioned original architecture recipe for legacy arenas. */
public final class ShatteredAltar {
    public static final int VERSION=1, RADIUS=128, MIN_Y=-32, MAX_Y=64;
    public static final long LAYOUT_SEED=0x534841545445524CL;
    private static final Material[] MATERIALS=Material.values();
    private static final Zone[] ZONES=Zone.values();
    public record Island(String id,int x,int floor,int z,int radiusX,int radiusZ) { }
    public record Original(Material material,Zone zone,int version) { public boolean empty(){return material==Material.AIR;} }
    public interface VoxelSink { void place(int x,int y,int z,Material material,Zone zone); }
    private static final Palette FOUNDATION=new Palette(Material.BLACKSTONE,Material.BASALT,Material.CRACKED_BLACKSTONE,Material.BLACKSTONE_BRICKS);
    private static final Palette MASONRY=new Palette(Material.STONE_BRICKS,Material.ANDESITE,Material.CRACKED_STONE,Material.CHISELED_STONE);
    private static final Palette DARK=new Palette(Material.BLACKSTONE_BRICKS,Material.BLACKSTONE,Material.CRACKED_BLACKSTONE,Material.POLISHED_BASALT);
    private static final Palette CORE=new Palette(Material.BEDROCK,Material.BEDROCK,Material.BEDROCK,Material.BEDROCK);
    private static final class Holder { static final ShatteredAltar BLUEPRINT=new ShatteredAltar(); }
    public static ShatteredAltar blueprint(){return Holder.BLUEPRINT;}
    public static ShatteredAltar blueprint(int version){if(version!=VERSION)throw new IllegalArgumentException("Unsupported altar blueprint version: "+version);return blueprint();}

    private final List<Module> modules;
    private final List<Island> islands;
    private final Map<Long,List<Module>> byChunk=new HashMap<>();

    private ShatteredAltar(){
        var pieces=new ArrayList<Module>();
        islands=List.of(new Island("west_court",-87,3,6,29,24),new Island("north_tribune",-51,0,-48,30,25),
                new Island("east_citadel",47,4,-47,32,27),new Island("east_breach",87,-3,23,28,24),
                new Island("south_tribune",35,1,77,34,27),new Island("fallen_sanctum",-38,-4,72,30,26));
        for(int i=0;i<islands.size();i++){
            Island island=islands.get(i);
            pieces.add(new PolygonPlatform(island.id,polygon(island.x,island.z,island.radiusX,island.radiusZ,LAYOUT_SEED+i*73),island.floor,3,12,FOUNDATION,Zone.DESTRUCTIBLE,LAYOUT_SEED+i));
        }
        // Deliberately separate surviving foundations. There was never a complete generated ring.
        double[][] arcs={{-172,-136,1},{-119,-94,7},{-69,-33,4},{-9,21,-5},{43,72,5},{99,121,-2},{142,155,2}};
        for(int i=0;i<arcs.length;i++)pieces.add(new BrokenArc("ring_remnant_"+i,0,0,113,125,arcs[i][0],arcs[i][1],(int)arcs[i][2],7,DARK,Zone.DESTRUCTIBLE,LAYOUT_SEED+100+i));

        // Three unequal core approaches plus an outer chain: six usable combat courts, not six spokes.
        bridge(pieces,"core_north_a",0,0,0,-20,0,-17,8);
        bridge(pieces,"core_north_b",-20,0,-17,-51,0,-48,8);
        bridge(pieces,"core_citadel_a",0,0,0,23,2,-12,9);
        bridge(pieces,"core_citadel_b",23,2,-12,47,4,-47,9);
        bridge(pieces,"core_sanctum_a",0,0,0,-12,-1,24,8);
        bridge(pieces,"core_sanctum_b",-12,-1,24,-38,-4,72,8);
        bridge(pieces,"western_causeway",-51,0,-48,-87,3,6,7);
        bridge(pieces,"western_procession",-87,3,6,-38,-4,72,8);
        bridge(pieces,"citadel_eastern_breach",47,4,-47,87,-3,23,9);
        bridge(pieces,"southern_procession",87,-3,23,35,1,77,8);
        bridge(pieces,"sanctum_tribune_link",35,1,77,-38,-4,72,8);
        bridge(pieces,"west_ring_gate",-100,3,-10,-116,1,-23,7);
        bridge(pieces,"east_ring_breach",99,-3,25,116,-5,34,7);
        bridge(pieces,"south_ring_approach",57,1,85,77,5,91,7);
        bridge(pieces,"north_ring_ascent",-32,0,-58,-27,7,-116,7);

        pieces.add(new Staircase("northern_seating",-52,0,-59,0,-1,29,6,2,MASONRY,Zone.DESTRUCTIBLE,341));
        pieces.add(new Staircase("south_grandstand",36,1,85,0,1,33,7,2,DARK,Zone.DESTRUCTIBLE,342));
        pieces.add(new Staircase("citadel_west_steps",34,4,-47,-1,0,13,5,2,MASONRY,Zone.DESTRUCTIBLE,343));
        pieces.add(new Wall("citadel_rampart",new Point(24,-64),new Point(67,-65),5,14,3,8,MASONRY,Zone.DESTRUCTIBLE,420));
        pieces.add(new Wall("west_court_rampart",new Point(-108,-10),new Point(-110,25),4,13,3,7,DARK,Zone.DESTRUCTIBLE,421));
        pieces.add(new Wall("tribune_back_wall",new Point(17,101),new Point(57,102),6,10,3,6,DARK,Zone.DESTRUCTIBLE,422));
        pieces.add(new Wall("sanctum_split_wall",new Point(-58,83),new Point(-17,92),-3,11,3,7,MASONRY,Zone.DESTRUCTIBLE,423));

        int[][] pillars={{-69,-57,0,22},{-35,-59,0,15},{-73,-34,0,18},{30,-62,4,24},{66,-60,4,18},{62,-33,4,27},
                {-100,-9,3,18},{-100,20,3,24},{82,7,-3,16},{103,30,-3,11},{17,88,1,20},{54,87,1,15},
                {-55,65,-4,23},{-22,86,-4,13},{-53,88,-4,9}};
        for(int i=0;i<pillars.length;i++){int[] p=pillars[i];pieces.add(new Pillar("broken_colonnade_"+i,p[0],p[2]+1,p[1],2,p[3],i%5+1,MASONRY,Zone.DESTRUCTIBLE,500+i));}

        // Habitable tower bases, open gates and collapsed/tilted upper shells.
        tower(pieces,"north_watch",-67,0,-58,10,25,12,4);
        tower(pieces,"citadel_watch",66,4,-52,12,29,-8,-7);
        tower(pieces,"west_gate",-99,3,12,11,21,8,12);
        tower(pieces,"south_watch",49,1,88,10,23,-10,6);
        pieces.add(new RuinFragment("fallen_architrave",-43,8,-72,24,6,7,2,12,24,-16,MASONRY,Zone.DECORATIVE,700));
        pieces.add(new RuinFragment("suspended_gallery",72,16,67,20,13,12,2,-14,-29,11,DARK,Zone.DECORATIVE,701));
        pieces.add(new RuinFragment("severed_ring_tower",-109,20,47,12,23,11,2,17,16,-15,MASONRY,Zone.DECORATIVE,702));
        pieces.add(new RuinFragment("sunken_sanctum_roof",-55,-18,49,25,5,17,2,-12,18,13,DARK,Zone.DECORATIVE,703));
        Random detail=new Random(LAYOUT_SEED^0xDEB215);
        for(int i=0;i<38;i++){
            double a=detail.nextDouble()*Math.PI*2,r=80+detail.nextDouble()*44;
            int x=(int)Math.round(Math.cos(a)*r),z=(int)Math.round(Math.sin(a)*r);
            int y=i%3==0?15+detail.nextInt(16):-12-detail.nextInt(13);
            pieces.add(new FloatingDebris("floating_rubble_"+i,x,y,z,2+detail.nextInt(4),2+detail.nextInt(3),2+detail.nextInt(4),FOUNDATION,Zone.DECORATIVE,900+i));
        }
        // Paint the invariant core last, including its support through bridge intersections.
        pieces.add(new PolygonPlatform("summoning_core",polygon(0,0,13,12,41),0,5,13,CORE,Zone.CORE,41));
        for(int[] p:new int[][]{{-7,-6},{7,-5},{-6,7},{6,7}})
            pieces.add(new Pillar("core_pylon_"+p[0]+"_"+p[1],p[0],1,p[1],1,3,0,CORE,Zone.CORE,42));
        modules=List.copyOf(pieces);
        for(Module piece:modules){Bounds b=piece.bounds();
            if(b.minY()<MIN_Y||b.maxY()>=MAX_Y)throw new IllegalArgumentException("Blueprint exceeds vertical envelope: "+piece.id());
            for(int cx=Math.max(-8,b.minX()>>4);cx<=Math.min(7,b.maxX()>>4);cx++)
                for(int cz=Math.max(-8,b.minZ()>>4);cz<=Math.min(7,b.maxZ()>>4);cz++)
                    byChunk.computeIfAbsent(key(cx,cz),ignored->new ArrayList<>()).add(piece);
        }
        byChunk.replaceAll((key,value)->List.copyOf(value));
    }
    private static void bridge(List<Module> pieces,String id,int x,int y,int z,int tx,int ty,int tz,int width){
        pieces.add(new Bridge(id,new Point(x,z),y,new Point(tx,tz),ty,width,3,DARK,Zone.DESTRUCTIBLE,LAYOUT_SEED^id.hashCode()));
    }
    private static void tower(List<Module> pieces,String id,int x,int floor,int z,int width,int height,double pitch,double roll){
        pieces.add(new PolygonPlatform(id+"_footing",List.of(new Point(x-width*.6,z-width*.6),new Point(x+width*.6,z-width*.6),
                new Point(x+width*.6,z+width*.6),new Point(x-width*.6,z+width*.6)),floor,4,6,FOUNDATION,Zone.DESTRUCTIBLE,id.hashCode()));
        pieces.add(new RuinFragment(id+"_lower",x,floor+5,z,width,10,width,2,0,0,0,MASONRY,Zone.DESTRUCTIBLE,id.hashCode()));
        pieces.add(new Staircase(id+"_stairs",x-width/2+2,floor,z+width/2+2,0,-1,5,5,2,MASONRY,Zone.DESTRUCTIBLE,id.hashCode()+1));
        pieces.add(new RuinFragment(id+"_fractured_upper",x+2,floor+height-6,z-1,width,height-10,width,2,pitch,11,roll,MASONRY,Zone.DESTRUCTIBLE,id.hashCode()+2));
    }
    private static List<Point> polygon(int x,int z,int rx,int rz,long seed){
        Random random=new Random(seed);var points=new ArrayList<Point>();
        for(int i=0;i<8;i++){double angle=i*Math.PI/4,scale=.83+random.nextDouble()*.17;
            points.add(new Point(x+Math.cos(angle)*rx*scale,z+Math.sin(angle)*rz*scale));}return List.copyOf(points);
    }
    public List<Module> modules(){return modules;}
    public List<Island> islands(){return islands;}
    public boolean affects(int cx,int cz){return byChunk.containsKey(key(cx,cz));}
    java.util.Set<Long> occupiedChunks(){return byChunk.keySet();}
    public Original originalAt(int x,int y,int z){
        if(!inEnvelope(x,y,z))return new Original(Material.AIR,null,VERSION);
        List<Module> candidates=byChunk.getOrDefault(key(x>>4,z>>4),List.of());
        for(int i=candidates.size()-1;i>=0;i--){Module module=candidates.get(i);if(!module.bounds().contains(x,y,z))continue;
            Material material=module.sample(x,y,z);if(material!=null)return new Original(material,module.zone(),VERSION);}
        return new Original(Material.AIR,null,VERSION);
    }
    /** A chunk-local, immutable-in-use original-state buffer. No world access is allowed here. */
    public ChunkBlueprint bake(int cx,int cz){
        byte[] voxels=new byte[16*16*(MAX_Y-MIN_Y)];
        for(Module module:byChunk.getOrDefault(key(cx,cz),List.of())){
            Bounds b=module.bounds();
            for(int x=Math.max(cx*16,b.minX());x<=Math.min(cx*16+15,b.maxX());x++)
                for(int z=Math.max(cz*16,b.minZ());z<=Math.min(cz*16+15,b.maxZ());z++)
                    for(int y=b.minY();y<=b.maxY();y++)if(inEnvelope(x,y,z)){
                        Material material=module.sample(x,y,z);
                        if(material!=null)voxels[index(x,y,z)]=(byte)(material.ordinal()|(module.zone().ordinal()<<5));
                    }
        }
        return new ChunkBlueprint(cx,cz,voxels);
    }
    public record ChunkBlueprint(int chunkX,int chunkZ,byte[] packed) {
        public ChunkBlueprint { packed=packed.clone(); }
        @Override public byte[] packed(){return packed.clone();}
        public void emit(VoxelSink sink){for(int y=MIN_Y;y<MAX_Y;y++)for(int z=0;z<16;z++)for(int x=0;x<16;x++){
            int value=packed[((y-MIN_Y)*16+z)*16+x]&255;
            if(value!=0)sink.place(chunkX*16+x,y,chunkZ*16+z,MATERIALS[value&31],ZONES[value>>5]);
        }}
        public Original originalAt(int x,int y,int z){
            if(x>>4!=chunkX||z>>4!=chunkZ)throw new IllegalArgumentException("Cross-chunk blueprint access");
            if(y<MIN_Y||y>=MAX_Y)return new Original(Material.AIR,null,VERSION);
            int value=packed[index(x,y,z)]&255;
            return new Original(MATERIALS[value&31],value==0?null:ZONES[value>>5],VERSION);
        }
    }
    private static int index(int x,int y,int z){return ((y-MIN_Y)*16+(z&15))*16+(x&15);}
    public static long key(int cx,int cz){return (cx&0xFFFFFFFFL)|((long)cz<<32);}
    private static boolean inEnvelope(int x,int y,int z){return x>=-128&&x<128&&z>=-128&&z<128&&y>=MIN_Y&&y<MAX_Y&&x*x+z*z<128*128;}
}
