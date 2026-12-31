package red.jackf.chesttracker.impl.server;

import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponentPatch;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.chunk.LevelChunk;
import red.jackf.chesttracker.impl.network.NearbyContainersPayload;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Incremental nearby-container scan. Instead of walking every chunk in one tick (which freezes
 * the server in a warehouse), the job reads a few already-loaded chunks per tick, merges
 * identical stacks inside each container to slim down network payloads, and tracks per-container
 * hashes for incremental delta syncing.
 */
public final class NearbyScanJob {
    /** Default chunks read per tick; keeps a large scan from stalling the server. */
    public static final int DEFAULT_CHUNKS_PER_TICK = 4;

    private final ServerPlayer player;
    private final ServerLevel level;
    private final BlockPos center;
    private final double radiusSq;
    private final int chunkRadius;
    private final ChunkPos centerChunk;
    private final int side;
    private final int totalChunks;
    private final int chunksPerTick;

    private final List<NearbyContainersPayload.ContainerEntry> entries = new ArrayList<>();
    private final Map<BlockPos, Long> containerHashes = new HashMap<>();
    private int itemCount;
    private long xorHash;
    private long sumHash;
    private long mixHash;
    private int index;

    public NearbyScanJob(ServerPlayer player, int radiusBlocks) {
        this(player, radiusBlocks, DEFAULT_CHUNKS_PER_TICK);
    }

    public NearbyScanJob(ServerPlayer player, int radiusBlocks, int chunksPerTick) {
        this.player = player;
        this.level = player.level();
        this.center = player.blockPosition();
        this.radiusSq = (double) radiusBlocks * radiusBlocks;
        this.chunkRadius = (radiusBlocks >> 4) + 1;
        this.centerChunk = new ChunkPos(center);
        this.side = chunkRadius * 2 + 1;
        this.totalChunks = side * side;
        this.chunksPerTick = Math.max(1, Math.min(chunksPerTick, 64));
    }

    /** Read the next slice; returns true when the scan is finished. */
    public boolean tick() {
        int end = Math.min(index + chunksPerTick, totalChunks);
        while (index < end) {
            int dx = (index % side) - chunkRadius;
            int dz = (index / side) - chunkRadius;
            index++;
            scanChunk(centerChunk.x + dx, centerChunk.z + dz);
        }
        return index >= totalChunks;
    }

    private void scanChunk(int chunkX, int chunkZ) {
        // Strictly inspect already-loaded chunks only; never trigger synchronous chunk loading.
        if (!level.hasChunk(chunkX, chunkZ)) return;
        LevelChunk chunk = level.getChunkSource().getChunkNow(chunkX, chunkZ);
        if (chunk == null) return;

        for (BlockEntity blockEntity : chunk.getBlockEntities().values()) {
            if (!(blockEntity instanceof Container container)) continue;

            BlockPos pos = blockEntity.getBlockPos();
            if (pos.distSqr(center) > radiusSq) continue;

            // Merge identical (item + components) stacks inside each container and skip empty ones
            // without allocating collections for empty containers. Record the first slot index of
            // each merged stack so OP remote-take commands can reference complex items safely.
            Map<StackKey, MergedStack> merged = null;
            int size = container.getContainerSize();
            for (int i = 0; i < size; i++) {
                ItemStack stack = container.getItem(i);
                if (stack == null || stack.isEmpty()) continue;
                if (merged == null) merged = new LinkedHashMap<>();
                StackKey key = new StackKey(stack.getItem(), stack.getComponentsPatch());
                MergedStack existing = merged.get(key);
                if (existing == null) {
                    if (merged.size() >= NearbyContainersPayload.MAX_ITEMS_PER_CONTAINER) continue;
                    merged.put(key, new MergedStack(stack.copy(), i));
                } else {
                    long total = (long) existing.stack.getCount() + stack.getCount();
                    existing.stack.setCount((int) Math.min(total, Integer.MAX_VALUE));
                }
            }
            if (merged == null || merged.isEmpty()) continue;

            List<ItemStack> items = new ArrayList<>(merged.size());
            List<Integer> sampleSlots = new ArrayList<>(merged.size());
            for (MergedStack entry : merged.values()) {
                items.add(entry.stack);
                sampleSlots.add(entry.firstSlot);
            }
            BlockPos immutablePos = pos.immutable();
            entries.add(new NearbyContainersPayload.ContainerEntry(immutablePos, items, sampleSlots));
            itemCount += items.size();

            long entryHash = hashEntry(immutablePos, items);
            containerHashes.put(immutablePos, entryHash);
            xorHash ^= entryHash;
            sumHash += entryHash;
            mixHash += mix64(entryHash ^ 0xD1B54A32D192ED03L);
        }
    }

    private record StackKey(Item item, DataComponentPatch patch) {}
    private record MergedStack(ItemStack stack, int firstSlot) {}

    private static long hashEntry(BlockPos pos, List<ItemStack> items) {
        long h = mix64(pos.asLong() ^ 0x9E3779B97F4A7C15L);
        h = mix64(h ^ items.size());
        for (ItemStack stack : items) {
            int itemId = BuiltInRegistries.ITEM.getId(stack.getItem());
            int compHash = stack.getComponentsPatch().hashCode();
            long stackBits = (((long) itemId) << 32) ^ (compHash & 0xFFFFFFFFL);
            h = mix64(h ^ stackBits);
            h = mix64(h ^ stack.getCount());
        }
        return h;
    }

    private static long mix64(long z) {
        z = (z ^ (z >>> 30)) * 0xBF58476D1CE4E5B9L;
        z = (z ^ (z >>> 27)) * 0x94D049BB133111EBL;
        return z ^ (z >>> 31);
    }

    public ServerPlayer player() {
        return player;
    }

    public ServerLevel level() {
        return level;
    }

    public List<NearbyContainersPayload.ContainerEntry> results() {
        return entries;
    }

    /** Per-container content hashes for computing incremental deltas against the previous sync. */
    public Map<BlockPos, Long> containerHashes() {
        return containerHashes;
    }

    /** Order-independent summary of the scanned containers and items, used to skip redundant syncs. */
    public SyncFingerprint fingerprint() {
        return new SyncFingerprint(level.dimension(), entries.size(), itemCount, xorHash, sumHash, mixHash);
    }

    public record SyncFingerprint(
            ResourceKey<Level> dimension,
            int containerCount,
            int itemCount,
            long xorHash,
            long sumHash,
            long mixHash
    ) {}
}
