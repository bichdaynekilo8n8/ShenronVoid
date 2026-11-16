package com.bich.shenron.preview;

import com.bich.shenron.entity.ShenronBossEntity;
import com.bich.shenron.registry.ModEntities;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.event.tick.LevelTickEvent;
import java.nio.file.*;

/** Isolated real-client capture. Production never installs this fixture. */
@EventBusSubscriber(modid="shenronvoid",value=Dist.CLIENT)
public final class SovereignRebirthPreview {
    private static final String[] ANGLES={"front","side","upper","height"};
    private static final Path ROOT=Path.of("../../build/phase5-rebirth");
    private static ShenronBossEntity boss;
    private static volatile int take,id=-1;
    private static volatile long start=Long.MAX_VALUE;
    private static long ready=Long.MIN_VALUE,lastFrame=Long.MIN_VALUE,frameDay;
    private static int image,oldTake=-1,timeMutations;
    private static final java.util.Map<String,java.util.List<Integer>> fps=new java.util.LinkedHashMap<>();
    private static final java.util.Set<String> sampled=new java.util.HashSet<>(),screens=new java.util.HashSet<>();
    private static boolean wrote,reloadRequested;
    private static java.util.concurrent.CompletableFuture<Void> reload;
    private static void report(){try{
        Files.createDirectories(ROOT);
        Files.writeString(ROOT.resolve("client-checks.txt"),"FPS during PNG capture (not a benchmark): "+fps
                +"\nClient day-time mutations during level rendering: "+timeMutations
                +"\nResource reload completed: "+(reload!=null&&reload.isDone()&&!reload.isCompletedExceptionally())+"\n");
    }catch(Exception e){throw new IllegalStateException(e);}}
    @SubscribeEvent public static void server(LevelTickEvent.Post event){
        if(!(event.getLevel() instanceof ServerLevel level)||level.dimension()!=net.minecraft.world.level.Level.OVERWORLD
                ||level.getServer().getPlayerList().getPlayers().isEmpty()||take>=4)return;
        var player=level.getServer().getPlayerList().getPlayers().getFirst();long now=level.getGameTime();
        if(ready==Long.MIN_VALUE){ready=now+40;player.setGameMode(GameType.SPECTATOR);
            for(int x=-36;x<=36;x++)for(int z=-36;z<=36;z++)level.setBlock(new BlockPos(x,119,z),Blocks.SEA_LANTERN.defaultBlockState(),2);
        }
        if(now<ready)return;
        if(boss==null){
            player.setGameMode(GameType.SPECTATOR);
            if(take==0)player.connection.teleport(0,122,14,180,0);
            else if(take==1)player.connection.teleport(10,123,4,90,0);
            else if(take==2)player.connection.teleport(30,148,42,140,30);
            else player.connection.teleport(0,124,18,180,0);
            boss=ModEntities.SHENRON.get().create(level);boss.moveTo(0,120,4,0,0);
            boss.configurePhaseForCommand(4,null);level.addFreshEntity(boss);id=boss.getId();start=Long.MAX_VALUE;
            ready=now+20;return;
        }
        if(!boss.isPhase5()){
            var body=boss.getPhaseFourLindver();if(body==null)return;
            if(take==3){body.setPos(0,138,4);body.setNoGravity(true);}
            body.hurt(body.damageSources().genericKill(),Float.MAX_VALUE);return;
        }
        if(start==Long.MAX_VALUE){
            start=now-boss.getCinematicElapsed();
            // Phase 4 chooses actual valid ground for Lindver. Frame that real anchor.
            var a=boss.getRebirthAnchor();
            if(take==0)player.connection.teleport(a.x,a.y+.8,a.z+11,180,0);
            else if(take==1)player.connection.teleport(a.x+13,a.y+1,a.z,90,0);
            else if(take==2)player.connection.teleport(a.x+30,a.y+28,a.z+42,144,30);
            else player.connection.teleport(a.x,a.y+2,a.z+18,180,0);
        }
        if(now-start>=410){boss.discard();boss=null;id=-1;take++;ready=now+30;}
    }
    @SubscribeEvent(priority=net.neoforged.bus.api.EventPriority.HIGHEST)
    public static void before(net.neoforged.neoforge.client.event.RenderLevelStageEvent event){
        if(event.getStage()==net.neoforged.neoforge.client.event.RenderLevelStageEvent.Stage.AFTER_SKY)
            frameDay=Minecraft.getInstance().level.getDayTime();
        if(event.getStage()==net.neoforged.neoforge.client.event.RenderLevelStageEvent.Stage.AFTER_LEVEL
                &&Minecraft.getInstance().level.getDayTime()!=frameDay)timeMutations++;
    }
    @SubscribeEvent public static void frame(RenderFrameEvent.Post event){
        var mc=Minecraft.getInstance();mc.options.pauseOnLostFocus=false;
        if(mc.screen!=null){
            String screen=mc.screen.getClass().getSimpleName();if(screens.add(screen))capture(mc,"ui-"+screen+".png");
            if(screen.contains("Accessibility")||screen.contains("Confirm")||screen.contains("Backup"))
                for(var child:mc.screen.children())if(child instanceof net.minecraft.client.gui.components.Button button
                        &&java.util.List.of("Continue","Proceed","I know what I'm doing!").contains(button.getMessage().getString())){
                    mc.execute(button::onPress);break;
                }
        }
        if(take>=4){if(!wrote){wrote=true;report();}mc.stop();return;}
        if(mc.level==null||mc.player==null||mc.screen!=null||mc.isPaused()||start==Long.MAX_VALUE)return;
        long now=mc.level.getGameTime(),age=now-start;
        if(take==3&&age>=272&&!reloadRequested){reloadRequested=true;reload=mc.reloadResourcePacks();}
        if(age>=20&&age<400&&age%20==0&&sampled.add(take+":"+age))
            fps.computeIfAbsent(ANGLES[take],key->new java.util.ArrayList<>()).add(mc.getFps());
        if(age<0||age>406||now==lastFrame||(age&1)!=0||mc.level.getEntity(id)==null)return;
        if(oldTake!=take){oldTake=take;image=0;}lastFrame=now;
        capture(mc,ANGLES[take]+"-"+String.format("%04d",image++)+".png");
    }
    private static void capture(Minecraft mc,String name){
        try(var capture=Screenshot.takeScreenshot(mc.getMainRenderTarget())){
            Path folder=ROOT.resolve("frames").toAbsolutePath().normalize();Files.createDirectories(folder);capture.writeToFile(folder.resolve(name));
        }catch(Exception e){throw new IllegalStateException("preview capture",e);}
    }
}
