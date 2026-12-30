package red.jackf.chesttracker.impl.server;

import net.fabricmc.api.EnvType;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.entity.event.v1.ServerEntityWorldChangeEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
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

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Server side entrypoint. Sends the search limits to clients and keeps subscribed clients up
 * to date with the contents of the containers around them.
 */
public class ChestTrackerServer implements ModInitializer {
    private static final Logger LOGGER = LogManager.getLogger("chesttracker/server");

    /** Last time an on-demand refresh was served, used to rate limit manual requests. */
    private static final Map<UUID, Long> LAST_SCAN = new ConcurrentHashMap<>();
    /** Scans currently in progress, spread over server ticks. */
    private static final Map<UUID, NearbyScanJob> JOBS = new HashMap<>();
    /** Players waiting for a concurrent scan slot (server thread only). */
    private static final ArrayDeque<UUID> SCAN_QUEUE = new ArrayDeque<>();
    private static final Set<UUID> QUEUED_PLAYERS = new HashSet<>();
    /** Snapshot state last sent to each player; enables unchanged skips and incremental deltas. */
    private static final Map<UUID, LastSyncState> LAST_SYNC = new ConcurrentHashMap<>();
    /** Global budget so many players asking at once cannot flood the server with scans. */
    private static final long GLOBAL_SCAN_INTERVAL_MS = 50;
    private static long lastGlobalScan = 0;

    private record LastSyncState(NearbyScanJob.SyncFingerprint fingerprint, Map<BlockPos, Long> containerHashes) {}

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

        // /chesttracker reload (OP level 2+ or console) to hot-reload chesttracker-server.json
        CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) ->
                dispatcher.register(Commands.literal("chesttracker")
                        .requires(source -> source.permissions().hasPermission(Permissions.COMMANDS_GAMEMASTER))
                        .then(Commands.literal("reload").executes(ctx -> {
                            ServerLimitsConfig.load();
                            MinecraftServer server = ctx.getSource().getServer();
                            sendLimitsToAll(server);
                            ServerLimitsConfig cfg = ServerLimitsConfig.get();
                            ctx.getSource().sendSuccess(() -> Component.literal(String.format(
                                    "Chest Tracker config reloaded (sync=%s, cooldown=%dms, concurrent=%d, chunks/tick=%d, remoteTake=%s, maxTake=%d, logSync=%s, logTake=%s)",
                                    cfg.nearbyContainerSyncEnabled,
                                    cfg.nearbyContainerScanCooldownMs,
                                    cfg.nearbyContainerMaxConcurrentScans,
                                    cfg.nearbyContainerChunksPerTick,
                                    cfg.remoteTakeEnabled,
                                    cfg.remoteTakeMaxPerRequest,
                                    cfg.logNearbyContainerSync,
                                    cfg.logRemoteTake)), true);
                            return 1;
                        }))));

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
            forgetScanState(uuid);
            RemoteTakeHandler.forget(uuid);
        });

        // clients clear their nearby cache on dimension change, so drop the remembered snapshot too
        ServerEntityWorldChangeEvents.AFTER_PLAYER_CHANGE_WORLD.register((player, origin, destination) ->
                forgetScanState(player.getUUID()));

        ServerPlayerEvents.AFTER_RESPAWN.register((oldPlayer, newPlayer, alive) ->
                forgetScanState(newPlayer.getUUID()));

        // pick up config changes made before /reload
        ServerLifecycleEvents.END_DATA_PACK_RELOAD.register((server, resourceManager, success) -> {
            if (!success) return;
            ServerLimitsConfig.load();
            for (ServerPlayer player : server.getPlayerList().getPlayers()) sendLimits(player);
        });
    }

    private static void forgetScanState(UUID uuid) {
        JOBS.remove(uuid);
        LAST_SYNC.remove(uuid);
        if (QUEUED_PLAYERS.remove(uuid)) {
            SCAN_QUEUE.remove(uuid);
        }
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

    /** Send the contents of the containers around {@code player}, on demand (queued if concurrent slots are full). */
    private static void pushContents(ServerPlayer player) {
        MinecraftServer server = player.level().getServer();
        if (server == null) return;
        if (!ServerPlayNetworking.canSend(player, NearbyContainersPayload.TYPE)) return;
        UUID uuid = player.getUUID();
        // one running or queued scan per player
        if (JOBS.containsKey(uuid) || QUEUED_PLAYERS.contains(uuid)) return;

        int maxConcurrent = Math.max(1, ServerLimitsConfig.get().nearbyContainerMaxConcurrentScans);
        if (JOBS.size() >= maxConcurrent) {
            QUEUED_PLAYERS.add(uuid);
            SCAN_QUEUE.addLast(uuid);
            return;
        }
        startScanJob(player);
    }

    private static void startScanJob(ServerPlayer player) {
        // fixed six-chunk circle around the player, independent of the server view distance
        int chunks = 6;
        int chunksPerTick = Math.max(1, Math.min(ServerLimitsConfig.get().nearbyContainerChunksPerTick, 64));
        JOBS.put(player.getUUID(), new NearbyScanJob(player, chunks * 16, chunksPerTick));
    }

    /** Advance running scans a few chunks per tick so a warehouse does not freeze the server. */
    private static void tickScans(MinecraftServer server) {
        if (!JOBS.isEmpty()) {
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
                    sendBatchesIfChanged(player, job.results(), job.containerHashes(), job.fingerprint());
                    iterator.remove();
                }
            }
        }

        if (!SCAN_QUEUE.isEmpty()) {
            ServerLimitsConfig config = ServerLimitsConfig.get();
            int maxConcurrent = Math.max(1, config.nearbyContainerMaxConcurrentScans);
            while (JOBS.size() < maxConcurrent && !SCAN_QUEUE.isEmpty()) {
                UUID nextId = SCAN_QUEUE.pollFirst();
                QUEUED_PLAYERS.remove(nextId);
                if (JOBS.containsKey(nextId)) continue;
                ServerPlayer queued = server.getPlayerList().getPlayer(nextId);
                if (queued == null || queued.hasDisconnected()) continue;
                if (!config.nearbyContainerSyncEnabled) continue;
                if (config.nearbyContainerSyncPermissionLevel > 0
                        && !hasPermissionLevel(queued, config.nearbyContainerSyncPermissionLevel)) continue;
                if (!ServerPlayNetworking.canSend(queued, NearbyContainersPayload.TYPE)) continue;
                startScanJob(queued);
            }
        }
    }

    private static final java.util.concurrent.atomic.AtomicInteger SCAN_ID = new java.util.concurrent.atomic.AtomicInteger();

    private static void sendBatchesIfChanged(
            ServerPlayer player,
            List<NearbyContainersPayload.ContainerEntry> scanned,
            Map<BlockPos, Long> currentHashes,
            NearbyScanJob.SyncFingerprint fingerprint
    ) {
        LastSyncState previous = LAST_SYNC.get(player.getUUID());
        if (previous != null && fingerprint.equals(previous.fingerprint())) {
            LOGGER.debug("Nearby sync unchanged for {}: {} containers, skipping send",
                    player.getName().getString(), scanned.size());
            return;
        }

        boolean fullSync = previous == null || !previous.fingerprint().dimension().equals(fingerprint.dimension());
        List<NearbyContainersPayload.ContainerEntry> toSend;
        List<BlockPos> removed;

        if (fullSync) {
            toSend = scanned;
            removed = List.of();
        } else {
            Map<BlockPos, Long> prevHashes = previous.containerHashes();
            List<NearbyContainersPayload.ContainerEntry> changed = new ArrayList<>();
            for (var entry : scanned) {
                Long prevHash = prevHashes.get(entry.pos());
                Long curHash = currentHashes.get(entry.pos());
                if (prevHash == null || !prevHash.equals(curHash)) {
                    changed.add(entry);
                }
            }
            List<BlockPos> removedList = new ArrayList<>();
            for (BlockPos prevPos : prevHashes.keySet()) {
                if (!currentHashes.containsKey(prevPos)) {
                    removedList.add(prevPos);
                }
            }
            if (changed.isEmpty() && removedList.isEmpty()) {
                LAST_SYNC.put(player.getUUID(), new LastSyncState(fingerprint, currentHashes));
                return;
            }
            // If player moved far enough that a delta would be larger than a clean snapshot, send full sync
            if (removedList.size() > 512 && changed.size() + removedList.size() >= scanned.size()) {
                fullSync = true;
                toSend = scanned;
                removed = List.of();
            } else {
                toSend = changed;
                removed = removedList;
            }
        }

        LAST_SYNC.put(player.getUUID(), new LastSyncState(fingerprint, currentHashes));

        int containerBatches = (toSend.size() + NearbyContainersPayload.BATCH_SIZE - 1) / NearbyContainersPayload.BATCH_SIZE;
        int removedBatches = (removed.size() + NearbyContainersPayload.REMOVED_BATCH_SIZE - 1) / NearbyContainersPayload.REMOVED_BATCH_SIZE;
        int total = Math.max(1, Math.max(containerBatches, removedBatches));
        int scanId = SCAN_ID.incrementAndGet();

        String mode = fullSync ? "full" : "delta";
        if (ServerLimitsConfig.get().logNearbyContainerSync) {
            LOGGER.info("Nearby sync ({}) for {}: {} containers, {} removed in {} batch(es) (scan {})",
                    mode, player.getName().getString(), toSend.size(), removed.size(), total, scanId);
        } else {
            LOGGER.debug("Nearby sync ({}) for {}: {} containers, {} removed in {} batch(es) (scan {})",
                    mode, player.getName().getString(), toSend.size(), removed.size(), total, scanId);
        }

        for (int i = 0; i < total; i++) {
            int cFrom = Math.min(toSend.size(), i * NearbyContainersPayload.BATCH_SIZE);
            int cTo = Math.min(toSend.size(), cFrom + NearbyContainersPayload.BATCH_SIZE);
            List<NearbyContainersPayload.ContainerEntry> cSlice = cFrom < cTo
                    ? List.copyOf(toSend.subList(cFrom, cTo)) : List.of();

            int rFrom = Math.min(removed.size(), i * NearbyContainersPayload.REMOVED_BATCH_SIZE);
            int rTo = Math.min(removed.size(), rFrom + NearbyContainersPayload.REMOVED_BATCH_SIZE);
            List<BlockPos> rSlice = rFrom < rTo
                    ? List.copyOf(removed.subList(rFrom, rTo)) : List.of();

            ServerPlayNetworking.send(player, new NearbyContainersPayload(cSlice, rSlice, fullSync, i, total, scanId));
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
