package fr.renblood.medievalcoins.quest;

import com.google.gson.Gson;
import fr.renblood.medievalcoins.api.model.*;
import fr.renblood.medievalcoins.network.OpenNpcQuestInteractionsMessage;
import net.minecraft.gametest.framework.*;
import net.minecraftforge.gametest.*;
import net.minecraft.network.FriendlyByteBuf;
import io.netty.buffer.Unpooled;
import java.util.List;

@GameTestHolder("medieval_coins")
@PrefixGameTestTemplate(false)
public final class QuestRecipientGameTests {
    private static NpcModel npc(String id,String name){var n=new NpcModel();n.npcId=id;n.name=name;n.region="Shaleton";return n;}
    @GameTest(template="quests_empty",timeoutTicks=30)
    public static void legacyItemTargetIsNeverARecipient(GameTestHelper h){
        var q=new Gson().fromJson("{\"completionNpcId\":\"carl\",\"objectives\":[{\"type\":\"ITEM\",\"target\":\"minecraft:bread\",\"count\":3}]}",QuestModel.class);
        var view=QuestRecipients.enrich(q,List.of(npc("carl","Carl Sand")));
        h.assertTrue(QuestRecipients.label(view,view.objectives.get(0)).equals("Carl Sand · Shaleton"),"Legacy item id must fall back to quest recipient");
        h.assertTrue(q.objectives.get(0).recipientName==null,"Shared catalogue is not mutated");h.succeed();
    }
    @GameTest(template="quests_empty",timeoutTicks=30)
    public static void objectiveRecipientOverridesQuestCompletion(GameTestHelper h){
        var q=new Gson().fromJson("{\"npcName\":\"Carl Sand\",\"startNpcId\":\"carl\",\"completionNpcId\":\"carl\",\"objectives\":[{\"type\":\"ITEM\",\"target\":{\"npcId\":\"nagaki\",\"items\":[{\"itemId\":\"minecraft:bread\",\"count\":3}]}}]}",QuestModel.class);
        var view=QuestRecipients.enrich(q,List.of(npc("carl","Carl Sand"),npc("nagaki","Nagaki Rok")));
        h.assertTrue(QuestRecipients.label(view,view.objectives.get(0)).equals("Nagaki Rok · Shaleton"),"Explicit delivery recipient wins over completion NPC");
        h.assertTrue(QuestRecipients.label(view,null).equals("Carl Sand"),"Final validation NPC is distinct");h.succeed();
    }
    @GameTest(template="quests_empty",timeoutTicks=30)
    public static void unknownRecipientDoesNotInventAName(GameTestHelper h){
        var q=new Gson().fromJson("{\"npcName\":\"Start NPC\",\"startNpcId\":\"start\",\"completionNpcId\":\"missing\",\"objectives\":[{\"type\":\"ITEM\",\"target\":\"minecraft:bread\"}]}",QuestModel.class);
        var view=QuestRecipients.enrich(q,List.of());
        h.assertTrue(QuestRecipients.label(view,view.objectives.get(0)).equals("destinataire à renseigner"),"Unknown completion cannot be replaced by the start NPC");h.succeed();
    }
    @GameTest(template="quests_empty",timeoutTicks=30)
    public static void loadingReplyIsAnUpdateNotANewScreen(GameTestHelper h){
        var message=new OpenNpcQuestInteractionsMessage("carl","Carl Sand","skin",List.of(),true,true,"Chargement…");
        var buffer=new FriendlyByteBuf(Unpooled.buffer());
        try{OpenNpcQuestInteractionsMessage.encode(message,buffer);var decoded=OpenNpcQuestInteractionsMessage.decode(buffer);
            h.assertTrue(decoded.updateOnly()&&decoded.loading()&&decoded.error().equals("Chargement…"),"Loading and update flags survive network transfer");}
        finally{buffer.release();}h.succeed();
    }
    @GameTest(template="quests_empty",timeoutTicks=30)
    public static void deliveryOnlyConsumesItemsAtTheNamedNpc(GameTestHelper h)throws Exception {
        var q=new Gson().fromJson("{\"questId\":\"delivery-fixture\",\"completionNpcId\":\"carl\",\"objectives\":[{\"type\":\"ITEM\",\"target\":{\"npcId\":\"nagaki\",\"items\":[{\"itemId\":\"minecraft:bread\",\"count\":3}]}}]}",QuestModel.class);
        var state=new PlayerQuestStateModel();state.quest_id=q.questId;state.questDetails=q;state.status="IN_PROGRESS";
        var player=net.minecraftforge.common.util.FakePlayerFactory.get(h.getLevel(),new com.mojang.authlib.GameProfile(java.util.UUID.randomUUID(),"delivery-fixture"));
        player.getInventory().setItem(0,new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.BREAD,5));
        var handler=fr.renblood.medievalcoins.events.QuestObjectiveHandler.class;
        var identity=Class.forName(handler.getName()+"$NpcIdentity");var constructor=identity.getDeclaredConstructors()[0];constructor.setAccessible(true);
        var method=handler.getDeclaredMethod("evaluateQuestObjectivesForNpc",net.minecraft.server.level.ServerPlayer.class,PlayerQuestStateModel.class,QuestModel.class,identity);method.setAccessible(true);
        method.invoke(null,player,state,q,constructor.newInstance(null,"carl",null));
        h.assertTrue(player.getInventory().countItem(net.minecraft.world.item.Items.BREAD)==5,"Wrong NPC cannot consume requested objects");
        method.invoke(null,player,state,q,constructor.newInstance(null,"nagaki",null));
        method.invoke(null,player,state,q,constructor.newInstance(null,"nagaki",null));
        h.assertTrue(player.getInventory().countItem(net.minecraft.world.item.Items.BREAD)==2,"Named recipient consumes exactly once");h.succeed();
    }
}
