package com.bich.shenron.world.fracture;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("shenronvoid")
@PrefixGameTestTemplate(false)
public final class TrinityGatewayGameTests {
    @GameTest(template="empty", batch="trinity", timeoutTicks=35)
    public static void unavailableRealmRejectsSneakUseWithoutConsumingRelic(GameTestHelper test) {
        var level=test.getLevel();
        var server=level.getServer();
        var storage=level.getDataStorage();
        String key="shenronvoid_fracture_of_reality";
        var previous=FractureData.get(server);
        var fixture=new FractureData();
        var origin=test.absolutePos(new BlockPos(2,22,2));
        var original=new java.util.HashMap<BlockPos,net.minecraft.world.level.block.state.BlockState>();
        var feedback=new java.util.ArrayList<net.minecraft.network.chat.Component>();
        var profile=new com.mojang.authlib.GameProfile(java.util.UUID.randomUUID(),"GatewayTest");
        var player=new net.minecraft.server.level.ServerPlayer(server,level,profile,
                net.minecraft.server.level.ClientInformation.createDefault()) {
            @Override public void displayClientMessage(net.minecraft.network.chat.Component message, boolean overlay) { feedback.add(message); }
        };
        try {
            storage.set(key,fixture);
            for (int x=-5;x<=5;x++) for (int z=-2;z<=12;z++) {
                var floor=origin.offset(x,-1,z);
                level.getChunk(floor);
                set(test,original,floor,Blocks.STONE);
            }
            fixture.returned=fixture.collected=true;
            fixture.energyMask=RelicEnergy.ALL;
            fixture.custody(FractureData.Custody.HELD,player.getUUID(),null,
                    net.minecraft.core.GlobalPos.of(level.dimension(),origin));
            fixture.relicId=java.util.UUID.randomUUID();
            fixture.seal=java.util.UUID.randomUUID();
            var relic=new net.minecraft.world.item.ItemStack(com.bich.shenron.registry.ModItems.SKYFRACTURE_RELIC.get());
            relic.set(RelicComponents.ENERGY.get(),RelicEnergy.ALL);
            relic.set(RelicComponents.ID.get(),fixture.relicId);
            relic.set(RelicComponents.SEAL.get(),fixture.seal);
            player.moveTo(origin.getX()+.5,origin.getY(),origin.getZ()+.5,0,0);
            player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND,relic);
            player.setShiftKeyDown(true);
            var site=GatewayGeometry.inFront(level,player.blockPosition(),player.getDirection(),player);
            test.assertTrue(site!=null && site.base().getZ()>origin.getZ(),"The fixture has a valid site in front");
            relic.getItem().use(level,player,net.minecraft.world.InteractionHand.MAIN_HAND);
            var expected=net.minecraft.network.chat.Component.translatable("message.shenronvoid.gateway.destination");
            test.assertTrue(feedback.contains(expected) && fixture.ritual==null && fixture.portal==null
                    && player.getMainHandItem()==relic && relic.getCount()==1,
                    "An unavailable destination reports the reason and keeps the canonical Relic");
        } finally {
            storage.set(key,previous);
            previous.checkpoint(server);
            original.forEach((pos,state)->level.setBlock(pos,state,2));
        }
        test.succeed();
    }

    @GameTest(template="empty", batch="trinity", timeoutTicks=30)
    public static void caveRiftAdaptsAndWaterSupportsSafeReturn(GameTestHelper test) {
        var level=test.getLevel();
        var base=test.absolutePos(new BlockPos(2,4,2));
        var blocks=new java.util.HashMap<BlockPos,net.minecraft.world.level.block.state.BlockState>();
        try {
            for (int x=-2;x<=2;x++) for (int z=-2;z<=2;z++) {
                set(test,blocks,base.offset(x,-1,z),Blocks.STONE);
                set(test,blocks,base.offset(x,3,z),Blocks.STONE);
                for (int y=0;y<3;y++) set(test,blocks,base.offset(x,y,z),Blocks.AIR);
            }
            var site=GatewayGeometry.adapt(level,base,Direction.NORTH);
            test.assertTrue(site!=null && site.height()==3,"A low ceiling shrinks the actual aperture");
            var center=site.center();
            test.assertTrue(GatewayGeometry.crosses(site,center.add(0,0,3),center.add(0,0,-3),1.8),"A swift crossing still hits the portal plane");
            set(test,blocks,base.above(),Blocks.STONE);
            test.assertTrue(!GatewayGeometry.fits(level,site),"New terrain blocks the aperture");
            set(test,blocks,base.above(),Blocks.AIR);
            for (int z=-2;z<=2;z++) set(test,blocks,base.offset(0,-1,z),Blocks.WATER);
            test.assertTrue(GatewayGeometry.fits(level,site),"Still water supports a surface crossing");
            var landing=GatewayGeometry.landing(level,site);
            test.assertTrue(landing!=null && com.bich.shenron.world.UnknownRealm.safeGatewayLanding(level,landing),
                    "Return is revalidated above the water surface");
            for (int z=-2;z<=2;z++) set(test,blocks,base.offset(0,-1,z),Blocks.AIR);
            set(test,blocks,base.below(),Blocks.LAVA);
            test.assertTrue(level.getBlockState(base.below()).is(Blocks.LAVA),"The fixture contains lava rather than cooled obsidian");
            test.assertTrue(!GatewayGeometry.fits(level,site),"Lava cannot support a gateway");
        } finally {
            blocks.forEach((pos,state)->level.setBlock(pos,state,2));
        }
        test.succeed();
    }

    private static void set(GameTestHelper helper,java.util.Map<BlockPos,net.minecraft.world.level.block.state.BlockState> original,
                            BlockPos position,net.minecraft.world.level.block.Block block) {
        var level=helper.getLevel();
        original.putIfAbsent(position,level.getBlockState(position));
        level.setBlock(position,block.defaultBlockState(),2);
    }
}
