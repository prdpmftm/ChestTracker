package red.jackf.chesttracker.impl.server;

import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.HopperBlockEntity;
import net.minecraft.world.level.chunk.LevelChunk;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import red.jackf.chesttracker.impl.network.RemoteTakePayload;
import red.jackf.chesttracker.impl.network.RemoteTakeResultPayload;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Server side implementation of the experimental remote-take feature.
 *
 * <p>Everything is decided here: whether the feature is enabled, the caller's permission level,
 * the distance to the container and a per-player cooldown. The client cannot point at a container
 * it cannot reach: the server always picks the closest loaded container that holds the item.</p>
 */
public final class RemoteTakeHandler {
    private static final Logger LOGGER = LogManager.getLogger("chesttracker/server");
    private static final Map<UUID, Long> LAST_TAKE = new ConcurrentHashMap<>();
    /** Default cap matching a full player inventory (36 slots * 64). */
    private static final int MAX_PER_REQUEST = 2304;

    private RemoteTakeHandler() {
    }

    public static void handle(ServerPlayer player, RemoteTakePayload payload) {
        ItemStack wanted = payload.stack();
        if (wanted == null || wanted.isEmpty()) return;

        ServerLimitsConfig config = ServerLimitsConfig.get();
        if (!config.remoteTakeEnabled) {
            reply(player, false, 0, "disabled");
            return;
        }
        if (config.remoteTakePermissionLevel > 0
                && !ChestTrackerServer.hasPermissionLevel(player, config.remoteTakePermissionLevel)) {
            reply(player, false, 0, "permission");
            return;
        }

        long now = System.currentTimeMillis();
        long cooldown = Math.max(100, config.remoteTakeCooldownMs);
        Long last = LAST_TAKE.get(player.getUUID());
        if (last != null && now - last < cooldown) {
            reply(player, false, 0, "cooldown");
            return;
        }
        LAST_TAKE.put(player.getUUID(), now);

        MinecraftServer server = player.level().getServer();
        if (server == null) return;
        // same six-chunk radius as search and nearby sync
        int range = config.remoteTakeMaxRangeBlocks > 0 ? config.remoteTakeMaxRangeBlocks : 6 * 16;

        // exact component match first (direct hinted position before full fallback scan)
        BlockPos hintedPos = payload.targetPos().orElse(null);
        Container found = hintedPos != null ? resolveTargetContainer(player, hintedPos, wanted, range, config, false) : null;
        if (found == null) {
            found = findClosestContainer(player, wanted, range, config, false);
        }
        boolean shulkerFallback = false;
        if (found == null) {
            found = hintedPos != null ? resolveTargetContainer(player, hintedPos, wanted, range, config, true) : null;
            if (found == null) {
                found = findClosestContainer(player, wanted, range, config, true);
            }
            shulkerFallback = found != null;
        }
        if (found == null) {
            reply(player, false, 0, "missing");
            return;
        }

        int maxPerRequest = config.remoteTakeMaxPerRequest > 0 ? config.remoteTakeMaxPerRequest : MAX_PER_REQUEST;
        int moved = moveOut(player, found, wanted, shulkerFallback, maxPerRequest);
        if (moved > 0) {
            if (config.logRemoteTake) {
                LOGGER.info("Remote take: {} moved {}x {} (range {})", player.getName().getString(),
                        moved, wanted.getHoverName().getString(), range);
            } else {
                LOGGER.debug("Remote take: {} moved {}x {} (range {})", player.getName().getString(),
                        moved, wanted.getHoverName().getString(), range);
            }
        }
        reply(player, moved > 0, moved, moved > 0 ? "" : "full");
    }

    public static void forget(UUID player) {
        LAST_TAKE.remove(player);
    }

    /** Direct lookup of a client-hinted container position with full range/chunk/permission/blacklist validation. */
    private static Container resolveTargetContainer(ServerPlayer player, BlockPos pos, ItemStack wanted, int range,
                                                    ServerLimitsConfig config, boolean allowShulkerFallback) {
        double rangeSq = (double) range * range;
        if (pos.distSqr(player.blockPosition()) > rangeSq) return null;
        LevelChunk chunk = player.level().getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4);
        if (chunk == null) return null;
        BlockEntity blockEntity = chunk.getBlockEntities().get(pos);
        if (blockEntity == null) return null;
        return validateTarget(player, blockEntity, wanted, config, allowShulkerFallback);
    }

    /** Closest loaded container, within {@code range} blocks, that still holds the requested item. */
    private static Container findClosestContainer(ServerPlayer player, ItemStack wanted, int range,
                                                  ServerLimitsConfig config, boolean allowShulkerFallback) {
        ServerLevel level = player.level();
        BlockPos center = player.blockPosition();
        double rangeSq = (double) range * range;
        int chunkRadius = (range >> 4) + 1;
        int centerChunkX = center.getX() >> 4;
        int centerChunkZ = center.getZ() >> 4;

        Container best = null;
        double bestDist = Double.MAX_VALUE;

        for (int dx = -chunkRadius; dx <= chunkRadius; dx++) {
            for (int dz = -chunkRadius; dz <= chunkRadius; dz++) {
                LevelChunk chunk = level.getChunkSource().getChunkNow(centerChunkX + dx, centerChunkZ + dz);
                if (chunk == null) continue;
                for (BlockEntity blockEntity : chunk.getBlockEntities().values()) {
                    BlockPos pos = blockEntity.getBlockPos();
                    double dist = pos.distSqr(center);
                    if (dist > rangeSq || dist >= bestDist) continue;
                    Container container = validateTarget(player, blockEntity, wanted, config, allowShulkerFallback);
                    if (container == null) continue;
                    best = container;
                    bestDist = dist;
                }
            }
        }
        return best;
    }

    private static Container validateTarget(ServerPlayer player, BlockEntity blockEntity, ItemStack wanted,
                                            ServerLimitsConfig config, boolean allowShulkerFallback) {
        // hoppers are never a valid remote-take target, and neither is anything the
        // server owner put in remoteTakeBlockedBlocks
        if (blockEntity instanceof HopperBlockEntity) return null;
        String blockId = blockId(blockEntity);
        if (isBlocked(config, blockId)) return null;
        if (!passesPerBlockPermission(player, config, blockId)) return null;
        if (!(blockEntity instanceof Container container)) return null;
        if (!container.stillValid(player)) return null;
        if (!contains(container, wanted, allowShulkerFallback)) return null;
        return container;
    }

    private static String blockId(BlockEntity blockEntity) {
        return net.minecraft.core.registries.BuiltInRegistries.BLOCK
                .getKey(blockEntity.getBlockState().getBlock()).toString();
    }

    private static boolean isBlocked(ServerLimitsConfig config, String blockId) {
        return config.remoteTakeBlockedBlocks != null && config.remoteTakeBlockedBlocks.contains(blockId);
    }

    /** Per-block levels only ever make a container stricter than the global default. */
    private static boolean passesPerBlockPermission(ServerPlayer player, ServerLimitsConfig config, String blockId) {
        if (config.remoteTakeBlockPermissions == null) return true;
        Integer required = config.remoteTakeBlockPermissions.get(blockId);
        if (required == null || required <= 0) return true;
        return ChestTrackerServer.hasPermissionLevel(player, required);
    }

    /**
     * Whether a container slot satisfies the request. Exact component matching is preferred; shulker
     * boxes fall back to the item itself so a box with contents can still be taken when the list
     * shows a plain box.
     */
    private static boolean matches(ItemStack slot, ItemStack wanted, boolean allowShulkerFallback) {
        if (ItemStack.isSameItemSameComponents(slot, wanted)) return true;
        if (!allowShulkerFallback) return false;
        return slot.is(ItemTags.SHULKER_BOXES) && wanted.is(ItemTags.SHULKER_BOXES) && slot.getItem() == wanted.getItem();
    }

    private static boolean contains(Container container, ItemStack wanted, boolean allowShulkerFallback) {
        for (int i = 0; i < container.getContainerSize(); i++) {
            ItemStack stack = container.getItem(i);
            if (stack != null && !stack.isEmpty() && matches(stack, wanted, allowShulkerFallback)) return true;
        }
        return false;
    }

    /** Move up to {@code maxPerRequest} items out of the container and into the player inventory (or drop the rest). */
    private static int moveOut(ServerPlayer player, Container container, ItemStack wanted,
                               boolean allowShulkerFallback, int maxPerRequest) {
        int toTake = Math.min(wanted.getCount(), maxPerRequest);
        int moved = 0;
        for (int i = 0; i < container.getContainerSize() && moved < toTake; i++) {
            // another player may have emptied or broken the container since the scan; the whole
            // request runs on the server thread, so this check plus removeItem stays atomic
            if (!container.stillValid(player)) break;
            ItemStack slot = container.getItem(i);
            if (slot == null || slot.isEmpty()) continue;
            if (!matches(slot, wanted, allowShulkerFallback)) continue;

            int take = Math.min(slot.getCount(), toTake - moved);
            ItemStack moving = slot.copyWithCount(take);
            container.removeItem(i, take);

            // Inventory.add shrinks the passed stack to whatever did not fit
            ItemStack remainder = moving.copy();
            player.getInventory().add(remainder);
            if (!remainder.isEmpty()) player.drop(remainder, false);
            moved += take;
            container.setChanged();
        }
        if (moved > 0) player.containerMenu.broadcastChanges();
        return moved;
    }

    private static void reply(ServerPlayer player, boolean success, int moved, String reason) {
        if (ServerPlayNetworking.canSend(player, RemoteTakeResultPayload.TYPE)) {
            ServerPlayNetworking.send(player, new RemoteTakeResultPayload(success, moved, reason));
        }
    }
}
