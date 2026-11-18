package fr.renblood.medievalcoins.tree;
import com.mojang.authlib.GameProfile;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.*;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.*;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.gametest.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;

@GameTestHolder("medieval_coins") @PrefixGameTestTemplate(false)
public final class AbilityOptimisationGameTests {
    private static ServerPlayer player(GameTestHelper h) {
        var p=new ServerPlayer(h.getLevel().getServer(),h.getLevel(),new GameProfile(UUID.randomUUID(),"magnet-fixture"));
        var at=h.absolutePos(BlockPos.ZERO);p.setPos(at.getX()+.5,at.getY()+1,at.getZ()+.5);return p;
    }
    private static ItemEntity item(ServerPlayer p,double x) {
        var item=new ItemEntity(p.level(),p.getX()+x,p.getY(),p.getZ(),new ItemStack(Items.STONE));
        item.setDeltaMovement(Vec3.ZERO);return item;
    }
    @GameTest(template="quests_empty") public static void stationaryMagnetScansFiveTimesInsteadOfTwenty(GameTestHelper h) {
        var p=player(h);var item=item(p,2);var searches=new AtomicInteger();var attraction=new MagnetAttraction((level,box)->{searches.incrementAndGet();return List.of(item);});
        for(int tick=0;tick<20;tick++){p.tickCount=tick;item.setDeltaMovement(Vec3.ZERO);attraction.tick(p,3);h.assertTrue(item.getDeltaMovement().length()>.49,"Attraction still updated on every tick");}
        h.assertTrue(searches.get()==5,"Five spatial queries across twenty stationary ticks, not twenty");h.succeed();
    }
    @GameTest(template="quests_empty") public static void magnetRechecksBoundsPickupDelayAndRemovedItems(GameTestHelper h) {
        var p=player(h);var inside=item(p,2);var outside=item(p,3.8);var attraction=new MagnetAttraction((level,box)->List.of(inside,outside));
        inside.setPickUpDelay(10);attraction.tick(p,3);
        h.assertTrue(inside.getDeltaMovement().equals(Vec3.ZERO)&&outside.getDeltaMovement().equals(Vec3.ZERO),"Neither delayed nor margin-only items are pulled");
        p.tickCount++;inside.setNoPickUpDelay();attraction.tick(p,3);h.assertTrue(inside.getDeltaMovement().length()>.49,"Delay expiry is detected without a rescan");
        inside.discard();inside.setDeltaMovement(Vec3.ZERO);p.tickCount++;attraction.tick(p,3);
        h.assertTrue(inside.getDeltaMovement().equals(Vec3.ZERO),"Removed cached entities are ignored");h.succeed();
    }
    @GameTest(template="quests_empty") public static void teleportRespawnAndClockResetInvalidateMagnetCache(GameTestHelper h) {
        var p=player(h);var searches=new AtomicInteger();var attraction=new MagnetAttraction((level,box)->{searches.incrementAndGet();return List.of();});
        p.tickCount=100;attraction.tick(p,3);p.tickCount++;p.setPos(p.getX()+20,p.getY(),p.getZ());attraction.tick(p,3);
        p.tickCount=1;attraction.tick(p,3);attraction.tick(player(h),3);
        h.assertTrue(searches.get()==4,"Teleport, reset clock and new player entity cannot reuse stale/empty results");h.succeed();
    }
    @GameTest(template="quests_empty") public static void newlyDroppedItemsAppearWithinFourTicks(GameTestHelper h) {
        var p=player(h);var spawned=new ArrayList<ItemEntity>();var attraction=new MagnetAttraction((level,box)->List.copyOf(spawned));
        attraction.tick(p,3);var item=item(p,2);spawned.add(item);
        for(int tick=1;tick<=4;tick++){p.tickCount=tick;attraction.tick(p,3);}
        h.assertTrue(item.getDeltaMovement().length()>.49,"New entity enters the attraction cache by the fourth tick");h.succeed();
    }
}
