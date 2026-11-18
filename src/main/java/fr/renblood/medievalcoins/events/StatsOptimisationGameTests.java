package fr.renblood.medievalcoins.events;

import fr.renblood.medievalcoins.quest.QuestLocations;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.*;
import net.minecraft.world.entity.ai.attributes.*;
import net.minecraftforge.gametest.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;

@GameTestHolder("medieval_coins")
@PrefixGameTestTemplate(false)
public final class StatsOptimisationGameTests {
    @GameTest(template="quests_empty")
    public static void refreshIsOncePerMinuteAndSpreadAcrossPlayers(GameTestHelper h) {
        int[] counts = new int[1200];
        for (int p = 0; p < 15; p++) {
            UUID id = new UUID(0, p * 71L); int refreshes = 0;
            for (int tick = 0; tick < 1200; tick++) if (PlayerStatsHandler.refreshDue(id, tick)) {refreshes++; counts[tick]++;}
            h.assertTrue(refreshes == 1, "Every player keeps one scheduled refresh per 1200 ticks");
        }
        h.assertTrue(Arrays.stream(counts).max().orElseThrow() == 1, "Fixture of 15 players no longer refreshed in one burst"); h.succeed();
    }
    @GameTest(template="quests_empty")
    public static void refreshHandlesNegativeHashAndTickRollover(GameTestHelper h) {
        UUID id = new UUID(0, -2147483648L); int count = 0;
        for (int tick = -1200; tick < 0; tick++) if (PlayerStatsHandler.refreshDue(id, tick)) count++;
        h.assertTrue(count == 1, "Negative tick/hash never prevent scheduled refreshes");h.succeed();
    }
    @GameTest(template="quests_empty")
    public static void unchangedAttributesDoNotBecomeDirtyAgain(GameTestHelper h) {
        var writes = new AtomicInteger();var attribute = new AttributeInstance(Attributes.ATTACK_DAMAGE, a -> writes.incrementAndGet());
        UUID id = UUID.randomUUID();
        PlayerStatsHandler.updateAttribute(attribute,id,"fixture",3,AttributeModifier.Operation.ADDITION);
        int before = writes.get();var modifier = attribute.getModifier(id);
        for(int i=0;i<100;i++)PlayerStatsHandler.updateAttribute(attribute,id,"fixture",3,AttributeModifier.Operation.ADDITION);
        h.assertTrue(writes.get()==before && modifier==attribute.getModifier(id),"Repeated snapshots preserve modifier and avoid 200 attribute mutations");
        PlayerStatsHandler.updateAttribute(attribute,id,"fixture",4,AttributeModifier.Operation.ADDITION);
        h.assertTrue(attribute.getModifier(id).getAmount()==4,"Changed stats still apply immediately");h.succeed();
    }
    @GameTest(template="quests_empty")
    public static void zeroAndOperationChangesAreApplied(GameTestHelper h) {
        var writes=new AtomicInteger();var a=new AttributeInstance(Attributes.MOVEMENT_SPEED,v->writes.incrementAndGet());UUID id=UUID.randomUUID();
        PlayerStatsHandler.updateAttribute(a,id,"fixture",.1,AttributeModifier.Operation.ADDITION);
        PlayerStatsHandler.updateAttribute(a,id,"fixture",.1,AttributeModifier.Operation.MULTIPLY_TOTAL);
        h.assertTrue(a.getModifier(id).getOperation()==AttributeModifier.Operation.MULTIPLY_TOTAL,"Same amount with another operation must be replaced");
        PlayerStatsHandler.updateAttribute(a,id,"fixture",0,AttributeModifier.Operation.ADDITION);int before=writes.get();
        PlayerStatsHandler.updateAttribute(a,id,"fixture",0,AttributeModifier.Operation.ADDITION);
        h.assertTrue(a.getModifier(id)==null&&writes.get()==before,"No unnecessary removal for neutral absent bonus");h.succeed();
    }
    @GameTest(template="quests_empty")
    public static void cachedCoordinatesPreserveLegacyLocationRules(GameTestHelper h) {
        String coord="X: -10.5 Y: 72 Z: -1283 r: 50";
        h.assertTrue(QuestLocations.matches(new BlockPos(-11,72,-1283),coord),"Negative decimals still floor as Minecraft block positions");
        h.assertTrue(QuestLocations.matches(new BlockPos(-10,73,-1282),coord),"Inclusive one-block tolerance preserved");
        h.assertTrue(!QuestLocations.matches(new BlockPos(-9,72,-1283),coord),"No silent change to the legacy radius semantics");
        h.assertTrue(!QuestLocations.matches(BlockPos.ZERO,null)&&!QuestLocations.matches(BlockPos.ZERO,"1 2"),"Malformed coordinates never validate at origin");h.succeed();
    }
    @GameTest(template="quests_empty")
    public static void coordinateEditsAndCacheEvictionStayCorrect(GameTestHelper h) {
        h.assertTrue(QuestLocations.matches(BlockPos.ZERO,"0 0 0"),"Initial location");
        h.assertTrue(!QuestLocations.matches(BlockPos.ZERO,"100 0 0"),"Edited text obtains its own parsed target");
        for(int i=0;i<600;i++)QuestLocations.matches(BlockPos.ZERO,i+" 80 120");
        h.assertTrue(QuestLocations.matches(BlockPos.ZERO,"0 0 0"),"Evicted targets reparse correctly");h.succeed();
    }
}
