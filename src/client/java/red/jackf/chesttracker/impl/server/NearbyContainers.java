package red.jackf.chesttracker.impl.server;

import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.ItemStack;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import red.jackf.chesttracker.impl.network.NearbyContainersPayload;
import red.jackf.chesttracker.impl.network.RequestNearbyContainersPayload;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Client side cache of the container contents the server sent for the area around the player.
 * Used for the Jade preview and the Litematica material counting when a container was never opened.
 */
public final class NearbyContainers {
    private static final Logger LOGGER = LogManager.getLogger("chesttracker/client");
    private static final long CACHE_MS = 30_000L;
    private static final long REQUEST_INTERVAL_MS = 10_000L;
    private static final long MANUAL_REQUEST_INTERVAL_MS = 500L;

    private static volatile Map<BlockPos, List<ItemStack>> containers = Map.of();
    private static Map<BlockPos, List<ItemStack>> staging = new HashMap<>();
    private static int stagingItems;
    private static long lastResponse;
    private static long lastRequest;

    private NearbyContainers() {
    }

    /** Request a refresh only if the last one is older than {@code ms}. */
    public static void requestIfStale(long ms) {
        if (System.currentTimeMillis() - lastRequest < ms) return;
        requestNow();
    }

    /** Ask for a refresh; throttled so repeated opens or remote takes do not spam the server. */
    public static void requestNow() {
        long now = System.currentTimeMillis();
        if (now - lastRequest < MANUAL_REQUEST_INTERVAL_MS) return;
        if (!ClientPlayNetworking.canSend(RequestNearbyContainersPayload.TYPE)) return;
        lastRequest = now;
        ClientPlayNetworking.send(new RequestNearbyContainersPayload());
    }

    /** Warm the cache once when empty so passive previews/lists reuse cached data instead of rescanning. */
    public static void requestIfEmpty() {
        if (!containers.isEmpty()) return;
        requestIfNeeded();
    }

    /** Ask the server for a fresh scan, at most once per interval and only when the cache is stale. */
    public static void requestIfNeeded() {
        long now = System.currentTimeMillis();
        if (now - lastRequest < REQUEST_INTERVAL_MS) return;
        // Once we have a snapshot, measure staleness from the latest request or response so
        // server-side unchanged skips do not cause repeated retry requests.
        long freshnessAnchor = lastResponse > 0 ? Math.max(lastResponse, lastRequest) : lastResponse;
        if (now - freshnessAnchor < CACHE_MS) return;
        if (!ClientPlayNetworking.canSend(RequestNearbyContainersPayload.TYPE)) return;
        lastRequest = now;
        ClientPlayNetworking.send(new RequestNearbyContainersPayload());
    }

    private static int currentScanId = -1;

    public static boolean accept(NearbyContainersPayload payload) {
        // a newer scan supersedes anything still being collected; older batches are dropped
        if (payload.scanId() < currentScanId) return false;
        if (payload.scanId() > currentScanId) {
            currentScanId = payload.scanId();
            staging = new HashMap<>();
            stagingItems = 0;
        }
        for (var entry : payload.containers()) {
            staging.put(entry.pos(), entry.items());
            stagingItems += entry.items().size();
        }
        boolean complete = payload.batchIndex() + 1 >= payload.batchTotal();
        if (complete) {
            containers = staging;
            lastResponse = System.currentTimeMillis();
            LOGGER.debug("Nearby sync received: {} containers, {} items", containers.size(), stagingItems);
            staging = new HashMap<>();
            stagingItems = 0;
        }
        return complete;
    }

    public static Optional<List<ItemStack>> get(BlockPos pos) {
        List<ItemStack> items = containers.get(pos);
        return items == null ? Optional.empty() : Optional.of(items);
    }

    /** Immutable snapshot of the containers the server reported. */
    public static Map<BlockPos, List<ItemStack>> entries() {
        return containers;
    }

    /** Items in the synced containers within {@code maxRange} blocks of the player. */
    public static List<ItemStack> itemsWithin(int maxRange) {
        List<ItemStack> out = new ArrayList<>();
        var player = Minecraft.getInstance().player;
        if (player == null) return out;
        double rangeSq = maxRange >= Integer.MAX_VALUE / 2 ? Double.MAX_VALUE : (double) maxRange * maxRange;
        var origin = player.position();
        for (var entry : containers.entrySet()) {
            if (entry.getKey().distToCenterSqr(origin) > rangeSq) continue;
            out.addAll(entry.getValue());
        }
        return out;
    }

    /** Items of containers the memory bank does not know about yet (never opened). */
    public static List<ItemStack> itemsNotRecorded(red.jackf.chesttracker.api.memory.MemoryBank bank, net.minecraft.world.level.Level level) {
        List<ItemStack> out = new ArrayList<>();
        if (level == null) return out;
        for (var entry : containers.entrySet()) {
            if (bank.getMemory(level, entry.getKey()).isEmpty()) out.addAll(entry.getValue());
        }
        return out;
    }

    /** Every item the server reported around the player, for material counting. */
    public static List<ItemStack> allItems() {
        List<ItemStack> all = new ArrayList<>();
        for (List<ItemStack> items : containers.values()) all.addAll(items);
        return all;
    }

    /** Closest synced container holding an item matching {@code wanted} (exact match preferred over shulker fallback). */
    public static Optional<BlockPos> findClosestContainer(ItemStack wanted) {
        var player = Minecraft.getInstance().player;
        if (player == null || wanted == null || wanted.isEmpty() || containers.isEmpty()) return Optional.empty();
        var origin = player.blockPosition();
        BlockPos exactBest = null;
        double exactDist = Double.MAX_VALUE;
        BlockPos shulkerBest = null;
        double shulkerDist = Double.MAX_VALUE;
        boolean isShulker = wanted.is(net.minecraft.tags.ItemTags.SHULKER_BOXES);

        for (var entry : containers.entrySet()) {
            BlockPos pos = entry.getKey();
            double dist = pos.distSqr(origin);
            boolean exactMatch = false;
            boolean shulkerMatch = false;
            for (ItemStack stack : entry.getValue()) {
                if (ItemStack.isSameItemSameComponents(stack, wanted)) {
                    exactMatch = true;
                    break;
                }
                if (isShulker && stack.is(net.minecraft.tags.ItemTags.SHULKER_BOXES) && stack.getItem() == wanted.getItem()) {
                    shulkerMatch = true;
                }
            }
            if (exactMatch && dist < exactDist) {
                exactBest = pos;
                exactDist = dist;
            } else if (shulkerMatch && dist < shulkerDist) {
                shulkerBest = pos;
                shulkerDist = dist;
            }
        }
        return Optional.ofNullable(exactBest != null ? exactBest : shulkerBest);
    }

    public static void clear() {
        containers = Map.of();
        staging = new HashMap<>();
        stagingItems = 0;
        currentScanId = -1;
        lastResponse = 0;
        lastRequest = 0;
    }
}
