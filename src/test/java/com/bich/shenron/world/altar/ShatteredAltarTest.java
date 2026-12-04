package com.bich.shenron.world.altar;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import org.junit.jupiter.api.Test;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;

import static com.bich.shenron.world.altar.AltarGeometry.*;
import static org.junit.jupiter.api.Assertions.*;

class ShatteredAltarTest {
    @Test void existingRealmKeepsItsLayoutAndNewRealmUsesColosseum(){
        var legacy=new ShatteredAltarData();
        legacy.selectLayout(true);
        legacy.selectLayout(false);
        assertEquals(ShatteredAltar.VERSION,legacy.layoutVersion());
        var current=new ShatteredAltarData();
        current.selectLayout(false);
        current.generated(-1,0);
        current.selectLayout(true);
        assertEquals(VoidColosseum.VERSION,current.layoutVersion());
        assertEquals(VoidColosseum.VERSION,current.version(-1,0));
        assertEquals(0,current.version(0,0));
    }

    @Test void savedV2LayoutAndGenerationReceiptsNeverBecomeV3(){
        var tag=new CompoundTag();
        tag.putInt("BlueprintVersion",VoidColosseum.V2);
        var receipts=new ListTag();
        var entry=new CompoundTag();
        entry.putLong("Chunk",ShatteredAltar.key(-4,3));
        entry.putInt("Version",VoidColosseum.V2);
        receipts.add(entry);
        tag.put("Chunks",receipts);
        var data=ShatteredAltarData.load(tag,null);
        data.selectLayout(true);
        assertEquals(VoidColosseum.V2,data.layoutVersion());
        assertEquals(VoidColosseum.V2,data.version(-4,3));
        assertEquals(0,data.version(-9,0));
        assertEquals(tag, data.save(new CompoundTag(),null));
        tag.remove("BlueprintVersion");
        assertEquals(VoidColosseum.V2,ShatteredAltarData.load(tag,null).layoutVersion());
    }
    private static final ShatteredAltar BLUEPRINT=ShatteredAltar.blueprint();
    private static final class Built {
        static final Map<Long,ShatteredAltar.ChunkBlueprint> CHUNKS=build();
        private static Map<Long,ShatteredAltar.ChunkBlueprint> build(){var result=new HashMap<Long,ShatteredAltar.ChunkBlueprint>();
            for(int x=-8;x<8;x++)for(int z=-8;z<8;z++)result.put(ShatteredAltar.key(x,z),BLUEPRINT.bake(x,z));return result;}
    }
    private static ShatteredAltar.Original at(int x,int y,int z){var chunk=Built.CHUNKS.get(ShatteredAltar.key(x>>4,z>>4));
        return chunk==null?BLUEPRINT.originalAt(x,y,z):chunk.originalAt(x,y,z);}

    @Test void sixDifferentCombatCourtsAndAllReusableModuleFamiliesExist(){
        assertEquals(6,BLUEPRINT.islands().size());
        Set<String> ids=new HashSet<>();Set<Class<?>> families=new HashSet<>();
        for(var module:BLUEPRINT.modules()){assertTrue(ids.add(module.id()),"stable unique module id");families.add(module.getClass());}
        for(Class<?> type:List.of(PolygonPlatform.class,BrokenArc.class,Bridge.class,Wall.class,Pillar.class,Staircase.class,FloatingDebris.class,RuinFragment.class))
            assertTrue(families.contains(type),type.getSimpleName());
        for(var island:BLUEPRINT.islands()){
            int clear=0;
            for(int x=island.x()-16;x<=island.x()+16;x++)for(int z=island.z()-16;z<=island.z()+16;z++)
                if(!at(x,island.floor(),z).empty()&&at(x,island.floor()+1,z).empty()
                        &&at(x,island.floor()+2,z).empty()&&at(x,island.floor()+3,z).empty())clear++;
            assertTrue(clear>=500,"court needs real clear fighting space: "+island.id()+" = "+clear);
        }
    }

    @Test void chunkOrderCannotChangeOriginalStatesOrEmitAcrossChunkBoundaries(){
        var order=new ArrayList<>(Built.CHUNKS.keySet());Collections.shuffle(order,new Random(37));
        for(long key:order){var previous=Built.CHUNKS.get(key);var next=BLUEPRINT.bake(previous.chunkX(),previous.chunkZ());
            assertArrayEquals(previous.packed(),next.packed());
            next.emit((x,y,z,material,zone)->{
                assertEquals(next.chunkX(),x>>4);assertEquals(next.chunkZ(),z>>4);
                assertTrue(x*x+z*z<128*128&&y>=ShatteredAltar.MIN_Y&&y<ShatteredAltar.MAX_Y);
                assertEquals(material,BLUEPRINT.originalAt(x,y,z).material());
                assertEquals(zone,BLUEPRINT.originalAt(x,y,z).zone());
            });
        }
        assertThrows(IllegalArgumentException.class,()->Built.CHUNKS.get(ShatteredAltar.key(0,0)).originalAt(-1,0,0));
    }

    @Test void voidCutsAreMacroscopicAndTheArchitectureIsNotMirrorSymmetric(){
        int occupied=0,area=0,asymmetric=0,ringOccupied=0,ringEmpty=0;
        for(int x=-127;x<128;x++)for(int z=-127;z<128;z++){
            if(x*x+z*z>=128*128)continue;area++;
            boolean solid=false;for(int y=-12;y<=12;y++)if(!at(x,y,z).empty()){solid=true;break;}
            if(solid)occupied++;
            if(at(x,0,z).material()!=at(-x,0,z).material())asymmetric++;
        }
        for(int angle=0;angle<360;angle++){
            int x=(int)Math.round(Math.cos(Math.toRadians(angle))*119),z=(int)Math.round(Math.sin(Math.toRadians(angle))*119);
            boolean solid=false;for(int y=-12;y<=12;y++)if(!at(x,y,z).empty()){solid=true;break;}
            if(solid)ringOccupied++;else ringEmpty++;
        }
        assertTrue(occupied<area*.65,"retain broad void corridors between islands: "+occupied+"/"+area);
        assertTrue(asymmetric>5000,"avoid mirrored architecture");
        assertTrue(ringOccupied>100&&ringEmpty>100,"large missing sectors in the ancient ring");
        System.out.println("SHATTERED_ALTAR_PLAN courts=6 modules="+BLUEPRINT.modules().size()+" footprint="+occupied+" void="+(area-occupied)+" ring_surviving_degrees="+ringOccupied);
    }

    @Test void coreAndAllSixCourtsAreConnectedByBossSizedClearRoutes(){
        // Grounded traversal: one-block transitions, three clear blocks above each floor.
        int[] surface=new int[256*256];Arrays.fill(surface,Integer.MIN_VALUE);
        for(int x=-128;x<128;x++)for(int z=-128;z<128;z++)for(int y=9;y>=-7;y--)
            if(!at(x,y,z).empty()&&at(x,y+1,z).empty()&&at(x,y+2,z).empty()&&at(x,y+3,z).empty()){
                surface[(x+128)*256+z+128]=y;break;
            }
        boolean[] reached=new boolean[surface.length];var queue=new ArrayDeque<Integer>();
        int center=128*256+128;reached[center]=true;queue.add(center);
        while(!queue.isEmpty()){
            int current=queue.remove(),x=current/256,z=current%256;
            for(int dx=-1;dx<=1;dx++)for(int dz=-1;dz<=1;dz++){
                if(dx==0&&dz==0||x+dx<0||x+dx>=256||z+dz<0||z+dz>=256)continue;
                int next=(x+dx)*256+z+dz;
                if(!reached[next]&&surface[next]!=Integer.MIN_VALUE&&Math.abs(surface[next]-surface[current])<=1){reached[next]=true;queue.add(next);}
            }
        }
        for(var island:BLUEPRINT.islands())assertTrue(reached[(island.x()+128)*256+island.z()+128],"isolated combat court: "+island.id());
        assertEquals(0,surface[center]);
    }

    @Test void originalVersionCoreProtectionAndExplicitEmptySpaceAreStable(){
        assertThrows(IllegalArgumentException.class,()->ShatteredAltar.blueprint(ShatteredAltar.VERSION+1));
        assertSame(BLUEPRINT,ShatteredAltar.blueprint(1));
        assertEquals(Material.BEDROCK,at(0,0,0).material());assertEquals(Zone.CORE,at(0,0,0).zone());
        for(int y=1;y<=3;y++)assertTrue(at(0,y,0).empty(),"arrival remains unobstructed");
        assertTrue(at(0,69,0).empty(),"GD02 test platform is not part of this original blueprint");
        assertTrue(BLUEPRINT.originalAt(300,0,300).empty());
        byte[] copy=Built.CHUNKS.get(0L).packed();Arrays.fill(copy,(byte)0);
        assertEquals(Material.BEDROCK,Built.CHUNKS.get(0L).originalAt(0,0,0).material(),"callers cannot mutate original-state buffers");
    }
}
