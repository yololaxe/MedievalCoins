package fr.renblood.medievalcoins.quest;

import com.google.gson.Gson;
import fr.renblood.medievalcoins.api.model.NpcModel;
import fr.renblood.medievalcoins.api.model.QuestModel;
import java.util.List;

/** Resolve only the recipients of an already-visible quest, without client HTTP. */
public final class QuestRecipients {
    private static final Gson GSON=new Gson();
    private QuestRecipients() {}
    public static QuestModel enrich(QuestModel original,List<NpcModel> npcs) {
        QuestModel quest=GSON.fromJson(GSON.toJson(original),QuestModel.class);
        NpcModel completion=find(npcs,quest.getCompletionNpcId());
        quest.completionNpcName=completion==null?fallback(quest):completion.name;
        if(quest.objectives!=null)for(var objective:quest.objectives)if(objective!=null){
            String id=recipientId(quest,objective);
            NpcModel recipient=find(npcs,id);
            boolean completionRecipient=blank(id)||same(id,quest.getCompletionNpcId());
            objective.recipientName=recipient!=null?recipient.name:completionRecipient?quest.completionNpcName:"";
            objective.recipientRegion=recipient==null?"":recipient.region;
        }
        return quest;
    }
    public static String recipientId(QuestModel quest,QuestModel.Objective objective) {
        if(objective!=null){
            if(!blank(objective.npcId))return objective.npcId;
            if(objective.target!=null&&objective.target.isJsonObject()){
                var target=objective.target.getAsJsonObject();
                for(String key:List.of("npcId","npc_id"))if(target.has(key)&&target.get(key).isJsonPrimitive()&&!blank(target.get(key).getAsString()))return target.get(key).getAsString();
            }
            // A primitive ITEM target is an item identifier, never a person.
            if(!"ITEM".equalsIgnoreCase(objective.type)&&!"ITEMS".equalsIgnoreCase(objective.type)
                    &&objective.target!=null&&objective.target.isJsonPrimitive())return objective.target.getAsString();
        }
        return quest==null?null:quest.getCompletionNpcId();
    }
    public static String label(QuestModel quest,QuestModel.Objective objective) {
        String name=objective==null?quest.completionNpcName:objective.recipientName;
        if(blank(name)&&quest!=null&&(objective==null||blank(recipientId(quest,objective))||same(recipientId(quest,objective),quest.getCompletionNpcId())))name=fallback(quest);
        if(blank(name))return "destinataire à renseigner";
        String region=objective==null?null:objective.recipientRegion;
        return name+(blank(region)?"":" · "+region);
    }
    private static String fallback(QuestModel quest) {
        if(!blank(quest.completionNpcName))return quest.completionNpcName;
        boolean legacyRecipient=blank(quest.getCompletionNpcId())||same(quest.getCompletionNpcId(),quest.npcId)||same(quest.getCompletionNpcId(),quest.getStartNpcId());
        if(!legacyRecipient)return "";
        if(!blank(quest.npcName))return quest.npcName;
        if(!blank(quest.npc)&&!quest.npc.startsWith("npc_")&&!quest.npc.matches("[0-9a-fA-F-]{32,36}"))return quest.npc;
        return "";
    }
    private static NpcModel find(List<NpcModel> npcs,String id) {
        if(blank(id))return null;
        return npcs.stream().filter(n->n!=null&&(same(id,n.npcId)||same(id,n.name))).findFirst().orElse(null);
    }
    private static boolean blank(String value){return value==null||value.isBlank();}
    private static boolean same(String a,String b){return a!=null&&b!=null&&a.equalsIgnoreCase(b);}
}
