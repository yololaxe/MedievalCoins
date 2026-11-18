package fr.renblood.medievalcoins.tree;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.*;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.core.registries.BuiltInRegistries;
import java.util.*;

/** Temporary blocks survive restarts, expire in their own dimension and never force a chunk load. */
public final class FirecampData extends SavedData {
    private record Due(long at,UUID id) {}
    static final class Camp {
        UUID id,owner;String dimension;long expires;boolean expired;
        final Map<BlockPos,BlockState> blocks=new LinkedHashMap<>();
    }
    private record Loaded(ServerLevel level,ChunkPos chunk) {}
    private final Set<Loaded> pendingLoaded=new LinkedHashSet<>();
    public void queueLoaded(ServerLevel level,ChunkPos chunk){if(!ids(level.dimension().location().toString(),chunk).isEmpty())pendingLoaded.add(new Loaded(level,chunk));}
    private final Map<UUID,Camp> camps=new LinkedHashMap<>();
    private final PriorityQueue<Due> due=new PriorityQueue<>(Comparator.comparingLong(Due::at));
    private final Map<String,Map<Long,Set<UUID>>> byChunk=new HashMap<>();
    public static FirecampData get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(FirecampData::load,FirecampData::new,"medieval_coins_firecamps_v1");
    }
    private void index(Camp camp) {
        camps.put(camp.id,camp);
        for(BlockPos pos:camp.blocks.keySet()) byChunk.computeIfAbsent(camp.dimension,k->new HashMap<>())
                .computeIfAbsent(new ChunkPos(pos).toLong(),k->new HashSet<>()).add(camp.id);
        due.add(new Due(camp.expires,camp.id));
    }
    public void add(UUID owner,ServerLevel level,List<BlockPos> blocks,long expires) {
        Camp camp=new Camp();camp.id=UUID.randomUUID();camp.owner=owner;camp.dimension=level.dimension().location().toString();camp.expires=expires;
        for(BlockPos pos:blocks)camp.blocks.put(pos.immutable(),level.getBlockState(pos));
        index(camp);setDirty();
    }
    public boolean active(UUID owner,long now) {
        return camps.values().stream().anyMatch(c->owner.equals(c.owner)&&!c.expired&&c.expires>now);
    }
    public boolean protectedAt(String dimension,BlockPos pos,long now) {
        for(UUID id:ids(dimension,new ChunkPos(pos))) {
            Camp camp=camps.get(id);
            if(camp!=null&&camp.blocks.containsKey(pos))return true;
        }
        return false;
    }
    private Set<UUID> ids(String dimension,ChunkPos chunk) {
        return byChunk.getOrDefault(dimension,Map.of()).getOrDefault(chunk.toLong(),Set.of());
    }
    public void retire(MinecraftServer server,UUID owner) {
        for(Camp camp:new ArrayList<>(camps.values()))if(owner.equals(camp.owner)&&!camp.expired) {
            camp.expired=true;setDirty();cleanup(server,camp,null);
        }
    }
    public void tick(MinecraftServer server) {
        var loaded=pendingLoaded.iterator();int chunkBudget=4;
        while(chunkBudget-->0&&loaded.hasNext()){Loaded next=loaded.next();loaded.remove();loadedChunk(next.level(),next.chunk());}
        long now=server.overworld().getGameTime();int budget=4;
        while(budget>0&&!due.isEmpty()&&due.peek().at<=now) {
            Due next=due.remove();Camp camp=camps.get(next.id);
            if(camp==null||camp.expires!=next.at)continue;
            budget--;boolean notify=!camp.expired;camp.expired=true;setDirty();cleanup(server,camp,null);
            var player=server.getPlayerList().getPlayer(camp.owner);
            if(notify&&player!=null)player.sendSystemMessage(net.minecraft.network.chat.Component.literal("⛺ Votre campement a disparu."));
        }
    }
    public void loadedChunk(ServerLevel level,ChunkPos chunk) {
        long now=level.getServer().overworld().getGameTime();
        for(UUID id:new ArrayList<>(ids(level.dimension().location().toString(),chunk))) {
            Camp camp=camps.get(id);
            if(camp!=null&&(camp.expired||camp.expires<=now)) {camp.expired=true;setDirty();cleanup(level.getServer(),camp,chunk);}
        }
    }
    private void cleanup(MinecraftServer server,Camp camp,ChunkPos onlyChunk) {
        ServerLevel level=null;
        for(ServerLevel candidate:server.getAllLevels())if(candidate.dimension().location().toString().equals(camp.dimension)){level=candidate;break;}
        if(level==null)return;
        var entries=camp.blocks.entrySet().iterator();
        while(entries.hasNext()) {
            var entry=entries.next();BlockPos pos=entry.getKey();ChunkPos chunk=new ChunkPos(pos);
            if(onlyChunk!=null&&!onlyChunk.equals(chunk))continue;
            if(level.getChunkSource().getChunkNow(chunk.x,chunk.z)==null)continue;
            BlockState actual=level.getBlockState(pos),expected=entry.getValue();
            if(sameTemporaryBlock(actual,expected))level.setBlock(pos,Blocks.AIR.defaultBlockState(),2);
            entries.remove();setDirty();
            // A camp can own several blocks in the same chunk: keep its index until the last one is gone.
            if(camp.blocks.keySet().stream().noneMatch(other->new ChunkPos(other).equals(chunk))) {
                Map<Long,Set<UUID>> dimension=byChunk.get(camp.dimension);Set<UUID> ids=dimension.get(chunk.toLong());
                if(ids!=null){ids.remove(camp.id);if(ids.isEmpty())dimension.remove(chunk.toLong());}
                if(dimension.isEmpty())byChunk.remove(camp.dimension);
            }
        }
        if(camp.blocks.isEmpty())camps.remove(camp.id);
    }
    private static boolean sameTemporaryBlock(BlockState actual,BlockState expected) {
        if(!actual.is(expected.getBlock()))return false;
        if(expected.getBlock() instanceof BedBlock)return actual.getValue(BedBlock.PART)==expected.getValue(BedBlock.PART)
                &&actual.getValue(BedBlock.FACING)==expected.getValue(BedBlock.FACING);
        return expected.is(Blocks.CAMPFIRE);
    }
    public static FirecampData load(CompoundTag tag) {
        FirecampData data=new FirecampData();ListTag list=tag.getList("Camps",Tag.TAG_COMPOUND);
        for(int i=0;i<list.size();i++) {
            CompoundTag row=list.getCompound(i);Camp camp=new Camp();
            camp.id=row.getUUID("Id");camp.owner=row.getUUID("Owner");camp.dimension=row.getString("Dimension");camp.expires=row.getLong("Expires");camp.expired=row.getBoolean("Expired");
            ListTag blocks=row.getList("Blocks",Tag.TAG_COMPOUND);
            for(int j=0;j<blocks.size();j++){CompoundTag block=blocks.getCompound(j);camp.blocks.put(BlockPos.of(block.getLong("Pos")),NbtUtils.readBlockState(BuiltInRegistries.BLOCK.asLookup(),block.getCompound("State")));}
            if(!camp.blocks.isEmpty())data.index(camp);
        }
        return data;
    }
    @Override public CompoundTag save(CompoundTag tag) {
        ListTag list=new ListTag();
        for(Camp camp:camps.values()) {
            CompoundTag row=new CompoundTag();row.putUUID("Id",camp.id);row.putUUID("Owner",camp.owner);row.putString("Dimension",camp.dimension);row.putLong("Expires",camp.expires);row.putBoolean("Expired",camp.expired);
            ListTag blocks=new ListTag();camp.blocks.forEach((pos,state)->{CompoundTag block=new CompoundTag();block.putLong("Pos",pos.asLong());block.put("State",NbtUtils.writeBlockState(state));blocks.add(block);});row.put("Blocks",blocks);list.add(row);
        }
        tag.put("Camps",list);return tag;
    }
}
