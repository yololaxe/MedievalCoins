package fr.renblood.medievalcoins.merchant;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;
import java.util.function.Supplier;
public record MerchantAction(int requestId,String action,String body){
    public static void encode(MerchantAction m,FriendlyByteBuf b){b.writeVarInt(m.requestId);b.writeUtf(m.action,16);b.writeUtf(m.body,4096);}
    public static MerchantAction decode(FriendlyByteBuf b){return new MerchantAction(b.readVarInt(),b.readUtf(16),b.readUtf(4096));}
    public static void handle(MerchantAction m,Supplier<NetworkEvent.Context> c){var ctx=c.get();ctx.enqueueWork(()->{if(ctx.getSender()!=null)MerchantServer.action(ctx.getSender(),m);});ctx.setPacketHandled(true);}
}
