package fr.renblood.medievalcoins.tree;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.*;
import net.minecraft.nbt.*;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraftforge.gametest.*;
import java.util.*;

@GameTestHolder("medieval_coins") @PrefixGameTestTemplate(false)
public final class FirecampGameTests {
    @GameTest(template="quests_empty") public static void campsRoundTripWithOwnerAndDimension(GameTestHelper h) {
        var level=h.getLevel();BlockPos at=h.absolutePos(new BlockPos(1,2,1));level.setBlock(at,Blocks.CAMPFIRE.defaultBlockState(),2);
        UUID owner=UUID.randomUUID();long now=level.getServer().overworld().getGameTime();var data=new FirecampData();data.add(owner,level,List.of(at),now+100);
        var restored=FirecampData.load(data.save(new CompoundTag()));
        h.assertTrue(restored.active(owner,now)&&restored.protectedAt(level.dimension().location().toString(),at,now),"Owner, expiry and spatial protection survive NBT round trip");
        h.assertTrue(!restored.protectedAt("minecraft:the_nether",at,now),"Same coordinates in another dimension are not protected");
        restored.retire(level.getServer(),owner);h.assertTrue(level.getBlockState(at).isAir()&&!restored.active(owner,now),"Retired camp removed in its own loaded chunk");h.succeed();
    }
    @GameTest(template="quests_empty") public static void expiryPreservesReplacementBlocksAndDropsItsIndex(GameTestHelper h) {
        var level=h.getLevel();BlockPos at=h.absolutePos(new BlockPos(2,2,2));UUID owner=UUID.randomUUID();
        level.setBlock(at,Blocks.CAMPFIRE.defaultBlockState(),2);var data=new FirecampData();long now=level.getServer().overworld().getGameTime();data.add(owner,level,List.of(at),now);
        level.setBlock(at,Blocks.STONE.defaultBlockState(),2);data.tick(level.getServer());
        h.assertTrue(level.getBlockState(at).is(Blocks.STONE)&&data.save(new CompoundTag()).getList("Camps",Tag.TAG_COMPOUND).isEmpty(),"Player replacement survives and expired metadata is removed");h.succeed();
    }
    private static CompoundTag serialized(BlockPos pos,String dimension,boolean expired,long deadline) {
        CompoundTag block=new CompoundTag();block.putLong("Pos",pos.asLong());block.put("State",NbtUtils.writeBlockState(Blocks.CAMPFIRE.defaultBlockState()));ListTag blocks=new ListTag();blocks.add(block);
        CompoundTag camp=new CompoundTag();camp.putUUID("Id",UUID.randomUUID());camp.putUUID("Owner",UUID.randomUUID());camp.putString("Dimension",dimension);camp.putLong("Expires",deadline);camp.putBoolean("Expired",expired);camp.put("Blocks",blocks);
        ListTag camps=new ListTag();camps.add(camp);CompoundTag tag=new CompoundTag();tag.put("Camps",camps);return tag;
    }
    @GameTest(template="quests_empty") public static void unloadedExpiredCampNeverLoadsItsChunk(GameTestHelper h) {
        BlockPos far=new BlockPos(2000000,80,2000000);var level=h.getLevel();
        h.assertTrue(level.getChunkSource().getChunkNow(far.getX()>>4,far.getZ()>>4)==null,"Fixture starts outside loaded area");
        var data=FirecampData.load(serialized(far,level.dimension().location().toString(),false,0));data.tick(level.getServer());
        h.assertTrue(level.getChunkSource().getChunkNow(far.getX()>>4,far.getZ()>>4)==null,"Expiry never invokes synchronous loading");
        var row=data.save(new CompoundTag()).getList("Camps",Tag.TAG_COMPOUND).getCompound(0);
        h.assertTrue(row.getBoolean("Expired")&&row.getList("Blocks",Tag.TAG_COMPOUND).size()==1,"Deferred cleanup is durable until the chunk returns");h.succeed();
    }
    @GameTest(template="quests_empty") public static void pendingExpiredCampIsRecoveredAfterRestart(GameTestHelper h) {
        var level=h.getLevel();BlockPos at=h.absolutePos(new BlockPos(3,2,3));level.setBlock(at,Blocks.CAMPFIRE.defaultBlockState(),2);
        var data=FirecampData.load(serialized(at,level.dimension().location().toString(),true,0));data.tick(level.getServer());
        h.assertTrue(level.getBlockState(at).isAir()&&data.save(new CompoundTag()).getList("Camps",Tag.TAG_COMPOUND).isEmpty(),"Expired records also get a startup cleanup attempt");h.succeed();
    }
    @GameTest(template="quests_empty") public static void cleanupBudgetIsLimitedToFourCamps(GameTestHelper h) {
        var level=h.getLevel();var data=new FirecampData();long now=level.getServer().overworld().getGameTime();
        for(int i=0;i<5;i++){BlockPos at=h.absolutePos(new BlockPos(i,4,0));level.setBlock(at,Blocks.CAMPFIRE.defaultBlockState(),2);data.add(UUID.randomUUID(),level,List.of(at),now);}
        data.tick(level.getServer());h.assertTrue(data.save(new CompoundTag()).getList("Camps",Tag.TAG_COMPOUND).size()==1,"Only four due camps handled per tick");
        data.tick(level.getServer());h.assertTrue(data.save(new CompoundTag()).getList("Camps",Tag.TAG_COMPOUND).isEmpty(),"Remaining camp is processed next tick");h.succeed();
    }
    @GameTest(template="quests_empty") public static void expiryTargetsNetherInsteadOfOverworld(GameTestHelper h) {
        var server=h.getLevel().getServer();var nether=server.getLevel(Level.NETHER);BlockPos at=new BlockPos(66,110,66);nether.getChunk(at);
        nether.setBlock(at,Blocks.CAMPFIRE.defaultBlockState(),2);var data=new FirecampData();data.add(UUID.randomUUID(),nether,List.of(at),server.overworld().getGameTime());data.tick(server);
        h.assertTrue(nether.getBlockState(at).isAir(),"Temporary camp is removed in its actual Nether dimension");h.succeed();
    }
    @GameTest(template="quests_empty") public static void firecampCommandCreatesThreeTemporaryBlocks(GameTestHelper h) throws Exception {
        var server=h.getLevel().getServer();var p=new net.minecraft.server.level.ServerPlayer(server,h.getLevel(),new com.mojang.authlib.GameProfile(UUID.randomUUID(),"camp-fixture"));
        p.connection=new net.minecraft.server.network.ServerGamePacketListenerImpl(server,new net.minecraft.network.Connection(net.minecraft.network.protocol.PacketFlow.SERVERBOUND),p){@Override public void send(net.minecraft.network.protocol.Packet<?> packet){}};
        BlockPos origin=h.absolutePos(new BlockPos(1,6,1));p.setPos(origin.getX()+.5,origin.getY(),origin.getZ()+.5);p.setYRot(0);
        BlockPos head=p.blockPosition().relative(p.getDirection(),2),foot=head.relative(p.getDirection()),fire=head.relative(p.getDirection().getClockWise());
        for(BlockPos pos:List.of(head,foot,fire)){h.getLevel().setBlock(pos.below(),Blocks.STONE.defaultBlockState(),2);h.getLevel().setBlock(pos,Blocks.AIR.defaultBlockState(),2);}
        var previous=fr.renblood.medievalcoins.network.PlayerCache.getPlayers();
        var model=new fr.renblood.medievalcoins.api.model.PlayerModel();model.id_minecraft=p.getStringUUID();model.experiences=new fr.renblood.medievalcoins.api.model.PlayerModel.Experiences();
        var job=new fr.renblood.medievalcoins.api.model.PlayerModel.JobExperience();job.progression=Collections.nCopies(10,true);model.experiences.jobs=Map.of("fisherman",job);
        try {
            fr.renblood.medievalcoins.network.PlayerCache.updatePlayer(model);
            int result=server.getCommands().getDispatcher().execute("mc ability firecamp",p.createCommandSourceStack());
            h.assertTrue(result==1&&h.getLevel().getBlockState(head).is(Blocks.RED_BED)&&h.getLevel().getBlockState(foot).is(Blocks.RED_BED)&&h.getLevel().getBlockState(fire).is(Blocks.CAMPFIRE),"Real command keeps both bed halves and fire");
            h.assertTrue(FirecampData.get(server).active(p.getUUID(),server.overworld().getGameTime()),"New camp recorded in world SavedData");
        }finally{FirecampData.get(server).retire(server,p.getUUID());fr.renblood.medievalcoins.network.PlayerCache.setPlayers(previous);}
        h.succeed();
    }

}
