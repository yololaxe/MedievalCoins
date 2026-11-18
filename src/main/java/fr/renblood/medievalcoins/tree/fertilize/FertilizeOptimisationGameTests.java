package fr.renblood.medievalcoins.tree.fertilize;
import com.mojang.authlib.GameProfile;
import fr.renblood.medievalcoins.tree.capability.SpecialSlotCapabilityHandler;
import net.minecraft.gametest.framework.*;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.network.*;
import net.minecraft.network.protocol.*;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.item.*;
import net.minecraftforge.gametest.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;

@GameTestHolder("medieval_coins") @PrefixGameTestTemplate(false)
public final class FertilizeOptimisationGameTests {
    @GameTest(template="quests_empty") public static void fullFertilizerSlotSendsNoRedundantPacket(GameTestHelper h) {
        var p=new ServerPlayer(h.getLevel().getServer(),h.getLevel(),new GameProfile(UUID.randomUUID(),"fertilize-fixture"));var packets=new AtomicInteger();
        var connection=new Connection(PacketFlow.SERVERBOUND){@Override public void send(Packet<?> packet){packets.incrementAndGet();}};
        p.connection=new ServerGamePacketListenerImpl(p.server,connection,p);
        var inv=p.getCapability(SpecialSlotCapabilityHandler.SPECIAL_SLOT_CAP).orElseThrow(()->new AssertionError("Missing special slot"));
        inv.setStackInSlot(0,new ItemStack(Items.BONE_MEAL,16));int before=packets.get();
        FertilizeCommand.giveFertilizer(p);h.assertTrue(packets.get()==before&&inv.getStackInSlot(0).getCount()==16,"Full slot needs neither mutation nor sync packet");
        inv.setStackInSlot(0,new ItemStack(Items.BONE_MEAL,15));before=packets.get();FertilizeCommand.giveFertilizer(p);
        h.assertTrue(packets.get()>before&&inv.getStackInSlot(0).getCount()==16,"Actual increment still synchronized");h.succeed();
    }
}
