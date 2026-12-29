package red.jackf.chesttracker.impl.server;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.chunk.LevelChunk;
import red.jackf.chesttracker.impl.network.NearbyContainersPayload;

import java.util.ArrayList;
import java.util.List;

/**
 * Incremental nearby-container scan. Instead of walking every chunk in one tick (which freezes
 * the server in a warehouse), the job reads a few chunks per tick and reports when it is done.
 */
public final class NearbyScanJob {
    /** Chunks read per tick; keeps a large scan from stalling the server. */
    private static final int CHUNKS_PER_TICK = 4;

    private final ServerPlayer player;
    private final ServerLevel level;
    private final BlockPos center;
    private final double radiusSq;
    private final int chunkRadius;
    private final ChunkPos centerChunk;
    private final int side;
    private final int totalChunks;

    private final List<NearbyContainersPayload.ContainerEntry> entries = new ArrayList<>();
    private int itemCount;
    private long xorHash;
    private long sumHash;
    private long mixHash;
    private int index;

    public NearbyScanJob(ServerPlayer player, int radiusBlocks) {
        this.player = player;
        this.level = player.level();
        this.center = player.blockPosition();
        this.radiusSq = (double) radiusBlocks * radiusBlocks;
        this.chunkRadius = (radiusBlocks >> 4) + 1;
        this.centerChunk = new ChunkPos(center);
        this.side = chunkRadius * 2 + 1;
        this.totalChunks = side * side;
    }

    /** Read the next slice; returns true when the scan is finished. */
    public boolean tick() {
        int end = Math.min(index + CHUNKS_PER_TICK, totalChunks);
        while (index < end) {
            int dx = (index % side) - chunkRadius;
            int dz = (index / side) - chunkRadius;
            index++;
            scanChunk(centerChunk.x + dx, centerChunk.z + dz);
        }
        return index >= totalChunks;
    }

    private void scanChunk(int chunkX, int chunkZ) {
        LevelChunk chunk = level.getChunkSource().getChunkNow(chunkX, chunkZ);
        if (chunk == null) return;

        for (BlockEntity blockEntity : chunk.getBlockEntities().values()) {
            if (!(blockEntity instanceof Container container)) continue;

            BlockPos pos = blockEntity.getBlockPos();
            if (pos.distSqr(center) > radiusSq) continue;

            List<ItemStack> items = new ArrayList<>();
            for (int i = 0; i < container.getContainerSize(); i++) {
                ItemStack stack = container.getItem(i);
                if (stack != null && !stack.isEmpty()) items.add(stack.copy());
            }
            if (items.isEmpty()) continue;

            BlockPos immutablePos = pos.immutable();
            entries.add(new NearbyContainersPayload.ContainerEntry(immutablePos, items));
            itemCount += items.size();

            long entryHash = hashEntry(immutablePos, items);
            xorHash ^= entryHash;
            sumHash += entryHash;
            mixHash += mix64(entryHash ^ 0xD1B54A32D192ED03L);
        }
    }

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
