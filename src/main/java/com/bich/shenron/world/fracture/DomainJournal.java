package com.bich.shenron.world.fracture;

import com.bich.shenron.mixin.CelestialLightAccess;
import java.io.*;
import java.nio.channels.FileChannel;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.*;
import net.minecraft.network.protocol.game.ClientboundLevelChunkWithLightPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.*;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.storage.ChunkSerializer;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.AABB;

/** A committed manifest always points at an immutable, synced before-image. Recovery replays it in full. */
final class DomainJournal {
    private static final TicketType<UUID> TICKET=TicketType.create("sovereign_field",UUID::compareTo,100);
    private final DomainLayout layout;
    private final List<DomainSnapshot> chunks=new ArrayList<>();
    private final LinkedHashSet<DomainSnapshot> dirty=new LinkedHashSet<>();
    private final ArrayDeque<DomainSnapshot> completed=new ArrayDeque<>();
    private final List<CompletableFuture<?>> lighting=new ArrayList<>(), saves=new ArrayList<>();
    private CompletableFuture<long[]> plan;
    private CompletableFuture<CompoundTag> disk;
    private CompletableFuture<Void> flush;
    private final ListTag before=new ListTag();
    private int loaded,index,stored;
    private int[] remaining;
    private long[] wave;
    private long tickets=-100;
    private boolean restoring, recheck;
    boolean committed;
    private Path file, manifest;
    final AABB bounds;
    DomainJournal(DomainLayout layout) {
        this.layout=layout;
        int r=layout.radius(),x=layout.x(),z=layout.z(),low=layout.floor()-layout.thickness();
        bounds=new AABB(x-r,low,z-r,x+r,low+layout.height(),z+r);
        for(int cx=(x-r)>>4;cx<=(x+r-1)>>4;cx++) for(int cz=(z-r)>>4;cz<=(z+r-1)>>4;cz++) {
            var cp=new ChunkPos(cx,cz);
            double dx=Math.clamp(x,cp.getMinBlockX()+.5,cp.getMaxBlockX()+.5)-x;
            double dz=Math.clamp(z,cp.getMinBlockZ()+.5,cp.getMaxBlockZ()+.5)-z;
            if(dx*dx+dz*dz<=r*r) chunks.add(new DomainSnapshot(layout,cp));
        }
        chunks.sort(Comparator.comparingDouble(s->Math.hypot(s.pos.getMiddleBlockX()-x,s.pos.getMiddleBlockZ()-z)));
    }
    boolean valid(ServerLevel level) {
        return bounds.minY>=level.getMinBuildHeight() && bounds.maxY<=level.getMaxBuildHeight()
                && level.getWorldBorder().isWithinBounds(BlockPos.containing(bounds.minX,bounds.minY,bounds.minZ))
                && level.getWorldBorder().isWithinBounds(BlockPos.containing(bounds.maxX-1,bounds.minY,bounds.maxZ-1));
    }
    private static Path folder(MinecraftServer server) {
        return server.getWorldPath(LevelResource.ROOT).resolve("data/shenron_domains");
    }
    private static void atomic(Path target,CompoundTag tag) throws IOException {
        Files.createDirectories(target.getParent());
        Path tmp=target.resolveSibling(target.getFileName()+".tmp");
        NbtIo.writeCompressed(tag,tmp);
        try(var channel=FileChannel.open(tmp,StandardOpenOption.WRITE)){ channel.force(true); }
        Files.move(tmp,target,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);
    }
    static void discover(MinecraftServer server,FractureData data) {
        if(data.journalsChecked) return;
        Path dir=folder(server);
        if(Files.isDirectory(dir)) try(var files=Files.newDirectoryStream(dir,"*.ready")) {
            for(var path:files) try {
                var d=DomainInstance.load(NbtIo.readCompressed(path,NbtAccounter.create(16777216)));
                if(d==null || !d.inPlace() || !path.getFileName().toString().equals(d.id+".ready"))
                    throw new IOException("Invalid domain manifest "+path);
                var live=data.domains.get(d.owner());
                if(live==null) { data.add(d); live=d; }
                if(data.domains.get(d.owner())!=live || !live.id.equals(d.id) || !d.layout.equals(live.layout))
                    throw new IOException("Conflicting domain "+path);
                live.journal.committed=true;
            } catch(IOException | RuntimeException error) {
                data.journalError=true;
                com.bich.shenron.ShenronMod.LOGGER.error("Keeping unreadable domain journal {}. New fields disabled.",path,error);
            }
        } catch(IOException | DirectoryIteratorException error) {
            data.journalError=true;
            com.bich.shenron.ShenronMod.LOGGER.error("Cannot enumerate domain journals in {}. New fields disabled.",dir,error);
        }
        data.journalsChecked=true;
    }
    private long[] design() {
        long[] order=new long[chunks.size()*256*((layout.height()+15)/16)];
        int n=0;
        for(int i=0;i<chunks.size();i++) {
            var s=chunks.get(i);
            s.plan();
            for(int k=0;k<256;k++) {
                double r=Math.hypot(s.pos.getMinBlockX()+(k&15)+.5-layout.x(),
                        s.pos.getMinBlockZ()+(k>>4)+.5-layout.z())/layout.radius();
                for(int y=0;y<s.high[k];y+=16) {
                    double height=(double)y/Math.max(16,s.high[k]-1);
                    long when=Math.round(65535*(.72*r+.28*height));
                    order[n++]=when<<32 | (long)i<<16 | y<<8 | k;
                }
            }
        }
        Arrays.sort(order,0,n);
        return Arrays.copyOf(order,n);
    }
    private void reset(boolean restore) {
        index=stored=0;
        restoring=restore;
        remaining=new int[chunks.size()];
        for(long task:wave) remaining[(int)task>>>16]++;
        for(var chunk:chunks) chunk.started=false;
        dirty.clear(); completed.clear(); saves.clear(); lighting.clear(); flush=null;
    }
    boolean prepare(ServerLevel level,DomainInstance d,long now,boolean recovery) {
        if(file==null) {
            file=folder(level.getServer()).resolve(d.id+".nbt");
            manifest=file.resolveSibling(d.id+".ready");
            if(recovery) committed=Files.exists(manifest);
            if(recovery && !committed) return true;
            plan=CompletableFuture.supplyAsync(this::design,net.minecraft.Util.backgroundExecutor());
            if(recovery) disk=CompletableFuture.supplyAsync(()->{
                try { return NbtIo.readCompressed(file,NbtAccounter.create(268435456)); }
                catch(IOException ex) { throw new UncheckedIOException(ex); }
            },net.minecraft.Util.ioPool());
        }
        if(recovery && !committed && disk==null) return true;
        if(now-tickets>=40 || now<tickets) {
            if(loaded>0 && (now-tickets>=100 || now<tickets)) recheck=true;
            tickets=now;
            for(var s:chunks) level.getChunkSource().addRegionTicket(TICKET,s.pos,2,d.id,true);
        }
        if(recheck) {
            for(int i=0;i<loaded;i++) {
                var cp=chunks.get(i).pos;
                if(level.getChunkSource().getChunkNow(cp.x,cp.z)==null || !level.areEntitiesLoaded(cp.toLong())) return false;
            }
            recheck=false;
        }
        if(plan==null || !plan.isDone()) return false;
        if(wave==null) { wave=plan.join(); reset(recovery); }
        if(recovery && disk!=null && !disk.isDone()) return false;
        if(recovery && disk!=null && !committed) committed=Files.exists(manifest);
        if(recovery && !committed) return true;
        long end=System.nanoTime()+4500000;
        int budget=Math.max(1,DomainConfig.columns.get()/256);
        while(loaded<chunks.size() && budget-->0) {
            var s=chunks.get(loaded);
            LevelChunk chunk=level.getChunkSource().getChunkNow(s.pos.x,s.pos.z);
            if(chunk==null || !level.areEntitiesLoaded(s.pos.toLong())) return false;
            if(recovery) {
                var root=disk.join();
                var list=root.getList("Chunks",Tag.TAG_COMPOUND);
                if(!d.id.equals(root.getUUID("Id")) || list.size()!=chunks.size()) throw new IllegalStateException("Invalid journal");
                s.load(level,list.getCompound(loaded));
            } else before.add(s.capture(level,chunk));
            loaded++;
            if(System.nanoTime()>=end) return false;
        }
        if(loaded!=chunks.size()) return false;
        if(!recovery && disk==null) {
            var tag=new CompoundTag(); tag.putUUID("Id",d.id); tag.put("Chunks",before);
            var header=d.save();
            disk=CompletableFuture.supplyAsync(()->{
                try {
                    atomic(file,tag);
                    if(!tag.equals(NbtIo.readCompressed(file,NbtAccounter.create(268435456))))
                        throw new IOException("Domain journal verification failed");
                    atomic(manifest,header);
                    return tag;
                }
                catch(IOException ex) { throw new UncheckedIOException(ex); }
            },net.minecraft.Util.ioPool());
        }
        if(!disk.isDone()) return false;
        disk.join();
        committed=true;
        return true;
    }

    private LevelChunk chunk(ServerLevel level,DomainSnapshot s) {
        return Objects.requireNonNull(level.getChunkSource().getChunkNow(s.pos.x,s.pos.z),"Missing domain ticket");
    }
    private void send(ServerLevel level,DomainSnapshot s) {
        var source=level.getChunkSource();
        var players=source.chunkMap.getPlayers(s.pos,false);
        if(players.isEmpty()) return;
        var packet=new ClientboundLevelChunkWithLightPacket(chunk(level,s),source.getLightEngine(),null,null);
        for(var p:players) p.connection.send(packet);
    }
    private void light(ServerLevel level,DomainSnapshot s) {
        var chunk=chunk(level,s);
        s.finish(level,chunk,restoring);
        var engine=level.getChunkSource().getLightEngine();
        ((CelestialLightAccess)engine).shenron$clearChunkLight(s.pos);
        lighting.add(engine.waitForPendingTasks(s.pos.x,s.pos.z).thenCompose(v->engine.initializeLight(chunk,false))
                .thenCompose(c->engine.lightChunk(c,false)).thenAcceptAsync(c->send(level,s),level.getServer()));
    }
    private static boolean finished(List<CompletableFuture<?>> work) {
        for(var f:work) { if(!f.isDone()) return false; f.join(); }
        return true;
    }

    boolean advance(ServerLevel level,double fraction,int budget,boolean restore) {
        if(!committed) return restore;
        if(restore && !restoring) {
            if(lighting.stream().anyMatch(t->!t.isDone())) return false;
            reset(true);
        }
        long end=System.nanoTime()+Math.clamp(8000000L-Math.max(0,level.getServer().getAverageTickTimeNanos()-40000000L)/3,1800000L,8000000L);
        int until=(int)Math.ceil(Math.clamp(fraction,0,1)*wave.length);
        while(index<until && budget>0) {
            long task=wave[restore?wave.length-1-index:index];
            int i=(int)task>>>16,y=(int)(task>>>8)&255,k=(int)task&255;
            var s=chunks.get(i);
            int hi=Math.min(y+16,s.high[k]);
            s.apply(level,chunk(level,s),k,y,hi,restore);
            if(s.changed) dirty.add(s);
            budget-=hi-y;
            index++;
            if(--remaining[i]==0) completed.add(s);
            if((index&63)==0 && System.nanoTime()>=end) break;
        }
        for(int i=0;i<3 && !completed.isEmpty();i++) {
            var s=completed.remove();
            dirty.remove(s);
            light(level,s);
            if(System.nanoTime()>=end) break;
        }
        var it=dirty.iterator();
        for(int i=0;i<3 && it.hasNext() && System.nanoTime()<end;i++) {
            var s=it.next(); it.remove(); send(level,s); s.changed=false;
        }
        if(index<until || fraction<1) return index>=until;
        if(!completed.isEmpty() || !finished(lighting)) return false;
        if(!restore) return true;
        // Persist verified region writes, including the restored tick queues, before unlinking the journal.
        var map=level.getChunkSource().chunkMap;
        for(int i=0;i<2 && stored<chunks.size();i++) {
            var s=chunks.get(stored++);
            var chunk=chunk(level,s);
            level.getPoiManager().flush(s.pos);
            var tag=ChunkSerializer.write(level,chunk);
            net.neoforged.neoforge.common.NeoForge.EVENT_BUS.post(
                    new net.neoforged.neoforge.event.level.ChunkDataEvent.Save(chunk,level,tag));
            saves.add(map.write(s.pos,tag));
            if(System.nanoTime()>=end) break;
        }
        if(stored!=chunks.size() || !finished(saves)) return false;
        if(flush==null) flush=CompletableFuture.runAsync(map::flushWorker,net.minecraft.Util.ioPool());
        if(!flush.isDone()) return false;
        flush.join();
        return true;
    }
    void retry() {
        if(committed && disk!=null && disk.isCompletedExceptionally()) {
            file=null;
            disk=null;
            wave=null;
            loaded=0;
        }
        if(wave!=null && restoring) restoring=false;
    }
    void release(ServerLevel level,UUID id) {
        if(manifest!=null) try {
            Files.deleteIfExists(manifest);
            Files.deleteIfExists(file);
        } catch(IOException ex) { throw new UncheckedIOException(ex); }
        for(var s:chunks) level.getChunkSource().removeRegionTicket(TICKET,s.pos,2,id,true);
    }
}
