package com.bich.shenron.client.renderer;

import com.bich.shenron.entity.*;
import com.bich.shenron.combat.LindverInvocationRules;
import com.mojang.blaze3d.vertex.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.*;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.*;
import java.util.*;
import static com.bich.shenron.client.renderer.ShenronVfxGeometry.SILVER;

/** One world-space invocation per tracked owner/generation, using real bone captures from both actors. */
@EventBusSubscriber(modid="shenronvoid",value=Dist.CLIENT)
public final class LindverInvocationRenderer {
    private static final int SILVER=0xE8E4FF,CYAN=0x78DFFF,PURPLE=0xAE73FF;
    private static final class Encounter {
        final ShenronBossEntity owner;final UUID generation;
        Vec3 h,c,b,normal,previousSite,site;long handFrame=Long.MIN_VALUE,bodyFrame=Long.MIN_VALUE,siteChanged;
        UUID bodyId;
        Encounter(ShenronBossEntity owner){this.owner=owner;generation=owner.getInvocationGeneration();}
    }
    private static final Map<UUID,Encounter> ENCOUNTERS=new LinkedHashMap<>();
    private static ClientLevel level;
    private static long frame;
    private LindverInvocationRenderer() { }
    public static void clear(){ENCOUNTERS.clear();level=null;}
    public static void reloadListeners(RegisterClientReloadListenersEvent event){event.registerReloadListener((ResourceManagerReloadListener)manager->clear());}
    @SubscribeEvent public static void logout(ClientPlayerNetworkEvent.LoggingOut event){clear();}
    @SubscribeEvent public static void before(RenderFrameEvent.Pre event){frame++;}
    @SubscribeEvent public static void tick(ClientTickEvent.Post event){
        var mc=Minecraft.getInstance();if(level!=mc.level){clear();level=mc.level;}
        if(mc.level==null||mc.player==null){clear();return;}if(mc.isPaused())return;
        Vec3 camera=mc.gameRenderer.getMainCamera().getPosition();
        var bosses=mc.level.getEntitiesOfClass(ShenronBossEntity.class,new AABB(camera,camera).inflate(128),
                b->b.isAlive()&&!b.isRemoved()&&!b.isShadowClone()&&b.isPhaseFourSummoning()&&b.distanceToSqr(camera)<=128*128);
        bosses.sort(Comparator.comparingDouble(b->b.distanceToSqr(camera)));var keep=new HashSet<UUID>();
        for(var owner:bosses.subList(0,Math.min(3,bosses.size()))){
            keep.add(owner.getUUID());Encounter old=ENCOUNTERS.get(owner.getUUID());
            if(old==null||old.owner!=owner||!old.generation.equals(owner.getInvocationGeneration()))ENCOUNTERS.put(owner.getUUID(),new Encounter(owner));
        }
        ENCOUNTERS.keySet().removeIf(id->!keep.contains(id));
    }
    public static void anchors(Entity actor,Vec3 hand,Vec3 chest,Vec3 normal){
        if(actor instanceof ShenronBossEntity owner){
            Encounter e=ENCOUNTERS.get(owner.getUUID());if(e==null||e.owner!=owner)return;
            e.h=hand;e.c=chest;e.normal=normal;e.handFrame=frame;
        }else if(actor instanceof LindverEntity body){
            ShenronBossEntity owner=body.getInvocationOwner();if(owner==null)return;
            Encounter e=ENCOUNTERS.get(owner.getUUID());if(e==null||owner.getInvocationBody()!=body)return;
            e.b=chest;e.bodyId=body.getUUID();e.bodyFrame=frame;
        }
    }
    @SubscribeEvent public static void draw(RenderLevelStageEvent event){
        if (!SkillMeshes.frame(event)) return;
        var mc=Minecraft.getInstance();if(mc.level==null||mc.player==null)return;
        float partial=event.getPartialTick().getGameTimeDeltaPartialTick(false);
        Vec3 camera=event.getCamera().getPosition();
        for(Encounter e:ENCOUNTERS.values()){
            var owner=e.owner;if(!owner.isAlive()||owner.isRemoved()||!owner.isPhaseFourSummoning())continue;
            double t=owner.getCinematicTicks(partial);if(t>=140)continue;
            var body=owner.getInvocationBody();
            boolean materializing=owner.getPhaseFourLindverUUID()!=null;
            Vec3 site=body!=null?body.getPosition(partial):owner.getInvocationGround()==null?null:Vec3.atBottomCenterOf(owner.getInvocationGround());
            if(!Objects.equals(site,e.site)){
                // Before spawn the site is stable; a replacement closes before the new aperture opens.
                if(e.site==null||site==null||e.site.distanceToSqr(site)>.01){e.previousSite=e.site;e.siteChanged=mc.level.getGameTime();}
                e.site=site;
            }
            double siteAge = mc.level.getGameTime() - e.siteChanged + partial;
            if (e.previousSite != null && siteAge < 6)
                portal(e.previousSite, t, materializing, 1 - LindverInvocationRules.smooth(siteAge / 6));
            if (site != null && site.distanceToSqr(camera) < 128 * 128)
                portal(site, t, materializing, e.previousSite == null ? 1 : LindverInvocationRules.smooth((siteAge - 6) / 6));
            if (e.handFrame != frame || e.h == null) continue;
            double gain = LindverInvocationRules.ownerAlpha(t);
            if (e.c != null) SkillMeshes.model(SkillMeshes.Asset.ORB_CORE, owner.getUUID(), e.c,
                    SkillMeshes.FORWARD, .18, .18, .18, gain * .6, t, SkillMeshes.Priority.BODY);
            if (e.normal != null) SkillMeshes.surface(SkillMeshes.Asset.LINDVER_SIGIL, owner.getUUID(), e.h,
                    e.normal, .32, .32, .7 * gain, t, SkillMeshes.Priority.BODY);
            Vec3 endpoint = body == null && !materializing && site != null ? site.add(0, 1.65, 0) : null;
            if (body != null && e.bodyFrame == frame && body.getUUID().equals(e.bodyId) && e.b != null)
                endpoint = site == null ? e.b : site.add(0, 1.65, 0).lerp(e.b, LindverInvocationRules.smooth((t - 100) / 4));
            double alpha = LindverInvocationRules.smooth((t - 40) / 20) * (1 - LindverInvocationRules.smooth((t - 120) / 18));
            if (endpoint != null && alpha > 0) SkillMeshes.beam(SkillMeshes.Asset.ABSORPTION_FLOW,
                    owner.getUUID(), e.h, endpoint, .17, alpha, t, SkillMeshes.Priority.BODY);
        }
    }

    private static void portal(Vec3 at, double t, boolean body, double visibility) {
        double arrival = LindverInvocationRules.smooth((t - 20) / 12);
        double growth = LindverInvocationRules.smooth((t - 20) / 20);
        double alpha = visibility * arrival * (body ? 1 - LindverInvocationRules.smooth((t - 124) / 16) : 1);
        double radius = .3 + 2.3 * growth;
        SkillMeshes.ground(SkillMeshes.Asset.LINDVER_GATE, at, at.add(0, .035, 0), radius, radius,
                .78 * alpha, t, SkillMeshes.Priority.CUE);
        SkillMeshes.model(SkillMeshes.Asset.ULTIMATE_GATE, at, at, SkillMeshes.FORWARD,
                radius, 3.6 * growth, radius, .45 * alpha, t, SkillMeshes.Priority.BODY);
    }
}
