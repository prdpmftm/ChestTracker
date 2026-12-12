package red.jackf.chesttracker.impl.server;

import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.ItemStack;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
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
    private static final long CACHE_MS = 5000;
    private static final int MAX_CONTAINERS = 65536;
    private static final int MAX_ITEMS = 524288;
    private static final long REQUEST_INTERVAL_MS = 1500;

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

    /** Ask for a refresh; throttled so typing in the search bar does not spam the server. */
    public static void requestNow() {
        long now = System.currentTimeMillis();
        if (now - lastRequest < 200) return;
        if (!ClientPlayNetworking.canSend(RequestNearbyContainersPayload.TYPE)) return;
        lastRequest = now;
        ClientPlayNetworking.send(new RequestNearbyContainersPayload());
    }

    /** Ask the server for a fresh scan, at most once per interval and only when the cache is stale. */
    public static void requestIfNeeded() {
        long now = System.currentTimeMillis();
        if (now - lastRequest < REQUEST_INTERVAL_MS) return;
        if (now - lastResponse < CACHE_MS) return;
        lastRequest = now;
        if (ClientPlayNetworking.canSend(RequestNearbyContainersPayload.TYPE))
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
            if (staging.size() >= MAX_CONTAINERS || stagingItems >= MAX_ITEMS) break;
            staging.put(entry.pos(), entry.items());
            stagingItems += entry.items().size();
        }
        boolean complete = payload.batchIndex() + 1 >= payload.batchTotal();
        if (complete) {
            containers = staging;
            lastResponse = System.currentTimeMillis();
            org.apache.logging.log4j.LogManager.getLogger("chesttracker/client")
                    .info("Nearby sync received: {} containers, {} items", containers.size(), stagingItems);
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

    public static void clear() {
        containers = Map.of();
        lastResponse = 0;
        lastRequest = 0;
    }
}
