package fr.renblood.medievalcoins.tree;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.phys.AABB;
import java.util.*;
import java.util.function.BiFunction;

/** Short broad-phase cache; exact bounds and item eligibility are checked every tick. */
final class MagnetAttraction {
    private final BiFunction<Level,AABB,List<ItemEntity>> query;
    private ServerPlayer owner;
    private Level searchedLevel;
    private AABB searched;
    private int scannedAt;
    private List<ItemEntity> items=List.of();
    MagnetAttraction(){this((level,box)->level.getEntitiesOfClass(ItemEntity.class,box,ItemEntity::isAlive));}
    MagnetAttraction(BiFunction<Level,AABB,List<ItemEntity>> query){this.query=query;}
    void tick(ServerPlayer player,double range) {
        AABB bounds=player.getBoundingBox().inflate(range);
        if(owner!=player||searchedLevel!=player.level()||searched==null||player.tickCount<scannedAt||player.tickCount-scannedAt>=4
                || !contains(searched,bounds)) {
            owner=player;searchedLevel=player.level();scannedAt=player.tickCount;searched=bounds.inflate(1);
            items=query.apply(player.level(),searched);
        }
        var target=player.position().add(0,.5,0);
        for(ItemEntity item:items) {
            if(item.level()!=player.level()||!item.isAlive()||item.hasPickUpDelay()||!bounds.intersects(item.getBoundingBox()))continue;
            item.setDeltaMovement(target.subtract(item.position()).normalize().scale(.5));
        }
    }
    private static boolean contains(AABB outer,AABB inner) {
        return outer.minX<=inner.minX&&outer.minY<=inner.minY&&outer.minZ<=inner.minZ
                &&outer.maxX>=inner.maxX&&outer.maxY>=inner.maxY&&outer.maxZ>=inner.maxZ;
    }
}
