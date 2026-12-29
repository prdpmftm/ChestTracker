package red.jackf.chesttracker.impl.server;

import net.fabricmc.api.EnvType;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.entity.event.v1.ServerEntityWorldChangeEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.permissions.Permissions;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import red.jackf.chesttracker.impl.network.NearbyContainersPayload;
import red.jackf.chesttracker.impl.network.RemoteTakePayload;
import red.jackf.chesttracker.impl.network.RemoteTakeResultPayload;
import red.jackf.chesttracker.impl.network.RequestNearbyContainersPayload;
import red.jackf.chesttracker.impl.network.ServerLimitsPayload;

import java.util.List;
import java.util.concurrent.ConcurrentHashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Server side entrypoint. Sends the search limits to clients and keeps subscribed clients up
 * to date with the contents of the containers around them.
 */
public class ChestTrackerServer implements ModInitializer {
    private static final Logger LOGGER = LogManager.getLogger("chesttracker/server");

    /** Last time an on-demand refresh was served, used to rate limit manual requests. */
    private static final Map<UUID, Long> LAST_SCAN = new ConcurrentHashMap<>();
    /** Scans currently in progress, spread over server ticks. */
    private static final Map<UUID, NearbyScanJob> JOBS = new java.util.HashMap<>();
    /** Fingerprint of the last snapshot sent to each player; avoids resending identical batches. */
    private static final Map<UUID, NearbyScanJob.SyncFingerprint> LAST_SYNC = new ConcurrentHashMap<>();
    /** Global budget so many players asking at once cannot flood the server with scans. */
    private static final long GLOBAL_SCAN_INTERVAL_MS = 50;
    private static long lastGlobalScan = 0;

    @Override
    public void onInitialize() {
        // registered in the common initializer so both sides know the packet types
        PayloadTypeRegistry.playS2C().register(ServerLimitsPayload.TYPE, ServerLimitsPayload.STREAM_CODEC);
        PayloadTypeRegistry.playS2C().register(NearbyContainersPayload.TYPE, NearbyContainersPayload.STREAM_CODEC);
        PayloadTypeRegistry.playC2S().register(RequestNearbyContainersPayload.TYPE, RequestNearbyContainersPayload.STREAM_CODEC);
        PayloadTypeRegistry.playS2C().register(RemoteTakeResultPayload.TYPE, RemoteTakeResultPayload.STREAM_CODEC);
        PayloadTypeRegistry.playC2S().register(RemoteTakePayload.TYPE, RemoteTakePayload.STREAM_CODEC);

        if (FabricLoader.getInstance().getEnvironmentType() != EnvType.SERVER) return;

        ServerLimitsConfig.load();

        ServerLifecycleEvents.SERVER_STARTED.register(server -> {
            ServerLimitsConfig config = ServerLimitsConfig.get();
            // fixed six-chunk radius, independent of the view distance
            int chunks = config.enabled ? 6 : 0;
            if (chunks <= 0) {
                LOGGER.info("Chest Tracker limits disabled; clients keep their own ranges");
            } else {
                LOGGER.info("Chest Tracker limits: {} blocks ({} chunks) - itemList={}, search/highlights={}",
                        chunks * 16, chunks, config.enforceItemListRange, config.enforceSearchRange);
            }
        });

        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> sendLimits(handler.player));

        // nearby scans are spread over ticks instead of running in one blocking pass
        ServerTickEvents.END_SERVER_TICK.register(ChestTrackerServer::tickScans);

        // subscribing also serves as an immediate refresh request; periodic push keeps it live
        ServerPlayNetworking.registerGlobalReceiver(RequestNearbyContainersPayload.TYPE, (payload, context) -> {
            ServerPlayer player = context.player();
            ServerLimitsConfig config = ServerLimitsConfig.get();

            // never trust the client: the feature can be disabled and gated to operators
            if (!config.nearbyContainerSyncEnabled) return;
            // use the real permission level: isOp() would let a level-1 op pass a level-4 gate
            if (config.nearbyContainerSyncPermissionLevel > 0
                    && !hasPermissionLevel(player, config.nearbyContainerSyncPermissionLevel)) return;

            long now = System.currentTimeMillis();
            long cooldown = Math.max(100, config.nearbyContainerScanCooldownMs);
            Long last = LAST_SCAN.get(player.getUUID());
            if (last != null && now - last < cooldown) return;
            LAST_SCAN.put(player.getUUID(), now);

            context.server().execute(() -> {
                // global rate limit, checked on the server thread
                long tickNow = System.currentTimeMillis();
                if (tickNow - lastGlobalScan < GLOBAL_SCAN_INTERVAL_MS) return;
                lastGlobalScan = tickNow;
                pushContents(player);
            });
        });

        // experimental remote take; RemoteTakeHandler validates config, permission, range and cooldown
        ServerPlayNetworking.registerGlobalReceiver(RemoteTakePayload.TYPE, (payload, context) ->
                context.server().execute(() -> RemoteTakeHandler.handle(context.player(), payload)));

        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
            UUID uuid = handler.player.getUUID();
            LAST_SCAN.remove(uuid);
            JOBS.remove(uuid);
            LAST_SYNC.remove(uuid);
            RemoteTakeHandler.forget(uuid);
        });

        // clients clear their nearby cache on dimension change, so drop the remembered digest too
        ServerEntityWorldChangeEvents.AFTER_PLAYER_CHANGE_WORLD.register((player, origin, destination) -> {
            UUID uuid = player.getUUID();
            JOBS.remove(uuid);
            LAST_SYNC.remove(uuid);
        });

        ServerPlayerEvents.AFTER_RESPAWN.register((oldPlayer, newPlayer, alive) -> {
            UUID uuid = newPlayer.getUUID();
            JOBS.remove(uuid);
            LAST_SYNC.remove(uuid);
        });

        // pick up config changes made before /reload
        ServerLifecycleEvents.END_DATA_PACK_RELOAD.register((server, resourceManager, success) -> {
            if (!success) return;
            ServerLimitsConfig.load();
            for (ServerPlayer player : server.getPlayerList().getPlayers()) sendLimits(player);
        });
    }

    /** Map the old numeric permission level to the 1.21.11 permission set. */
    static boolean hasPermissionLevel(ServerPlayer player, int level) {
        return switch (level) {
            case 1 -> player.permissions().hasPermission(Permissions.COMMANDS_MODERATOR);
            case 2 -> player.permissions().hasPermission(Permissions.COMMANDS_GAMEMASTER);
            case 3 -> player.permissions().hasPermission(Permissions.COMMANDS_ADMIN);
            default -> player.permissions().hasPermission(Permissions.COMMANDS_OWNER);
        };
    }

    /** Send the contents of the containers around {@code player}, on demand. */
    private static void pushContents(ServerPlayer player) {
        MinecraftServer server = player.level().getServer();
        if (server == null) return;
        if (!ServerPlayNetworking.canSend(player, NearbyContainersPayload.TYPE)) return;
        // one running scan per player
        if (JOBS.containsKey(player.getUUID())) return;

        // fixed six-chunk circle around the player, independent of the server view distance
        int chunks = 6;

        JOBS.put(player.getUUID(), new NearbyScanJob(player, chunks * 16));
    }

    /** Advance running scans a few chunks per tick so a warehouse does not freeze the server. */
    private static void tickScans(MinecraftServer server) {
        if (JOBS.isEmpty()) return;
        var iterator = JOBS.entrySet().iterator();
        while (iterator.hasNext()) {
            var entry = iterator.next();
            ServerPlayer player = server.getPlayerList().getPlayer(entry.getKey());
            NearbyScanJob job = entry.getValue();
            if (player == null || player.hasDisconnected() || player.level() != job.level()) {
                iterator.remove();
                continue;
            }
            if (job.tick()) {
                LAST_SCAN.put(player.getUUID(), System.currentTimeMillis());
                sendBatchesIfChanged(player, job.results(), job.fingerprint());
                iterator.remove();
            }
        }
    }

    private static final java.util.concurrent.atomic.AtomicInteger SCAN_ID = new java.util.concurrent.atomic.AtomicInteger();

    private static void sendBatchesIfChanged(
            ServerPlayer player,
            List<NearbyContainersPayload.ContainerEntry> scanned,
            NearbyScanJob.SyncFingerprint fingerprint
    ) {
        NearbyScanJob.SyncFingerprint previous = LAST_SYNC.get(player.getUUID());
        if (fingerprint.equals(previous)) {
            LOGGER.debug("Nearby sync unchanged for {}: {} containers, skipping send",
                    player.getName().getString(), scanned.size());
            return;
        }
        LAST_SYNC.put(player.getUUID(), fingerprint);

        int total = Math.max(1, (scanned.size() + NearbyContainersPayload.BATCH_SIZE - 1) / NearbyContainersPayload.BATCH_SIZE);
        int scanId = SCAN_ID.incrementAndGet();
        if (ServerLimitsConfig.get().logNearbyContainerSync) {
            LOGGER.info("Nearby sync for {}: {} containers in {} batch(es) (scan {})",
                    player.getName().getString(), scanned.size(), total, scanId);
        } else {
            LOGGER.debug("Nearby sync for {}: {} containers in {} batch(es) (scan {})",
                    player.getName().getString(), scanned.size(), total, scanId);
        }
        for (int i = 0; i < total; i++) {
            int from = i * NearbyContainersPayload.BATCH_SIZE;
            int to = Math.min(scanned.size(), from + NearbyContainersPayload.BATCH_SIZE);
            ServerPlayNetworking.send(player, new NearbyContainersPayload(
                    java.util.List.copyOf(scanned.subList(from, to)), i, total, scanId));
        }
    }


    /**
     * Push the current limits to one player. Clients without the mod, or servers with the
     * limit disabled, are ignored.
     */
    public static void sendLimits(ServerPlayer player) {
        ServerLimitsConfig config = ServerLimitsConfig.get();
        MinecraftServer server = player.level().getServer();
        if (server == null) return;

        // radius follows the server view-distance unless a fixed value is configured
        int chunks = config.enabled ? 6 : 0;
        if (chunks <= 0) return;
        boolean canSend = ServerPlayNetworking.canSend(player, ServerLimitsPayload.TYPE);
        LOGGER.info("Chest Tracker limits to {}: canSend={} chunks={}", player.getName().getString(), canSend, chunks);
        if (!canSend) return;

        int blocks = chunks * 16;
        LOGGER.debug("Sending Chest Tracker limits to {}: {} blocks ({} chunks)", player.getName().getString(), blocks, chunks);
        ServerPlayNetworking.send(player, new ServerLimitsPayload(
                blocks,
                config.enforceItemListRange,
                config.enforceSearchRange
        ));
    }

    public static void sendLimitsToAll(MinecraftServer server) {
        for (ServerPlayer player : server.getPlayerList().getPlayers()) sendLimits(player);
    }
}
