package red.jackf.chesttracker.impl.server;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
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
    /** Hard safety caps for an all-items warehouse. */
    private static final int MAX_CONTAINERS = 65536;
    private static final int MAX_ITEMS = 524288;
    private static final int MAX_ITEMS_PER_CONTAINER = 512;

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
            if (entries.size() >= MAX_CONTAINERS || itemCount >= MAX_ITEMS) {
                index = totalChunks;
                return true;
            }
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
            if (items.size() > MAX_ITEMS_PER_CONTAINER)
                items = new ArrayList<>(items.subList(0, MAX_ITEMS_PER_CONTAINER));

            entries.add(new NearbyContainersPayload.ContainerEntry(pos.immutable(), items));
            itemCount += items.size();
        }
    }

    public ServerPlayer player() {
        return player;
    }

    public List<NearbyContainersPayload.ContainerEntry> results() {
        return entries;
    }
}
