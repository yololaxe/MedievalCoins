package fr.renblood.medievalcoins.commands;

import com.google.gson.*;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import fr.renblood.medievalcoins.MedievalCoin;
import fr.renblood.medievalcoins.api.model.QuestModel;
import fr.renblood.medievalcoins.events.QuestObjectiveHandler;
import fr.renblood.medievalcoins.network.*;
import fr.renblood.medievalcoins.quest.QuestRecipients;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.registries.ForgeRegistries;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

final class StudioCommand {
    private static final Set<String> BUSY = ConcurrentHashMap.newKeySet();
    private static final Map<MinecraftServer,String> INSTANCES = new WeakHashMap<>();
    private StudioCommand() {}

    static LiteralArgumentBuilder<CommandSourceStack> command() {
        return Commands.literal("atelier").then(Commands.argument("code", StringArgumentType.word())
                .executes(c -> run(c.getSource().getPlayerOrException(), StringArgumentType.getString(c,"code"),false))
                .then(Commands.literal("apercu").executes(c -> run(c.getSource().getPlayerOrException(),
                        StringArgumentType.getString(c,"code"),true))));
    }

    private static int run(ServerPlayer player, String code, boolean preview) {
        if (!code.matches("[0-9a-f]{12}") || !BUSY.add(code)) {
            player.sendSystemMessage(Component.literal("Code invalide ou contrôle déjà en cours.").withStyle(ChatFormatting.RED));
            return 0;
        }
        MinecraftServer server = player.getServer();
        String instance = INSTANCES.computeIfAbsent(server,s -> UUID.randomUUID().toString());
        player.sendSystemMessage(Component.literal("Atelier · " + (preview ? "lecture du brouillon…" : "vérification du terrain…")));
        try {
            ApiExecutor.run(() -> {
                try {
                    var plan = ApiClient.studio(code,player.getStringUUID(),null);
                    if (preview) {
                        preview(server, player, plan);
                        return;
                    }
                    var probes = plan.getAsJsonArray("probes");
                    boolean published = false;
                    for (var raw : probes) if (raw.getAsJsonObject().get("kind").getAsString().equals("quest")) published=true;
                    Set<String> catalogue = published ? QuestObjectiveHandler.reloadStudioCatalogue() : Set.of();
                    var results = server.submit(() -> check(server, probes, catalogue)).join();
                    JsonObject report = new JsonObject();
                    report.add("token",plan.get("token"));
                    report.add("revision",plan.get("revision"));
                    report.addProperty("instance",instance);
                    report.add("results",results);
                    var reply = ApiClient.studio(code,player.getStringUUID(),report);
                    server.execute(() -> {
                        if (player.hasDisconnected()) return;
                        int ok = reply.get("ok").getAsInt();
                        player.sendSystemMessage(Component.literal(plan.get("title").getAsString() + " · " + ok + "/"
                                + results.size() + " contrôles confirmés. Actualise le dossier web.")
                                .withStyle(ok == results.size() ? ChatFormatting.GREEN : ChatFormatting.GOLD));
                        int shown = 0;
                        for (int i=0; i<results.size() && shown<6; i++) {
                            var row = results.get(i).getAsJsonObject();
                            if ("ok".equals(row.get("state").getAsString())) continue;
                            player.sendSystemMessage(Component.literal(probes.get(i).getAsJsonObject().get("id").getAsString()
                                    + " · " + row.get("message").getAsString()).withStyle(ChatFormatting.YELLOW));
                            shown++;
                        }
                    });
                } catch (Exception failure) {
                    MedievalCoin.LOGGER.warn("Contrôle atelier {} non confirmé ({})",code,failure.getClass().getSimpleName());
                    server.execute(() -> {
                        if (!player.hasDisconnected()) player.sendSystemMessage(Component.literal(
                                "Atelier indisponible. Vérifie le code, l’étape, la version du dossier et la liaison API.").withStyle(ChatFormatting.RED));
                    });
                } finally {
                    BUSY.remove(code);
                }
            });
        } catch (RuntimeException saturated) {
            BUSY.remove(code);
            player.sendSystemMessage(Component.literal("File occupée, réessaie dans un instant."));
            return 0;
        }
        return 1;
    }

    private static void preview(MinecraftServer server, ServerPlayer player, JsonObject plan) throws Exception {
        var entries = new ArrayList<QuestJournalSnapshotMessage.Entry>();
        var npcs = ApiClient.getNpcs();
        var gson = new Gson();
        for (var raw : plan.getAsJsonArray("preview")) {
            var quest = gson.fromJson(raw,QuestModel.class);
            quest.npcName = npcs.stream().filter(n -> quest.startNpcId.equals(n.npcId))
                    .map(n -> n.name).findFirst().orElse("PNJ à choisir");
            entries.add(new QuestJournalSnapshotMessage.Entry(QuestRecipients.enrich(quest,npcs),"AVAILABLE",List.of()));
        }
        var packet = new QuestJournalSnapshotMessage(-1,"Studio","",entries);
        boolean tooBig = gson.toJson(packet).length() > 262144;
        server.execute(() -> {
            if (player.hasDisconnected()) return;
            if (tooBig || entries.isEmpty()) player.sendSystemMessage(Component.literal(
                    tooBig ? "Aperçu trop long. Sépare les quêtes." : "Aucune quête en préparation."));
            else MedievalCoin.PACKET_HANDLER.send(PacketDistributor.PLAYER.with(() -> player),packet);
        });
    }

    private static JsonArray check(MinecraftServer server, JsonArray probes, Set<String> catalogue) {
        JsonArray results = new JsonArray();
        for (var raw : probes) {
            var probe = raw.getAsJsonObject();
            String kind = probe.get("kind").getAsString();
            String id = probe.get("id").getAsString();
            String response;
            if ("item".equals(kind)) {
                var item = ResourceLocation.tryParse(id);
                response = item != null && ForgeRegistries.ITEMS.containsKey(item) ? "ok|Objet enregistré" : "error|Objet inconnu du serveur";
            } else if ("quest".equals(kind)) {
                response = catalogue.contains(id) ? "ok|Chargée dans le catalogue" : "error|Quête publiée introuvable";
            } else {
                String mod = switch (kind) {
                    case "hall","inn" -> "medievalstructures";
                    default -> "npcshopkeeper";
                };
                try {
                    var type = Class.forName("fr.renblood." + mod + ".command.StudioInspector");
                    response = (String) type.getMethod("probe",MinecraftServer.class,JsonObject.class).invoke(null,server,probe);
                } catch (ReflectiveOperationException | LinkageError missing) {
                    response = "unknown|Diagnostic indisponible · vérifie la version de " + mod;
                }
            }
            int split = response.indexOf('|');
            JsonObject row = new JsonObject();
            row.addProperty("state",response.substring(0,split));
            row.addProperty("message",response.substring(split+1,Math.min(response.length(),split+500)));
            results.add(row);
        }
        return results;
    }
}
