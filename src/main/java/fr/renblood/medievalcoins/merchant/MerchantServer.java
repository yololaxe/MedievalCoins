package fr.renblood.medievalcoins.merchant;
import com.google.gson.*;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.arguments.StringArgumentType;
import fr.renblood.medievalcoins.MedievalCoin;
import fr.renblood.medievalcoins.bank.*;
import fr.renblood.medievalcoins.network.ApiExecutor;
import fr.renblood.medievalcoins.market.service.MarketMoneyService;
import net.minecraft.commands.*;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.nbt.TagParser;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import java.util.*;
import java.util.concurrent.*;

/** No HTTP on the tick thread. The common Commerce journal owns every physical exchange. */
@Mod.EventBusSubscriber(modid=MedievalCoin.MODID)
public final class MerchantServer {
    private static final Map<UUID,Long> RECENT=new HashMap<>();
    private static final Map<UUID,Integer> BUSY=new HashMap<>();
    private static final List<String> CITY_NAMES=List.of("Shaleton","Triomphe","Lone","Isvanore","Fyvelune");
    private MerchantServer(){}
    public static LiteralArgumentBuilder<CommandSourceStack> command(){
        return Commands.literal("marchand").executes(c->{open(c.getSource().getPlayerOrException());return 1;})
            .then(Commands.literal("point").requires(s->s.hasPermission(2))
                .then(Commands.argument("ville",StringArgumentType.string()).suggests((c,b)->SharedSuggestionProvider.suggest(CITY_NAMES,b))
                    .executes(c->{setPoint(c.getSource().getPlayerOrException(),StringArgumentType.getString(c,"ville"));return 1;})));
    }
    public static void open(ServerPlayer p){p.closeContainer();send(p,new MerchantSnapshot(0,true,"{}",""));}
    private static void send(ServerPlayer p,MerchantSnapshot m){if(!p.hasDisconnected())MedievalCoin.PACKET_HANDLER.send(PacketDistributor.PLAYER.with(()->p),m);}
    public static JsonObject request(ServerPlayer p,String path,JsonObject body)throws Exception{
        return body==null?CommerceProtocol.get(p.getStringUUID(),"merchant/"+path):CommerceProtocol.post(p.getStringUUID(),"merchant/"+path,body);
    }
    public static void action(ServerPlayer p,MerchantAction message){
        long now=System.currentTimeMillis();UUID uuid=p.getUUID();
        if(BUSY.containsKey(uuid)||now-RECENT.getOrDefault(uuid,0L)<(message.action().equals("READ")?2000:500)){send(p,new MerchantSnapshot(message.requestId(),false,"{}","Une demande est déjà en cours. Réessaie dans un instant."));return;}
        BUSY.put(uuid,message.requestId());RECENT.put(uuid,now);
        try{ApiExecutor.supply(()->{
            try{
                JsonObject b=JsonParser.parseString(message.body()).getAsJsonObject();
                switch(message.action()){
                    case "READ":return request(p,"notebook",null);
                    case "ACCEPT":request(p,"contracts",b);return request(p,"notebook",null);
                    case "CANCEL":request(p,"contracts/"+id(b)+"/cancel",new JsonObject());return request(p,"notebook",null);
                    case "DELIVER":return request(p,"contracts/"+id(b)+"/delivery",null);
                    case "BUY":{
                        JsonObject cat=request(p,"notebook",null);
                        for(var entry:cat.getAsJsonArray("offers")){
                            JsonObject row=entry.getAsJsonObject();
                            if(row.get("city_id").getAsString().equals(b.get("city_id").getAsString())&&row.get("item_id").getAsString().equals(b.get("item_id").getAsString())){
                                if(!row.get("price_version").getAsString().equals(b.get("price_version").getAsString()))throw new IllegalStateException("Le prix a changé. Actualise le carnet.");
                                row.addProperty("quantity",b.get("quantity").getAsInt());return row;
                            }
                        }throw new IllegalStateException("Offre indisponible.");
                    }
                    default:throw new IllegalStateException("Action inconnue.");
                }
            }catch(Exception e){throw new CompletionException(e);}
        }).whenComplete((data,error)->p.getServer().execute(()->{
            if(error!=null){complete(p,message,null,error);return;}
            if(p.hasDisconnected()){if(Objects.equals(BUSY.get(uuid),message.requestId()))BUSY.remove(uuid);return;}
            if(message.action().equals("BUY")||message.action().equals("DELIVER")){
                try{
                    if(!near(p,data))throw new IllegalStateException("Rends-toi au point de commerce indiqué dans cette ville.");
                    settle(p,message,data).whenComplete((receipt,failure)->{
                        if(failure!=null){p.getServer().execute(()->complete(p,message,null,failure));return;}
                        try{ApiExecutor.supply(()->{try{return request(p,"notebook",null);}catch(Exception e){throw new CompletionException(e);}})
                            .whenComplete((cat,e)->p.getServer().execute(()->complete(p,message,cat,e)));}
                        catch(Exception e){complete(p,message,null,e);}
                    });
                }catch(Exception e){complete(p,message,null,e);}
            }else complete(p,message,data,null);
        }));}catch(Exception e){complete(p,message,null,e);}
    }
    private static String id(JsonObject b){String id=b.get("id").getAsString();if(!id.matches("[a-f0-9]{64}"))throw new IllegalArgumentException("Commande invalide.");return id;}
    public static boolean near(ServerPlayer p,JsonObject row){
        if(!row.has("anchor")||row.get("anchor").isJsonNull())return false;
        JsonObject a=row.getAsJsonObject("anchor");double dx=p.getX()-a.get("x").getAsDouble(),dz=p.getZ()-a.get("z").getAsDouble();
        return p.serverLevel().dimension().location().toString().equals(a.get("world").getAsString())&&dx*dx+dz*dz<=Math.pow(a.get("radius").getAsInt(),2);
    }
    private static CompletableFuture<JsonObject> settle(ServerPlayer p,MerchantAction m,JsonObject row)throws Exception{
        boolean selling=m.action().equals("DELIVER");int qty=row.get("quantity").getAsInt();
        if(qty<1||qty>256)throw new IllegalArgumentException("Quantité de 1 à 256 requise.");
        ItemStack sample=ItemStack.of(TagParser.parseTag(row.get("nbt").getAsString()));
        long unit=row.get(selling?"unit_price":"buy_price").getAsLong();long amount=Math.multiplyExact(unit,qty);
        if(sample.isEmpty()||unit<1)throw new IllegalArgumentException("Échange indisponible.");
        java.util.concurrent.Callable<JsonObject> prepare=()->selling?row.getAsJsonObject("request").deepCopy():
            withItem(CommerceProtocol.request(row.get("business_id").getAsString(),row.get("item_id").getAsString(),row.get("price_version").getAsString(),"BUY",unit,qty,"CASH"),row);
        java.util.function.BooleanSupplier mutate=()->near(p,row)&&CommerceInventory.mutate(p,()->{
            if(selling){
                int count=p.getInventory().items.stream().filter(s->ItemStack.isSameItemSameTags(s,sample)).mapToInt(ItemStack::getCount).sum();if(count<qty)return false;
                int left=qty;for(var stack:p.getInventory().items){if(ItemStack.isSameItemSameTags(stack,sample)){int take=Math.min(left,stack.getCount());stack.shrink(take);left-=take;if(left==0)break;}}
                return MarketMoneyService.giveMoney(p,amount);
            }
            if(!MarketMoneyService.canRemoveMoney(p,amount))return false;MarketMoneyService.removeMoney(p,amount).join();
            int left=qty;while(left>0){ItemStack part=sample.copy();int n=Math.min(left,part.getMaxStackSize());part.setCount(n);if(!p.getInventory().add(part))return false;left-=n;}return true;
        });
        java.util.function.Supplier<Component> summary=()->{ItemStack stack=sample.copy();stack.setCount(qty);return TradeFeedback.exchange(stack,amount,selling);};
        return selling?CommerceService.settleContract(p,UUID.fromString(row.get("key").getAsString()),prepare,mutate,summary):
            CommerceService.settle(p,UUID.randomUUID(),prepare,mutate,()->{},summary);
    }
    private static JsonObject withItem(JsonObject body,JsonObject row){body.addProperty("item_id",row.get("item_id").getAsString());body.addProperty("item_display_name",row.get("name").getAsString());return body;}
    private static void complete(ServerPlayer p,MerchantAction m,JsonObject data,Throwable error){
        if(!p.getServer().isSameThread()){final Throwable failure=error;p.getServer().execute(()->complete(p,m,data,failure));return;}
        if(!Objects.equals(BUSY.get(p.getUUID()),m.requestId()))return;
        BUSY.remove(p.getUUID());String message="";
        if(error!=null){while(error.getCause()!=null)error=error.getCause();message=String.valueOf(error.getMessage());
            int index=message.indexOf('{');if(index>=0)try{JsonObject parsed=JsonParser.parseString(message.substring(index)).getAsJsonObject();if(parsed.has("message"))message=parsed.get("message").getAsString();}catch(Exception ignored){}
            if(message.length()>700)message="Service indisponible. Vérifie tes reçus avant de recommencer.";
        }
        String json=data==null?"{}":data.toString();if(json.length()>262144){json="{}";message="Carnet trop volumineux. Consulte le site.";}
        send(p,new MerchantSnapshot(m.requestId(),false,json,message));
    }
    private static void setPoint(ServerPlayer p,String name){
        int x=p.getBlockX(),z=p.getBlockZ();String world=p.serverLevel().dimension().location().toString();
        try{ApiExecutor.supply(()->{try{
            JsonObject c=request(p,"config",null);boolean found=false;
            for(var v:c.getAsJsonArray("cities")){JsonObject city=v.getAsJsonObject();if(city.get("name").getAsString().equalsIgnoreCase(name)){
                JsonObject anchor=new JsonObject();anchor.addProperty("world",world);anchor.addProperty("x",x);anchor.addProperty("z",z);anchor.addProperty("radius",32);city.add("anchor",anchor);found=true;}}
            if(!found)throw new IllegalArgumentException("Ville absente du pilote.");return request(p,"config",c);
        }catch(Exception e){throw new CompletionException(e);}}).whenComplete((data,error)->p.getServer().execute(()->p.sendSystemMessage(Component.literal(error==null?"Point marchand enregistré pour "+name+" ("+x+", "+z+").":"Point non enregistré : "+error.getMessage()).withStyle(error==null?net.minecraft.ChatFormatting.GREEN:net.minecraft.ChatFormatting.RED))));}
        catch(Exception e){p.sendSystemMessage(Component.literal("Service occupé. Réessaie."));}
    }
    @SubscribeEvent public static void logout(PlayerEvent.PlayerLoggedOutEvent e){RECENT.remove(e.getEntity().getUUID());BUSY.remove(e.getEntity().getUUID());}
    @SubscribeEvent public static void stopped(ServerStoppedEvent e){RECENT.clear();BUSY.clear();}
}
