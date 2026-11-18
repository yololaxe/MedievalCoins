package fr.renblood.medievalcoins.merchant;
import com.google.gson.*;
import fr.renblood.medievalcoins.MedievalCoin;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.network.chat.Component;
import java.util.*;

/** Manual refresh, bounded pages, no polling. Closed screens never reopen on an HTTP response. */
public final class MerchantScreen extends Screen {
    private static int SEQUENCE;
    private JsonObject data;
    private String error="",selected="",city="",qty="16";
    private int tab,page,requestId;
    private boolean busy,started;
    private EditBox amount;
    private final Map<String,String> keys=new HashMap<>();
    public MerchantScreen(){super(Component.literal("Carnet marchand"));}
    public static void receive(MerchantSnapshot m){
        Minecraft mc=Minecraft.getInstance();
        if(m.open()){mc.setScreen(new MerchantScreen());return;}
        if(mc.screen instanceof MerchantScreen screen && screen.requestId==m.requestId()){
            screen.busy=false;screen.error=m.error();JsonObject parsed=JsonParser.parseString(m.body()).getAsJsonObject();
            if(parsed.has("offers"))screen.data=parsed;
            screen.rebuildWidgets();
        }
    }
    private void ask(String action,JsonObject body){
        if(busy)return;
        if(amount!=null)qty=amount.getValue();
        requestId=++SEQUENCE;busy=true;error="";
        MedievalCoin.PACKET_HANDLER.sendToServer(new MerchantAction(requestId,action,body.toString()));
        rebuildWidgets();
    }
    @Override protected void init(){
        clearWidgets();int left=16,right=width-16,span=right-left;boolean compact=height<280;int nav=height-(compact?126:146), controls=height-(compact?96:112), top=compact?80:104;
        button("Actualiser",right-104,compact?8:15,104,()->ask("READ",new JsonObject()));
        button("Marchés",left,compact?32:46,Math.max(70,span/3-4),()->switchTab(0));
        button("Livraisons",left+span/3,compact?32:46,Math.max(70,span/3-4),()->switchTab(1));
        button("Échanges",left+2*span/3,compact?32:46,Math.max(70,span/3),()->switchTab(2));
        if(data==null){if(!started){started=true;ask("READ",new JsonObject());}return;}
        if(tab==0 && data.getAsJsonArray("cities").size()>0){
            List<JsonObject> cities=new ArrayList<>();for(var c:data.getAsJsonArray("cities"))cities.add(c.getAsJsonObject());
            int at=0;for(int i=0;i<cities.size();i++)if(cities.get(i).get("id").getAsString().equals(city))at=i;
            city=cities.get(at).get("id").getAsString();final int current=at;
            button("‹",left,compact?52:76,28,()->{city=cities.get((current+cities.size()-1)%cities.size()).get("id").getAsString();page=0;selected="";rebuildWidgets();});
            button(cityLabel(cities.get(at)),left+32,compact?52:76,span-64,()->{});
            button("›",right-28,compact?52:76,28,()->{city=cities.get((current+1)%cities.size()).get("id").getAsString();page=0;selected="";rebuildWidgets();});
        }
        List<JsonObject> rows=rows();int count=Math.max(1,(nav-top)/24),pages=Math.max(1,(rows.size()+count-1)/count);page=Math.min(page,pages-1);
        int y=tab==0?top:(compact?56:78);
        for(int i=page*count;i<Math.min(rows.size(),(page+1)*count);i++){
            JsonObject row=rows.get(i);String id=rowId(row);
            String label=label(row);if(id.equals(selected))label="› "+label;
            button(label,left,y,span,()->{if(amount!=null)qty=amount.getValue();selected=id;rebuildWidgets();});y+=24;
        }

        button("‹",left,nav,28,()->{page=Math.max(0,page-1);rebuildWidgets();});
        button((page+1)+" / "+pages,left+32,nav,75,()->{});
        button("›",left+111,nav,28,()->{page=Math.min(pages-1,page+1);rebuildWidgets();});
        JsonObject row=rows.stream().filter(r->rowId(r).equals(selected)).findFirst().orElse(null);
        if(tab==0&&row!=null){
            amount=new EditBox(font,left+33,controls,65,20,Component.literal("Quantité"));amount.setMaxLength(3);amount.setFilter(v->v.matches("[0-9]{0,3}"));amount.setValue(qty);addRenderableWidget(amount);
            button("−",left,controls,28,()->adjust(-1));button("+",left+103,controls,28,()->adjust(1));
            boolean source=row.get("source").getAsBoolean();
            Button action=button(source?"Acheter":"Réserver",left+140,controls,Math.max(90,span-140),()->{
                int n=quantity();if(n<1||n>256){error="Choisis entre 1 et 256 objets.";return;}
                JsonObject b=new JsonObject();for(String k:List.of("city_id","item_id","price_version"))b.add(k,row.get(k));b.addProperty("quantity",n);
                if(!source){String key=keys.computeIfAbsent(rowId(row)+":"+n+":"+row.get("price_version"),unused->UUID.randomUUID().toString());b.addProperty("key",key);}
                ask(source?"BUY":"ACCEPT",b);
            });
            java.util.function.Consumer<String> updateQuantity=value->{
                int n=quantity();action.active=!busy&&!row.get("price_required").getAsBoolean()&&n>=1&&n<=256;
                if(n>=1&&n<=256){long total=Math.multiplyExact(row.get(source?"buy_price":"sell_price").getAsLong(),n);action.setMessage(Component.literal((source?"Acheter · ":"Réserver · ")+coins(total)));}
            };amount.setResponder(updateQuantity);updateQuantity.accept(qty);
        }else if(tab==1&&row!=null){
            String state=row.get("state").getAsString();
            if(state.equals("ACCEPTED")){
                button("Livrer les objets",left,controls,Math.max(100,span/2-4),()->{JsonObject b=new JsonObject();b.add("id",row.get("id"));ask("DELIVER",b);});
                button("Annuler la réservation",left+span/2,controls,Math.max(100,span/2),()->{JsonObject b=new JsonObject();b.add("id",row.get("id"));ask("CANCEL",b);});
            }
        }
        button("Fermer",right-100,height-30,100,this::onClose);
    }
    private Button button(String label,int x,int y,int w,Runnable run){Button b=Button.builder(Component.literal(label),v->run.run()).bounds(x,y,w,20).build();b.active=!busy;return addRenderableWidget(b);}
    private int quantity(){try{return Integer.parseInt(amount==null?qty:amount.getValue());}catch(Exception e){return 0;}}
    private void adjust(int delta){qty=String.valueOf(Math.min(256,Math.max(1,quantity()+delta)));if(amount!=null)amount.setValue(qty);}
    private void switchTab(int value){if(amount!=null)qty=amount.getValue();amount=null;tab=value;page=0;selected="";rebuildWidgets();}
    private List<JsonObject> rows(){
        List<JsonObject> rows=new ArrayList<>();if(data==null)return rows;
        for(var entry:data.getAsJsonArray(tab==0?"offers":tab==1?"contracts":"ledger")){
            JsonObject row=entry.getAsJsonObject();if(tab!=0||row.get("city_id").getAsString().equals(city))rows.add(row);
        }return rows;
    }
    private String rowId(JsonObject row){return tab==0?row.get("city_id").getAsString()+":"+row.get("item_id").getAsString():row.get("id").getAsString();}
    private String label(JsonObject row){
        if(tab==0){boolean source=row.get("source").getAsBoolean();return row.get("name").getAsString()+" · "+(row.get("price_required").getAsBoolean()?"prix à définir":(source?"Achat ":"Livraison ")+coins(row.get(source?"buy_price":"sell_price").getAsLong())+" · "+row.get(source?"stock":"demand").getAsInt()+(source?" en stock":" demandés"));}
        if(tab==1)return row.get("quantity").getAsInt()+" "+row.get("name").getAsString()+" → "+row.get("city_name").getAsString()+" · "+state(row.get("state").getAsString());
        return (switch(row.get("action").getAsString()){case "BUY"->"Achat ";case "FEE"->"Traversée ";case "REFUND"->"Remboursement ";default->"Vente ";})+row.get("quantity").getAsInt()+" "+row.get("name").getAsString()+" · "+coins(row.get("amount").getAsLong());
    }
    private static String cityLabel(JsonObject city){
        String name=city.get("name").getAsString();
        if(!city.has("anchor")||city.get("anchor").isJsonNull())return name+" · point à placer";
        JsonObject a=city.getAsJsonObject("anchor");return name+" · X "+a.get("x").getAsInt()+" / Z "+a.get("z").getAsInt();
    }
    private static String state(String value){return switch(value){case "ACCEPTED"->"À livrer";case "DELIVERED"->"Livrée";case "DELIVERING"->"Remise en cours";case "CANCELLED"->"Annulée";case "EXPIRED"->"Expirée";default->"Reçu à vérifier";};}
    private static String coins(long amount){long bronze=amount/64,iron=amount%64;return bronze>0?bronze+" bronze"+(iron>0?" "+iron+" fer":""):iron+" fer";}
    @Override public void render(GuiGraphics g,int mx,int my,float partial){
        renderBackground(g);g.fill(6,6,width-6,height-6,0xF0102028);g.fill(6,6,width-6,8,0xFFD1B674);
        g.drawString(font,"Carnet marchand",16,height<280?12:20,0xE6CD93,false);
        if(data!=null){JsonObject p=data.getAsJsonObject("profile");String summary=p.get("rank").getAsString()+" · "+p.get("xp").getAsInt()+" XP";g.drawString(font,summary,16,height-24,0xAAB9B5,false);
            if(!data.get("enabled").getAsBoolean())g.drawString(font,"Pilote en préparation : points et tarifs à configurer.",16,108,0xD1B674,false);
            JsonObject row=rows().stream().filter(r->rowId(r).equals(selected)).findFirst().orElse(null);
            if(!busy&&error.isEmpty()&&row!=null&&tab==1){JsonObject a=row.getAsJsonObject("anchor");String date=java.time.Instant.ofEpochSecond(row.get("expires_at").getAsLong()).atZone(java.time.ZoneId.systemDefault()).format(java.time.format.DateTimeFormatter.ofPattern("dd/MM HH:mm"));
                g.drawWordWrap(font,Component.literal("Point "+a.get("x")+", "+a.get("z")+" · rayon "+a.get("radius")+" · avant "+date+" · "+coins(row.get("amount").getAsLong())),16,height-(height<280?70:84),width-32,0xB6C1BD);
            }else if(!busy&&error.isEmpty()&&row!=null&&tab==2){String profit=row.get("profit").isJsonNull()?"Coût d’acquisition inconnu":"Résultat connu : "+row.get("profit").getAsString()+" fer";g.drawWordWrap(font,Component.literal(profit),16,height-100,width-32,0xB6C1BD);}
            else if(!busy&&error.isEmpty()&&tab==0)g.drawWordWrap(font,Component.literal("Réserve avant d’acheter. Échange au point de la ville. Aide et marges sur le site."),16,height-(height<280?70:84),width-32,0xA6B5B2);
        }
        if(busy)g.drawString(font,"Vérification…",16,height-51,0xE6CD93,false);
        else if(!error.isEmpty())g.drawWordWrap(font,Component.literal(error),16,height-58,width-32,0xF4A397);
        super.render(g,mx,my,partial);
    }
    @Override public boolean isPauseScreen(){return false;}
}
