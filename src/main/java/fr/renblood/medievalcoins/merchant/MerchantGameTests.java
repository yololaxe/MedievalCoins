package fr.renblood.medievalcoins.merchant;
import com.google.gson.JsonObject;
import net.minecraft.gametest.framework.*;
import net.minecraftforge.gametest.*;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import com.mojang.authlib.GameProfile;
import java.util.UUID;
import fr.renblood.medievalcoins.bank.CommerceInventory;
@GameTestHolder("medieval_coins")
@PrefixGameTestTemplate(false)
public final class MerchantGameTests {
    private static ServerPlayer player(GameTestHelper h){return new ServerPlayer(h.getLevel().getServer(),h.getLevel(),new GameProfile(UUID.randomUUID(),"merchant-test"));}
    @GameTest(template="quests_empty",timeoutTicks=30)
    public static void tradeRequiresTheCorrectTownAndDimension(GameTestHelper h){
        ServerPlayer p=player(h);p.setPos(-716,72,-1300);
        JsonObject anchor=new JsonObject();anchor.addProperty("x",-716);anchor.addProperty("z",-1300);anchor.addProperty("radius",32);anchor.addProperty("world",p.serverLevel().dimension().location().toString());
        JsonObject row=new JsonObject();row.add("anchor",anchor);
        h.assertTrue(MerchantServer.near(p,row),"Correct trading point is accepted");
        p.setPos(-683,72,-1300);h.assertTrue(!MerchantServer.near(p,row),"Outside radius is refused");
        p.setPos(-716,72,-1300);anchor.addProperty("world","renblood:missing_dimension");h.assertTrue(!MerchantServer.near(p,row),"Matching coordinates in another dimension are refused");h.succeed();
    }
    @GameTest(template="quests_empty",timeoutTicks=30)
    public static void failedDeliveryRestoresEveryItem(GameTestHelper h){
        ServerPlayer p=player(h);p.getInventory().setItem(0,new ItemStack(Items.BREAD,64));p.getInventory().setItem(1,new ItemStack(Items.BREAD,32));
        boolean result=CommerceInventory.mutate(p,()->{p.getInventory().getItem(0).shrink(64);p.getInventory().getItem(1).shrink(16);return false;});
        h.assertTrue(!result&&p.getInventory().getItem(0).getCount()==64&&p.getInventory().getItem(1).getCount()==32,"A cancelled cash delivery restores the complete inventory");h.succeed();
    }
    @GameTest(template="quests_empty",timeoutTicks=30)
    public static void commandLivesUnderMcAndPointIsAdminOnly(GameTestHelper h){
        var root=h.getLevel().getServer().getCommands().getDispatcher().getRoot();var command=root.getChild("mc").getChild("marchand");
        h.assertTrue(command!=null&&command.getCommand()!=null&&command.getChild("point")!=null,"Merchant opens under /mc marchand and exposes setup points");
        ServerPlayer p=player(h);h.assertTrue(!command.getChild("point").canUse(p.createCommandSourceStack()),"Ordinary players cannot move the trade point");h.succeed();
    }
    @GameTest(template="quests_empty",timeoutTicks=30)
    public static void packetsPreserveFrozenQuoteAndRequestIdentity(GameTestHelper h){
        var buffer=new net.minecraft.network.FriendlyByteBuf(io.netty.buffer.Unpooled.buffer());
        try{var message=new MerchantAction(17,"ACCEPT","{\"quantity\":64,\"key\":\"fixture\",\"price_version\":\"frozen\"}");MerchantAction.encode(message,buffer);h.assertTrue(message.equals(MerchantAction.decode(buffer)),"Request identity and quote survive the network");}finally{buffer.release();}h.succeed();
    }
}
