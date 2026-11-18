package fr.renblood.medievalcoins.quest;

import net.minecraft.core.BlockPos;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Pattern;

/** Bounded cache of parsed legacy coordinates; keys follow live quest edits. */
public final class QuestLocations {
    private static final Pattern COORDINATES = Pattern.compile("-?\\d+(?:\\.\\d+)?");
    private static final Map<String, Optional<BlockPos>> TARGETS = new LinkedHashMap<>(256, .75f, true) {
        @Override protected boolean removeEldestEntry(Map.Entry<String, Optional<BlockPos>> eldest) {
            return size() > 256;
        }
    };
    private QuestLocations() {}
    public static boolean matches(BlockPos player, String text) {
        Optional<BlockPos> target;
        synchronized (TARGETS) {
            target = TARGETS.computeIfAbsent(text == null ? "" : text, QuestLocations::parse);
        }
        if (target.isEmpty()) return false;
        BlockPos pos = target.get();
        return Math.abs((long)player.getX() - pos.getX()) <= 1
                && Math.abs((long)player.getY() - pos.getY()) <= 1
                && Math.abs((long)player.getZ() - pos.getZ()) <= 1;
    }
    private static Optional<BlockPos> parse(String text) {
        var matcher = COORDINATES.matcher(text);
        double[] coordinates = new double[3];
        for (int i = 0; i < 3; i++) {
            if (!matcher.find()) return Optional.empty();
            coordinates[i] = Double.parseDouble(matcher.group());
        }
        return Optional.of(BlockPos.containing(coordinates[0], coordinates[1], coordinates[2]));
    }
}
