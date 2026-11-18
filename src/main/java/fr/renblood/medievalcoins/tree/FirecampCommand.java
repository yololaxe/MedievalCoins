package fr.renblood.medievalcoins.tree;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import fr.renblood.medievalcoins.MedievalCoin;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.level.BlockEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.*;

@Mod.EventBusSubscriber
public class FirecampCommand {

    private static final Map<UUID, Long> lastCommandTime = new HashMap<>();
    
    // Configuration par défaut
    private static long cooldownMs = 30 * 60 * 1000; // 30 minutes
    private static int durationTicks = 5 * 60 * 20; // 5 minutes
    
    @SubscribeEvent
    public static void onRegisterCommands(RegisterCommandsEvent evt) {
        CommandDispatcher<CommandSourceStack> d = evt.getDispatcher();

        // Commande principale /firecamp
        d.register(Commands.literal("mc").then(Commands.literal("ability").then(Commands.literal("firecamp")
                .requires(src -> src.hasPermission(0))
                .executes(c -> {
                    CommandSourceStack src = c.getSource();
                    if (!(src.getEntity() instanceof ServerPlayer player)) {
                        src.sendFailure(Component.literal("❌ Cette commande doit être exécutée en jeu."));
                        return 0;
                    }

                    // Vérifie les permissions métier
                    if (!TreePermissionChecker.hasUnlocked(player, TreeAbility.FIRECAMP)) {
                        src.sendFailure(Component.literal("❌ Vous devez améliorer votre métier de pêcheur."));
                        return 0;
                    }

                    // Vérifie le cooldown
                    UUID id = player.getUUID();
                    long now = System.currentTimeMillis();
                    if (lastCommandTime.containsKey(id)) {
                        long last = lastCommandTime.get(id);
                        long diff = now - last;
                        if (diff < cooldownMs) {
                            long minutesLeft = (cooldownMs - diff) / 60000;
                            src.sendFailure(Component.literal("⏳ Veuillez attendre " + (minutesLeft + 1) + " minutes avant de refaire un camp."));
                            return 0;
                        }
                    }

                    // Si un camp est déjà actif, on l'annule (ou on empêche d'en faire un autre, ici on remplace)
                    if (isActive(id)) {
                        FirecampData.get(player.server).retire(player.server,id);
                    }

                    // Cherche une position valide
                    BlockPos startPos = player.blockPosition().relative(player.getDirection(), 2);
                    Direction facing = player.getDirection();
                    
                    // On veut placer :
                    // Lit (2 blocs) + Feu de camp (1 bloc)
                    // Disons : Lit devant, Feu à côté
                    // Lit : Head (startPos), Foot (startPos + facing)
                    // Feu : startPos + left/right
                    
                    BlockPos headPos = startPos;
                    BlockPos footPos = startPos.relative(facing);
                    BlockPos firePos = startPos.relative(facing.getClockWise());

                    ServerLevel level = player.serverLevel();

                    if (isAir(level, headPos) && isAir(level, footPos) && isAir(level, firePos)) {
                        // Place les blocs


                        // Lit Rouge
                        BlockState bedHead = Blocks.RED_BED.defaultBlockState().setValue(BedBlock.PART, BedPart.HEAD).setValue(BedBlock.FACING, facing.getOpposite());
                        BlockState bedFoot = Blocks.RED_BED.defaultBlockState().setValue(BedBlock.PART, BedPart.FOOT).setValue(BedBlock.FACING, facing.getOpposite());
                        
                        level.setBlock(headPos, bedHead, 3);
                        level.setBlock(footPos, bedFoot, 3);
                        
                        // Feu de camp
                        BlockState campfire = Blocks.CAMPFIRE.defaultBlockState().setValue(CampfireBlock.LIT, true).setValue(CampfireBlock.FACING, facing);
                        level.setBlock(firePos, campfire, 3);

                        FirecampData.get(player.server).add(id,level,List.of(headPos,footPos,firePos),
                                player.server.overworld().getGameTime()+durationTicks);
                        lastCommandTime.put(id, now);
                        
                        src.sendSuccess(() -> Component.literal("✅ Campement installé pour " + (durationTicks / 1200) + " minutes !"), true);
                        return 1;
                    } else {
                        src.sendFailure(Component.literal("❌ Pas assez d'espace libre ici (besoin de 3 blocs d'air)."));
                        return 0;
                    }
                }))));

        // Commande admin pour configurer : /firecamp_config set_duration <minutes> | set_cooldown <minutes>
        d.register(Commands.literal("mc").then(Commands.literal("admin").then(Commands.literal("config")
                .then(Commands.literal("ability").then(Commands.literal("firecamp")
                .requires(src -> src.hasPermission(2)) // Admin
                .then(Commands.literal("set-duration")
                        .then(Commands.argument("minutes", IntegerArgumentType.integer(1, Integer.MAX_VALUE / 1200))
                                .executes(c -> {
                                    int minutes = IntegerArgumentType.getInteger(c, "minutes");
                                    durationTicks = minutes * 60 * 20;
                                    c.getSource().sendSuccess(() -> Component.literal("✅ Durée du campement définie à " + minutes + " minutes."), true);
                                    return 1;
                                })
                        )
                )
                .then(Commands.literal("set-cooldown")
                        .then(Commands.argument("minutes", IntegerArgumentType.integer(1))
                                .executes(c -> {
                                    int minutes = IntegerArgumentType.getInteger(c, "minutes");
                                    cooldownMs = minutes * 60 * 1000L;
                                    c.getSource().sendSuccess(() -> Component.literal("✅ Cooldown du campement défini à " + minutes + " minutes."), true);
                                    return 1;
                                })
                        )
                )
        )))));
    }

    private static boolean isAir(ServerLevel level, BlockPos pos) {
        if (level.getChunkSource().getChunkNow(pos.getX() >> 4,pos.getZ() >> 4)==null) return false;
        BlockState state=level.getBlockState(pos);
        return state.isAir() || state.canBeReplaced();
    }

    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        
        long now = System.currentTimeMillis();

        FirecampData.get(event.getServer()).tick(event.getServer());

        // Gestion de la notification de fin de cooldown
        // On parcourt les joueurs qui ont un cooldown actif
        // Note: lastCommandTime contient le timestamp de la dernière commande
        // On pourrait optimiser en ne vérifiant pas à chaque tick, mais pour quelques joueurs ça va
        if (event.getServer().getTickCount() % 20 == 0) { // Vérifie toutes les secondes
            Iterator<Map.Entry<UUID, Long>> cooldownIt = lastCommandTime.entrySet().iterator();
            while (cooldownIt.hasNext()) {
                Map.Entry<UUID, Long> entry = cooldownIt.next();
                long last = entry.getValue();
                
                if (now - last >= cooldownMs) {
                    ServerPlayer player = event.getServer().getPlayerList().getPlayer(entry.getKey());
                    if (player != null) player.sendSystemMessage(Component.literal("✅ Vous pouvez à nouveau installer un campement !"));
                    cooldownIt.remove();
                }
            }
        }
    }

    // Empêche de casser les blocs du camp
    @SubscribeEvent
    public static void onBlockBreak(BlockEvent.BreakEvent event) {
        if (!(event.getLevel() instanceof ServerLevel level)) return;
        if (FirecampData.get(level.getServer()).protectedAt(level.dimension().location().toString(),event.getPos(),level.getServer().overworld().getGameTime())) {
            event.setCanceled(true);
            event.getPlayer().displayClientMessage(Component.literal("❌ Ce campement est temporaire et incassable."), true);
        }
    }

    @SubscribeEvent public static void chunkLoaded(net.minecraftforge.event.level.ChunkEvent.Load event) {
        if(event.getLevel() instanceof ServerLevel level && level.getServer().overworld()!=null)
            FirecampData.get(level.getServer()).queueLoaded(level,event.getChunk().getPos());
    }
    @SubscribeEvent public static void stop(net.minecraftforge.event.server.ServerStoppedEvent event) {lastCommandTime.clear();}

    public static boolean isActive(UUID id) {
        var server=net.minecraftforge.server.ServerLifecycleHooks.getCurrentServer();
        return server!=null&&server.overworld()!=null&&FirecampData.get(server).active(id,server.overworld().getGameTime());
    }

    public static long getCooldownRemainingMs(UUID id) {
        return Math.max(0, cooldownMs - (System.currentTimeMillis() - lastCommandTime.getOrDefault(id, 0L)));
    }
}
