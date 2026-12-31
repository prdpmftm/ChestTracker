package red.jackf.chesttracker.impl.server;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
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
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.commands.arguments.coordinates.BlockPosArgument;
import net.minecraft.commands.arguments.item.ItemArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.permissions.Permissions;
import net.minecraft.world.item.ItemStack;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import red.jackf.chesttracker.impl.network.NearbyContainersPayload;
import red.jackf.chesttracker.impl.network.RemoteTakeAreasPayload;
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
 * Server side entrypoint. Sends search limits, manages incremental nearby-container syncing,
 * registers OP-only {@code /chesttracker} commands ({@code reload}, {@code take}, {@code area}),
 * and syncs marked take-area boundaries exclusively to OP level 2+ clients.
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
    /** Tracks each player's last known OP remote-take eligibility so /op and /deop sync immediately. */
    private static final Map<UUID, Boolean> LAST_OP_STATUS = new HashMap<>();
    /** Global budget so many players asking at once cannot flood the server with scans. */
    private static final long GLOBAL_SCAN_INTERVAL_MS = 50;
    private static long lastGlobalScan = 0;
    private static int opCheckTickCounter = 0;

    private record LastSyncState(NearbyScanJob.SyncFingerprint fingerprint, Map<BlockPos, Long> containerHashes) {}

    @Override
    public void onInitialize() {
        // registered in the common initializer so both sides know the packet types
        PayloadTypeRegistry.playS2C().register(ServerLimitsPayload.TYPE, ServerLimitsPayload.STREAM_CODEC);
        PayloadTypeRegistry.playS2C().register(NearbyContainersPayload.TYPE, NearbyContainersPayload.STREAM_CODEC);
        PayloadTypeRegistry.playS2C().register(RemoteTakeAreasPayload.TYPE, RemoteTakeAreasPayload.STREAM_CODEC);
        PayloadTypeRegistry.playC2S().register(RequestNearbyContainersPayload.TYPE, RequestNearbyContainersPayload.STREAM_CODEC);

        if (FabricLoader.getInstance().getEnvironmentType() != EnvType.SERVER) return;

        ServerLimitsConfig.load();
        RemoteTakeAreaManager.load();

        registerCommands();

        ServerLifecycleEvents.SERVER_STARTED.register(server -> {
            ServerLimitsConfig config = ServerLimitsConfig.get();
            int chunks = config.enabled ? 6 : 0;
            if (chunks <= 0) {
                LOGGER.info("Chest Tracker limits disabled; clients keep their own ranges");
            } else {
                LOGGER.info("Chest Tracker limits: {} blocks ({} chunks) - itemList={}, search/highlights={}",
                        chunks * 16, chunks, config.enforceItemListRange, config.enforceSearchRange);
            }
        });

        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> {
            ServerPlayer player = handler.player;
            sendLimits(player);
            boolean canTake = hasRemoteTakePermission(player, ServerLimitsConfig.get());
            LAST_OP_STATUS.put(player.getUUID(), canTake);
            // Only OP 2+ players receive marked take-area boundaries; non-OP players never receive them.
            if (canTake) {
                syncTakeAreasToPlayer(player, true);
            }
        });

        // nearby scans are spread over ticks instead of running in one blocking pass
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            tickScans(server);
            if (++opCheckTickCounter >= 20) {
                opCheckTickCounter = 0;
                checkOpStatusChanges(server);
            }
        });

        ServerPlayNetworking.registerGlobalReceiver(RequestNearbyContainersPayload.TYPE, (payload, context) -> {
            ServerPlayer player = context.player();
            ServerLimitsConfig config = ServerLimitsConfig.get();

            // never trust the client: the feature can be disabled and gated to operators
            if (!config.nearbyContainerSyncEnabled) return;
            if (config.nearbyContainerSyncPermissionLevel > 0
                    && !hasPermissionLevel(player, config.nearbyContainerSyncPermissionLevel)) return;

            long now = System.currentTimeMillis();
            long cooldown = Math.max(100, config.nearbyContainerScanCooldownMs);
            Long last = LAST_SCAN.get(player.getUUID());
            if (last != null && now - last < cooldown) return;
            LAST_SCAN.put(player.getUUID(), now);

            context.server().execute(() -> {
                long tickNow = System.currentTimeMillis();
                if (tickNow - lastGlobalScan < GLOBAL_SCAN_INTERVAL_MS) return;
                lastGlobalScan = tickNow;
                pushContents(player);
            });
        });

        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
            UUID uuid = handler.player.getUUID();
            LAST_SCAN.remove(uuid);
            LAST_OP_STATUS.remove(uuid);
            forgetScanState(uuid);
            RemoteTakeHandler.forget(uuid);
            // Only clear this player's temporary pos1/pos2 selection; saved areas remain shared.
            RemoteTakeAreaManager.clearSelection(uuid);
        });

        // clients clear their nearby cache on dimension change, so drop the remembered snapshot too
        ServerEntityWorldChangeEvents.AFTER_PLAYER_CHANGE_WORLD.register((player, origin, destination) ->
                forgetScanState(player.getUUID()));

        ServerPlayerEvents.AFTER_RESPAWN.register((oldPlayer, newPlayer, alive) ->
                forgetScanState(newPlayer.getUUID()));

        // pick up config and take-area changes made before /reload
        ServerLifecycleEvents.END_DATA_PACK_RELOAD.register((server, resourceManager, success) -> {
            if (!success) return;
            ServerLimitsConfig.load();
            RemoteTakeAreaManager.load();
            sendLimitsToAll(server);
            syncTakeAreasToAll(server);
        });
    }

    private static void registerCommands() {
        CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) -> {
            var root = Commands.literal("chesttracker")
                    .requires(source -> source.permissions().hasPermission(Permissions.COMMANDS_GAMEMASTER));

            // /chesttracker reload
            root.then(Commands.literal("reload")
                    .requires(source -> source.permissions().hasPermission(Permissions.COMMANDS_GAMEMASTER))
                    .executes(ctx -> {
                        if (!requireOp(ctx.getSource())) return 0;
                        ServerLimitsConfig.load();
                        RemoteTakeAreaManager.load();
                        MinecraftServer server = ctx.getSource().getServer();
                        sendLimitsToAll(server);
                        syncTakeAreasToAll(server);
                        ServerLimitsConfig cfg = ServerLimitsConfig.get();
                        ctx.getSource().sendSuccess(() -> Component.literal(String.format(
                                "Chest Tracker config reloaded (sync=%s, cooldown=%dms, concurrent=%d, chunks/tick=%d, remoteTake=%s, op>=%d, areas=%d, logSync=%s, logTake=%s)",
                                cfg.nearbyContainerSyncEnabled,
                                cfg.nearbyContainerScanCooldownMs,
                                cfg.nearbyContainerMaxConcurrentScans,
                                cfg.nearbyContainerChunksPerTick,
                                cfg.remoteTakeEnabled,
                                Math.max(2, cfg.remoteTakePermissionLevel),
                                RemoteTakeAreaManager.listAreas().size(),
                                cfg.logNearbyContainerSync,
                                cfg.logRemoteTake)), true);
                        return 1;
                    }));

            // /chesttracker take <item> [count] [x y z] [slot]
            root.then(Commands.literal("take")
                    .requires(source -> source.permissions().hasPermission(Permissions.COMMANDS_GAMEMASTER))
                    .then(Commands.argument("item", ItemArgument.item(registryAccess))
                            .executes(ctx -> executeTake(ctx, 1, null, -1))
                            .then(Commands.argument("count", IntegerArgumentType.integer(1))
                                    .executes(ctx -> executeTake(ctx, IntegerArgumentType.getInteger(ctx, "count"), null, -1))
                                    .then(Commands.argument("pos", BlockPosArgument.blockPos())
                                            .executes(ctx -> executeTake(
                                                    ctx,
                                                    IntegerArgumentType.getInteger(ctx, "count"),
                                                    BlockPosArgument.getBlockPos(ctx, "pos"),
                                                    -1))
                                            .then(Commands.argument("slot", IntegerArgumentType.integer(0, 4095))
                                                    .executes(ctx -> executeTake(
                                                            ctx,
                                                            IntegerArgumentType.getInteger(ctx, "count"),
                                                            BlockPosArgument.getBlockPos(ctx, "pos"),
                                                            IntegerArgumentType.getInteger(ctx, "slot"))))))));

            // /chesttracker area ...
            var area = Commands.literal("area")
                    .requires(source -> source.permissions().hasPermission(Permissions.COMMANDS_GAMEMASTER));

            area.then(Commands.literal("pos1")
                    .executes(ctx -> executePos1(ctx.getSource(), null))
                    .then(Commands.argument("pos", BlockPosArgument.blockPos())
                            .executes(ctx -> executePos1(ctx.getSource(), BlockPosArgument.getBlockPos(ctx, "pos")))));

            area.then(Commands.literal("pos2")
                    .executes(ctx -> executePos2(ctx.getSource(), null))
                    .then(Commands.argument("pos", BlockPosArgument.blockPos())
                            .executes(ctx -> executePos2(ctx.getSource(), BlockPosArgument.getBlockPos(ctx, "pos")))));

            area.then(Commands.literal("add")
                    .then(Commands.argument("name", StringArgumentType.word())
                            .executes(ctx -> executeAreaAdd(ctx.getSource(), StringArgumentType.getString(ctx, "name")))));

            area.then(Commands.literal("point")
                    .then(Commands.argument("name", StringArgumentType.word())
                            .executes(ctx -> executeAreaPoint(ctx.getSource(), StringArgumentType.getString(ctx, "name"), null))
                            .then(Commands.argument("pos", BlockPosArgument.blockPos())
                                    .executes(ctx -> executeAreaPoint(
                                            ctx.getSource(),
                                            StringArgumentType.getString(ctx, "name"),
                                            BlockPosArgument.getBlockPos(ctx, "pos"))))));

            area.then(Commands.literal("list")
                    .executes(ctx -> executeAreaList(ctx.getSource())));

            area.then(Commands.literal("remove")
                    .then(Commands.argument("name", StringArgumentType.word())
                            .suggests((ctx, builder) -> SharedSuggestionProvider.suggest(RemoteTakeAreaManager.areaNames(), builder))
                            .executes(ctx -> executeAreaRemove(ctx.getSource(), StringArgumentType.getString(ctx, "name")))));

            area.then(Commands.literal("clear")
                    .executes(ctx -> executeAreaClear(ctx.getSource())));

            root.then(area);
            dispatcher.register(root);
        });
    }

    private static boolean requireOp(CommandSourceStack source) {
        if (source.permissions().hasPermission(Permissions.COMMANDS_GAMEMASTER)) return true;
        source.sendFailure(Component.literal("无权限：该指令仅限 OP（等级 >= 2）使用"));
        return false;
    }

    private static int executeTake(CommandContext<CommandSourceStack> ctx, int count, BlockPos pos, int slot) {
        CommandSourceStack source = ctx.getSource();
        if (!requireOp(source)) return 0;
        try {
            ItemStack wanted = ItemArgument.getItem(ctx, "item").createItemStack(1, false);
            return RemoteTakeHandler.handleCommand(source, wanted, count, pos, slot);
        } catch (Exception e) {
            source.sendFailure(Component.literal("物品参数解析失败: " + e.getMessage()));
            return 0;
        }
    }

    private static int executePos1(CommandSourceStack source, BlockPos explicitPos) {
        if (!requireOp(source)) return 0;
        if (!(source.getEntity() instanceof ServerPlayer player)) {
            source.sendFailure(Component.literal("该指令只能由玩家执行"));
            return 0;
        }
        BlockPos pos = explicitPos != null ? explicitPos : player.blockPosition();
        var result = RemoteTakeAreaManager.setPos1(player, pos);
        if (result.success()) {
            source.sendSuccess(() -> Component.literal(result.message()), false);
            return 1;
        }
        source.sendFailure(Component.literal(result.message()));
        return 0;
    }

    private static int executePos2(CommandSourceStack source, BlockPos explicitPos) {
        if (!requireOp(source)) return 0;
        if (!(source.getEntity() instanceof ServerPlayer player)) {
            source.sendFailure(Component.literal("该指令只能由玩家执行"));
            return 0;
        }
        BlockPos pos = explicitPos != null ? explicitPos : player.blockPosition();
        var result = RemoteTakeAreaManager.setPos2(player, pos);
        if (result.success()) {
            source.sendSuccess(() -> Component.literal(result.message()), false);
            return 1;
        }
        source.sendFailure(Component.literal(result.message()));
        return 0;
    }

    private static int executeAreaAdd(CommandSourceStack source, String name) {
        if (!requireOp(source)) return 0;
        if (!(source.getEntity() instanceof ServerPlayer player)) {
            source.sendFailure(Component.literal("该指令只能由玩家执行"));
            return 0;
        }
        var result = RemoteTakeAreaManager.addArea(player, name);
        if (result.success()) {
            syncTakeAreasToAll(source.getServer());
            source.sendSuccess(() -> Component.literal(result.message()), true);
            return 1;
        }
        source.sendFailure(Component.literal(result.message()));
        return 0;
    }

    private static int executeAreaPoint(CommandSourceStack source, String name, BlockPos explicitPos) {
        if (!requireOp(source)) return 0;
        if (!(source.getEntity() instanceof ServerPlayer player)) {
            source.sendFailure(Component.literal("该指令只能由玩家执行"));
            return 0;
        }
        BlockPos pos = explicitPos != null ? explicitPos : player.blockPosition();
        var result = RemoteTakeAreaManager.addPoint(player, name, pos);
        if (result.success()) {
            syncTakeAreasToAll(source.getServer());
            source.sendSuccess(() -> Component.literal(result.message()), true);
            return 1;
        }
        source.sendFailure(Component.literal(result.message()));
        return 0;
    }

    private static int executeAreaList(CommandSourceStack source) {
        if (!requireOp(source)) return 0;
        List<RemoteTakeAreaManager.TakeArea> areas = RemoteTakeAreaManager.listAreas();
        if (areas.isEmpty()) {
            source.sendSuccess(() -> Component.literal("当前没有任何已标记的取物区域"), false);
            return 1;
        }
        source.sendSuccess(() -> Component.literal("已标记取物区域（共 " + areas.size() + " 个）："), false);
        for (RemoteTakeAreaManager.TakeArea area : areas) {
            String line = " - " + area.describe();
            source.sendSuccess(() -> Component.literal(line), false);
        }
        return areas.size();
    }

    private static int executeAreaRemove(CommandSourceStack source, String name) {
        if (!requireOp(source)) return 0;
        var result = RemoteTakeAreaManager.removeArea(name);
        if (result.success()) {
            syncTakeAreasToAll(source.getServer());
            source.sendSuccess(() -> Component.literal(result.message()), true);
            return 1;
        }
        source.sendFailure(Component.literal(result.message()));
        return 0;
    }

    private static int executeAreaClear(CommandSourceStack source) {
        if (!requireOp(source)) return 0;
        int removed = RemoteTakeAreaManager.clearAreas();
        syncTakeAreasToAll(source.getServer());
        source.sendSuccess(() -> Component.literal("已清空全部取物区域（共移除 " + removed + " 个）"), true);
        return 1;
    }

    private static void checkOpStatusChanges(MinecraftServer server) {
        ServerLimitsConfig config = ServerLimitsConfig.get();
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            boolean current = hasRemoteTakePermission(player, config);
            Boolean previous = LAST_OP_STATUS.put(player.getUUID(), current);
            if (previous == null) {
                if (current) syncTakeAreasToPlayer(player, true);
            } else if (previous != current) {
                syncTakeAreasToPlayer(player, current);
            }
        }
    }

    public static void syncTakeAreasToAll(MinecraftServer server) {
        if (server == null) return;
        ServerLimitsConfig config = ServerLimitsConfig.get();
        RemoteTakeAreasPayload payload = RemoteTakeAreaManager.buildPayload(config);
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            boolean eligible = hasRemoteTakePermission(player, config);
            LAST_OP_STATUS.put(player.getUUID(), eligible);
            if (!ServerPlayNetworking.canSend(player, RemoteTakeAreasPayload.TYPE)) continue;
            if (eligible) {
                ServerPlayNetworking.send(player, payload);
            }
        }
    }

    private static void syncTakeAreasToPlayer(ServerPlayer player, boolean eligible) {
        if (!ServerPlayNetworking.canSend(player, RemoteTakeAreasPayload.TYPE)) return;
        if (eligible) {
            ServerPlayNetworking.send(player, RemoteTakeAreaManager.buildPayload(ServerLimitsConfig.get()));
        } else {
            ServerPlayNetworking.send(player, RemoteTakeAreasPayload.empty());
        }
    }

    private static boolean hasRemoteTakePermission(ServerPlayer player, ServerLimitsConfig config) {
        int required = Math.max(2, config.remoteTakePermissionLevel);
        return hasPermissionLevel(player, required);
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
