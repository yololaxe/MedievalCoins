package fr.renblood.medievalcoins.bank;

import com.google.gson.JsonObject;
import fr.renblood.medievalcoins.market.service.MarketMoneyService;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.registries.ForgeRegistries;

/** A confirmed exchange as the player's gains and costs. Never changes inventory or prices. */
public final class TradeFeedback {
    private TradeFeedback() {}

    public static Component exchange(ItemStack item, long amount, boolean selling) {
        MutableComponent summary = Component.empty();
        append(summary, item(item, !selling));
        append(summary, money(amount, selling));
        return summary;
    }

    public static Component contract(JsonObject context, ItemStack bonus, long amount) {
        MutableComponent summary = Component.empty();
        if (context != null && context.has("items") && context.get("items").isJsonArray()) {
            for (var entry : context.getAsJsonArray("items")) {
                JsonObject row = entry.getAsJsonObject();
                ResourceLocation id = ResourceLocation.tryParse(row.get("item_id").getAsString());
                int count = row.get("quantity").getAsInt();
                if (id != null && count > 0 && ForgeRegistries.ITEMS.containsKey(id)) {
                    append(summary, item(new ItemStack(ForgeRegistries.ITEMS.getValue(id), count), false));
                }
            }
        }
        append(summary, item(bonus, true));
        append(summary, money(amount, true));
        return summary;
    }

    public static Component item(ItemStack stack, boolean received) {
        if (stack.isEmpty()) return Component.empty();
        return Component.literal((received ? "+" : "−") + stack.getCount() + " ")
                .append(stack.getHoverName().copy())
                .withStyle(received ? ChatFormatting.GREEN : ChatFormatting.RED);
    }

    public static Component money(long amount, boolean received) {
        if (amount <= 0) return Component.empty();
        MutableComponent line = Component.empty();
        denomination(line, amount / MarketMoneyService.GOLD_COIN_VALUE, "d’or", received);
        amount %= MarketMoneyService.GOLD_COIN_VALUE;
        denomination(line, amount / MarketMoneyService.SILVER_COIN_VALUE, "d’argent", received);
        amount %= MarketMoneyService.SILVER_COIN_VALUE;
        denomination(line, amount / MarketMoneyService.BRONZE_COIN_VALUE, "de bronze", received);
        denomination(line, amount % MarketMoneyService.BRONZE_COIN_VALUE, "de fer", received);
        return line.withStyle(received ? ChatFormatting.GREEN : ChatFormatting.RED);
    }

    public static Component payment(JsonObject receipt) {
        long amount = receipt.has("amount") ? receipt.get("amount").getAsLong() : 0;
        String action = receipt.has("action") ? receipt.get("action").getAsString() : "BUY";
        return money(amount, "SELL".equals(action) || "CLAIM".equals(action) || "REFUND".equals(action));
    }

    public static String hudDetail(Component summary) {
        String text = summary.getString().replace('\n', ' ').replace('\r', ' ');
        return text.length() <= 256 ? text : text.substring(0, 253) + "…";
    }

    private static void denomination(MutableComponent line, long count, String metal, boolean received) {
        if (count == 0) return;
        if (!line.getSiblings().isEmpty()) line.append("  ");
        line.append((received ? "+" : "−") + count + (count == 1 ? " pièce " : " pièces ") + metal);
    }

    private static void append(MutableComponent summary, Component line) {
        if (line.getString().isEmpty()) return;
        if (!summary.getSiblings().isEmpty()) summary.append("\n");
        summary.append(line);
    }
}
