package fr.renblood.medievalcoins.bank;

import com.google.gson.JsonParser;
import net.minecraft.ChatFormatting;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("medieval_coins")
@PrefixGameTestTemplate(false)
public final class TradeFeedbackGameTests {
    @GameTest(template="quests_empty", timeoutTicks=30)
    public static void purchaseShowsQuantityAndExactDenominations(GameTestHelper h) {
        ItemStack bread = new ItemStack(Items.BREAD, 3);
        bread.setHoverName(Component.literal("Pain du boulanger"));
        var result = TradeFeedback.exchange(bread, 127, false);
        h.assertTrue(result.getString().equals("+3 Pain du boulanger\n−1 pièce de bronze  −63 pièces de fer"), "Purchase must show item and exact base-64 price");
        h.assertTrue(result.getSiblings().get(0).getStyle().getColor().getValue() == ChatFormatting.GREEN.getColor(), "Items gained are green");
        h.assertTrue(result.getSiblings().get(2).getStyle().getColor().getValue() == ChatFormatting.RED.getColor(), "Payment is red");
        h.assertTrue(bread.getCount() == 3, "Formatting must not consume inventory");
        h.succeed();
    }

    @GameTest(template="quests_empty", timeoutTicks=30)
    public static void saleReversesSignsAndKeepsCustomName(GameTestHelper h) {
        ItemStack candle = new ItemStack(Items.CANDLE, 64);
        candle.setHoverName(Component.literal("Bougies du port"));
        var result = TradeFeedback.exchange(candle, 4096 + 64, true);
        h.assertTrue(result.getString().equals("−64 Bougies du port\n+1 pièce d’argent  +1 pièce de bronze"), "Sale must remove items and credit price");
        h.assertTrue(TradeFeedback.money(262144, false).getString().equals("−1 pièce d’or"), "Gold uses exact denomination");
        h.assertTrue(TradeFeedback.money(0, true).getString().isEmpty(), "No zero-value coin lines");
        h.succeed();
    }

    @GameTest(template="quests_empty", timeoutTicks=30)
    public static void contractShowsAllInputsBonusAndPayment(GameTestHelper h) {
        var context = JsonParser.parseString("{\"items\":[{\"item_id\":\"minecraft:bread\",\"quantity\":3},{\"item_id\":\"minecraft:torch\",\"quantity\":16}]}").getAsJsonObject();
        var result = TradeFeedback.contract(context, new ItemStack(Items.DIAMOND, 2), 127);
        String value = result.getString();
        h.assertTrue(value.contains("−3 ") && value.contains("−16 ") && value.contains("+2 ") && value.endsWith("+1 pièce de bronze  +63 pièces de fer"), "Contract lists inputs, optional bonus and coins");
        h.assertTrue(value.split("\n").length == 4, "Contract must not contain generic success or receipt-ID lines");
        var longName = Component.literal("a".repeat(600));
        h.assertTrue(TradeFeedback.hudDetail(longName).length() <= 256, "HUD must respect existing packet string limit");
        h.succeed();
    }
}
