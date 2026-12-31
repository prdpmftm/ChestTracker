package red.jackf.chesttracker.impl.server;

import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponentPatch;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import red.jackf.chesttracker.impl.network.NearbyContainersPayload;
import red.jackf.chesttracker.impl.network.RequestNearbyContainersPayload;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Client side cache of the container contents the server sent for the area around the player.
 * Used for the Jade/WTHIT preview, GUI item list, WhereIsIt search, and Litematica material counting.
 */
public final class NearbyContainers {
    private static final Logger LOGGER = LogManager.getLogger("chesttracker/client");
    private static final long CACHE_MS = 30_000L;
    private static final long REQUEST_INTERVAL_MS = 10_000L;
    private static final long MANUAL_REQUEST_INTERVAL_MS = 500L;

    private static volatile Map<BlockPos, List<ItemStack>> containers = Map.of();
    /** Parallel sample slot indices for each merged stack list, used by OP remote-take commands. */
    private static volatile Map<BlockPos, List<Integer>> sampleSlots = Map.of();
    /** Pre-aggregated item stacks across all synced containers, rebuilt only when sync updates. */
    private static volatile List<ItemStack> cachedAllItems = List.of();
    private static Map<BlockPos, List<ItemStack>> staging = new HashMap<>();
    private static Map<BlockPos, List<Integer>> stagingSlots = new HashMap<>();
    private static List<BlockPos> stagingRemoved = new ArrayList<>();
    private static boolean stagingFullSync = true;
    private static int stagingItems;
    private static long lastResponse;
    private static long lastRequest;
    private static long pendingPostTakeRefreshAt;

    private record StackKey(Item item, DataComponentPatch patch) {}

    private NearbyContainers() {
    }

    /** Schedule a single delta refresh shortly after sending a /chesttracker take command. */
    public static void schedulePostTakeRefresh() {
        pendingPostTakeRefreshAt = System.currentTimeMillis() + 250L;
    }

    /** Called from client tick to fire any scheduled post-take refresh. */
    public static void tickPostTakeRefresh() {
        long target = pendingPostTakeRefreshAt;
        if (target > 0 && System.currentTimeMillis() >= target) {
            pendingPostTakeRefreshAt = 0;
            requestNow();
        }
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
            stagingSlots = new HashMap<>();
            stagingRemoved = new ArrayList<>();
            stagingFullSync = payload.fullSync();
            stagingItems = 0;
        }
        for (var entry : payload.containers()) {
            staging.put(entry.pos(), entry.items());
            stagingSlots.put(entry.pos(), entry.sampleSlots());
            stagingItems += entry.items().size();
        }
        if (!payload.removed().isEmpty()) {
            stagingRemoved.addAll(payload.removed());
        }
        boolean complete = payload.batchIndex() + 1 >= payload.batchTotal();
        if (complete) {
            if (stagingFullSync) {
                containers = staging;
                sampleSlots = stagingSlots;
            } else {
                Map<BlockPos, List<ItemStack>> merged = new HashMap<>(containers);
                Map<BlockPos, List<Integer>> mergedSlots = new HashMap<>(sampleSlots);
                for (BlockPos removedPos : stagingRemoved) {
                    merged.remove(removedPos);
                    mergedSlots.remove(removedPos);
                }
                merged.putAll(staging);
                mergedSlots.putAll(stagingSlots);
                containers = merged;
                sampleSlots = mergedSlots;
            }
            cachedAllItems = aggregateStacks(containers.values());
            lastResponse = System.currentTimeMillis();
            LOGGER.debug("Nearby sync ({}) received: {} total containers ({} updated, {} removed, {} aggregated types)",
                    stagingFullSync ? "full" : "delta",
                    containers.size(), staging.size(), stagingRemoved.size(), cachedAllItems.size());
            staging = new HashMap<>();
            stagingSlots = new HashMap<>();
            stagingRemoved = new ArrayList<>();
            stagingItems = 0;
        }
        return complete;
    }

    private static List<ItemStack> aggregateStacks(Collection<List<ItemStack>> containerItems) {
        if (containerItems.isEmpty()) return List.of();
        Map<StackKey, ItemStack> merged = new LinkedHashMap<>();
        for (List<ItemStack> items : containerItems) {
            for (ItemStack stack : items) {
                if (stack == null || stack.isEmpty()) continue;
                StackKey key = new StackKey(stack.getItem(), stack.getComponentsPatch());
                ItemStack existing = merged.get(key);
                if (existing == null) {
                    merged.put(key, stack.copy());
                } else {
                    long total = (long) existing.getCount() + stack.getCount();
                    existing.setCount((int) Math.min(total, Integer.MAX_VALUE));
                }
            }
        }
        return Collections.unmodifiableList(new ArrayList<>(merged.values()));
    }

    public static Optional<List<ItemStack>> get(BlockPos pos) {
        List<ItemStack> items = containers.get(pos);
        return items == null ? Optional.empty() : Optional.of(items);
    }

    /** Sample container slot indices corresponding to {@link #get(BlockPos)}. */
    public static List<Integer> sampleSlots(BlockPos pos) {
        List<Integer> slots = sampleSlots.get(pos);
        return slots == null ? List.of() : slots;
    }

    /** Immutable snapshot of the containers the server reported. */
    public static Map<BlockPos, List<ItemStack>> entries() {
        return containers;
    }

    /** Pre-aggregated items in synced containers within {@code maxRange} blocks of the player. */
    public static List<ItemStack> itemsWithin(int maxRange) {
        if (containers.isEmpty()) return List.of();
        if (maxRange >= Integer.MAX_VALUE / 2) return cachedAllItems;
        var player = Minecraft.getInstance().player;
        if (player == null) return List.of();
        double rangeSq = (double) maxRange * maxRange;
        var origin = player.position();
        Map<StackKey, ItemStack> merged = new LinkedHashMap<>();
        for (var entry : containers.entrySet()) {
            if (entry.getKey().distToCenterSqr(origin) > rangeSq) continue;
            for (ItemStack stack : entry.getValue()) {
                if (stack == null || stack.isEmpty()) continue;
                StackKey key = new StackKey(stack.getItem(), stack.getComponentsPatch());
                ItemStack existing = merged.get(key);
                if (existing == null) {
                    merged.put(key, stack.copy());
                } else {
                    long total = (long) existing.getCount() + stack.getCount();
                    existing.setCount((int) Math.min(total, Integer.MAX_VALUE));
                }
            }
        }
        return new ArrayList<>(merged.values());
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

    /** Pre-aggregated items the server reported around the player, cached per sync update. */
    public static List<ItemStack> allItems() {
        return cachedAllItems;
    }

    public static void clear() {
        containers = Map.of();
        sampleSlots = Map.of();
        cachedAllItems = List.of();
        staging = new HashMap<>();
        stagingSlots = new HashMap<>();
        stagingRemoved = new ArrayList<>();
        stagingFullSync = true;
        stagingItems = 0;
        currentScanId = -1;
        lastResponse = 0;
        lastRequest = 0;
        pendingPostTakeRefreshAt = 0;
    }
}
