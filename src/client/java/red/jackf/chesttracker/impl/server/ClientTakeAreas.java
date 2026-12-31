package red.jackf.chesttracker.impl.server;

import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.permissions.Permissions;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.HopperBlockEntity;
import org.jetbrains.annotations.Nullable;
import red.jackf.chesttracker.impl.network.RemoteTakeAreasPayload;

import java.util.List;
import java.util.Optional;

/**
 * Client-side cache of the server-wide marked remote-take areas, populated exclusively for OP
 * level 2+ players. Immediately clears itself if the player loses OP permissions (e.g. {@code /deop})
 * and reads solely from local {@link NearbyContainers} without ever triggering network scans.
 */
public final class ClientTakeAreas {
    private static volatile @Nullable RemoteTakeAreasPayload current = null;

    public record TakeTarget(BlockPos pos, int sampleSlot) {}

    private ClientTakeAreas() {
    }

    public static boolean isLocalPlayerOp() {
        var player = Minecraft.getInstance().player;
        return player != null && player.permissions().hasPermission(Permissions.COMMANDS_GAMEMASTER);
    }

    /** Clears cached areas immediately if the local player is no longer OP level 2+. */
    public static void checkOpGuard() {
        if (current != null && !isLocalPlayerOp()) {
            current = null;
        }
    }

    public static void apply(RemoteTakeAreasPayload payload) {
        if (payload == null || !payload.remoteTakeEnabled() || !isLocalPlayerOp()) {
            current = null;
            return;
        }
        current = payload;
    }

    public static void clear() {
        current = null;
    }

    /** True only when the local player is OP level 2+ and the server synced active remote-take areas. */
    public static boolean canShowAndUse() {
        if (!isLocalPlayerOp()) {
            if (current != null) current = null;
            return false;
        }
        RemoteTakeAreasPayload snapshot = current;
        return snapshot != null && snapshot.remoteTakeEnabled();
    }

    /**
     * Pure read-only count of exact-matching items inside marked take areas within remote-take
     * range and not on the blocked-blocks list. Never triggers any network request.
     */
    public static int countTakeable(ItemStack template) {
        if (!canShowAndUse() || template == null || template.isEmpty()) return 0;
        RemoteTakeAreasPayload snapshot = current;
        if (snapshot == null || snapshot.areas().isEmpty()) return 0;

        Minecraft mc = Minecraft.getInstance();
        var player = mc.player;
        var level = mc.level;
        if (player == null || level == null) return 0;

        String dimId = level.dimension().identifier().toString();
        BlockPos origin = player.blockPosition();
        int maxRange = snapshot.maxRangeBlocks() > 0 ? snapshot.maxRangeBlocks() : 6 * 16;
        double rangeSq = (double) maxRange * maxRange;

        long total = 0;
        for (var entry : NearbyContainers.entries().entrySet()) {
            BlockPos pos = entry.getKey();
            if (!isEligibleContainer(snapshot, level, dimId, origin, rangeSq, pos)) continue;
            for (ItemStack stack : entry.getValue()) {
                if (stack != null && !stack.isEmpty() && ItemStack.isSameItemSameComponents(stack, template)) {
                    total += stack.getCount();
                }
            }
        }
        return (int) Math.min(total, Integer.MAX_VALUE);
    }

    /**
     * Finds the closest cached container inside a marked take area holding an exact component match
     * for {@code template}, returning both its coordinate and a sample slot index.
     */
    public static Optional<TakeTarget> findTakeTarget(ItemStack template) {
        if (!canShowAndUse() || template == null || template.isEmpty()) return Optional.empty();
        RemoteTakeAreasPayload snapshot = current;
        if (snapshot == null || snapshot.areas().isEmpty()) return Optional.empty();

        Minecraft mc = Minecraft.getInstance();
        var player = mc.player;
        var level = mc.level;
        if (player == null || level == null) return Optional.empty();

        String dimId = level.dimension().identifier().toString();
        BlockPos origin = player.blockPosition();
        int maxRange = snapshot.maxRangeBlocks() > 0 ? snapshot.maxRangeBlocks() : 6 * 16;
        double rangeSq = (double) maxRange * maxRange;

        BlockPos bestPos = null;
        int bestSlot = -1;
        double bestDistSq = Double.MAX_VALUE;

        for (var entry : NearbyContainers.entries().entrySet()) {
            BlockPos pos = entry.getKey();
            double distSq = pos.distSqr(origin);
            if (distSq > rangeSq || distSq >= bestDistSq) continue;
            if (!isEligibleContainer(snapshot, level, dimId, origin, rangeSq, pos)) continue;

            List<ItemStack> items = entry.getValue();
            List<Integer> slots = NearbyContainers.sampleSlots(pos);
            for (int i = 0; i < items.size(); i++) {
                ItemStack stack = items.get(i);
                if (stack != null && !stack.isEmpty() && ItemStack.isSameItemSameComponents(stack, template)) {
                    bestPos = pos;
                    bestSlot = (i < slots.size()) ? slots.get(i) : -1;
                    bestDistSq = distSq;
                    break;
                }
            }
        }
        return bestPos == null ? Optional.empty() : Optional.of(new TakeTarget(bestPos, bestSlot));
    }

    private static boolean isEligibleContainer(
            RemoteTakeAreasPayload snapshot,
            Level level,
            String dimId,
            BlockPos origin,
            double rangeSq,
            BlockPos pos
    ) {
        if (pos.distSqr(origin) > rangeSq) return false;
        if (!inAnyArea(snapshot.areas(), dimId, pos)) return false;
        if (level.getBlockEntity(pos) instanceof HopperBlockEntity) return false;
        List<String> blocked = snapshot.blockedBlocks();
        if (blocked != null && !blocked.isEmpty()) {
            String blockId = BuiltInRegistries.BLOCK.getKey(level.getBlockState(pos).getBlock()).toString();
            if (blocked.contains(blockId)) return false;
        }
        return true;
    }

    private static boolean inAnyArea(List<RemoteTakeAreasPayload.AreaBounds> areas, String dimId, BlockPos pos) {
        for (RemoteTakeAreasPayload.AreaBounds area : areas) {
            if (area.contains(dimId, pos)) return true;
        }
        return false;
    }
}
