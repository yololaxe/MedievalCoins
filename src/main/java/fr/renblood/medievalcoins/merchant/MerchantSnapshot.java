package fr.renblood.medievalcoins.merchant;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import java.util.function.Supplier;
public record MerchantSnapshot(int requestId,boolean open,String body,String error){
    public static void encode(MerchantSnapshot m,FriendlyByteBuf b){b.writeVarInt(m.requestId);b.writeBoolean(m.open);b.writeUtf(m.body,262144);b.writeUtf(m.error,1024);}
    public static MerchantSnapshot decode(FriendlyByteBuf b){return new MerchantSnapshot(b.readVarInt(),b.readBoolean(),b.readUtf(262144),b.readUtf(1024));}
    public static void handle(MerchantSnapshot m,Supplier<NetworkEvent.Context> c){c.get().enqueueWork(()->DistExecutor.unsafeRunWhenOn(Dist.CLIENT,()->()->MerchantScreen.receive(m)));c.get().setPacketHandled(true);}
}
