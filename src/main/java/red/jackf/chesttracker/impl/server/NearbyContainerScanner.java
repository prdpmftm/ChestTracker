package red.jackf.chesttracker.impl.server;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.ChunkPos;
import red.jackf.chesttracker.impl.network.NearbyContainersPayload;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Server side scan of the containers around a player. Only loaded chunks are read, and the
 * result is capped so a single request cannot produce a huge packet.
 *
 * <p>Candidates are sorted by distance before applying the caps, so a storage room does not get
 * cut off on one side just because the chunk iteration happened to start there.</p>
 */
public final class NearbyContainerScanner {
    private static final int MAX_CONTAINERS = 256;
    /** Keep the packet comfortably below the network limit even in large storage rooms. */
    private static final int MAX_ITEMS = 1024;
    /** Matches the per-container limit of the item list codec in {@code NearbyContainersPayload}. */
    private static final int MAX_ITEMS_PER_CONTAINER = 64;
    /** Upper bound on candidates kept in memory before sorting. */
    private static final int MAX_CANDIDATES = 2048;

    private NearbyContainerScanner() {
    }

    public static NearbyContainersPayload scan(ServerPlayer player, int radiusBlocks) {
        ServerLevel level = player.level();
        BlockPos center = player.blockPosition();
        double radiusSq = (double) radiusBlocks * radiusBlocks;
        int chunkRadius = (radiusBlocks >> 4) + 1;
        ChunkPos centerChunk = new ChunkPos(center);

        List<Candidate> candidates = new ArrayList<>();

        outer:
        for (int dx = -chunkRadius; dx <= chunkRadius; dx++) {
            for (int dz = -chunkRadius; dz <= chunkRadius; dz++) {
                LevelChunk chunk = level.getChunkSource().getChunkNow(centerChunk.x + dx, centerChunk.z + dz);
                if (chunk == null) continue;

                for (BlockEntity blockEntity : chunk.getBlockEntities().values()) {
                    if (!(blockEntity instanceof Container container)) continue;

                    BlockPos pos = blockEntity.getBlockPos();
                    double dist = pos.distSqr(center);
                    if (dist > radiusSq) continue;

                    List<ItemStack> items = new ArrayList<>();
                    for (int i = 0; i < container.getContainerSize(); i++) {
                        ItemStack stack = container.getItem(i);
                        // a broken modded container may return null; never let it kill the scan
                        if (stack != null && !stack.isEmpty()) items.add(stack.copy());
                    }
                    if (items.isEmpty()) continue;
                    // modded containers can have more slots than the payload codec allows
                    if (items.size() > MAX_ITEMS_PER_CONTAINER)
                        items = new ArrayList<>(items.subList(0, MAX_ITEMS_PER_CONTAINER));

                    candidates.add(new Candidate(pos.immutable(), items, dist));
                    if (candidates.size() >= MAX_CANDIDATES) break outer;
                }
            }
        }

        // closest first, so the caps below never drop the containers right next to the player
        candidates.sort(Comparator.comparingDouble(Candidate::distance));

        List<NearbyContainersPayload.ContainerEntry> entries = new ArrayList<>();
        int itemCount = 0;
        for (Candidate candidate : candidates) {
            if (entries.size() >= MAX_CONTAINERS) break;
            if (itemCount + candidate.items.size() > MAX_ITEMS) break;
            entries.add(new NearbyContainersPayload.ContainerEntry(candidate.pos, candidate.items));
            itemCount += candidate.items.size();
        }

        return new NearbyContainersPayload(entries);
    }

    private record Candidate(BlockPos pos, List<ItemStack> items, double distance) {
    }
}
