package fr.renblood.medievalcoins.client.quest;

import fr.renblood.medievalcoins.network.QuestJournalSnapshotMessage;
import java.util.HashMap;
import java.util.Map;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** Only server-filtered personal entries, isolated to the current connection. */
@Mod.EventBusSubscriber(modid="medieval_coins",value=Dist.CLIENT)
public final class ClientQuestJournalCache {
    private static final Map<String,QuestJournalSnapshotMessage> CATEGORIES=new HashMap<>();
    private ClientQuestJournalCache() {}
    public static QuestJournalSnapshotMessage get(String category){return CATEGORIES.get(category);}
    public static void put(QuestJournalSnapshotMessage snapshot){if(snapshot.error()==null||snapshot.error().isBlank())CATEGORIES.put(snapshot.category(),snapshot);}
    @SubscribeEvent public static void login(ClientPlayerNetworkEvent.LoggingIn event){CATEGORIES.clear();fr.renblood.medievalcoins.client.gui.QuestScreen.updateObjectiveProgress(null);}
    @SubscribeEvent public static void logout(ClientPlayerNetworkEvent.LoggingOut event){CATEGORIES.clear();fr.renblood.medievalcoins.client.gui.QuestScreen.updateObjectiveProgress(null);}
}
