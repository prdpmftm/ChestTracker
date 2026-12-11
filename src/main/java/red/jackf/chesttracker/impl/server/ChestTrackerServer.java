package red.jackf.chesttracker.impl.server;

import net.fabricmc.api.EnvType;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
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
    private static final long SCAN_COOLDOWN_MS = 500;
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
            int chunks = config.resolveChunks(server);
            if (chunks <= 0) {
                LOGGER.info("Chest Tracker limits disabled; clients keep their own ranges");
            } else {
                LOGGER.info("Chest Tracker limits: {} blocks ({} chunks) - itemList={}, search/highlights={}",
                        chunks * 16, chunks, config.enforceItemListRange, config.enforceSearchRange);
            }
        });

        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> sendLimits(handler.player));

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
            LAST_SCAN.remove(handler.player.getUUID());
            RemoteTakeHandler.forget(handler.player.getUUID());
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

        int chunks = ServerLimitsConfig.get().resolveChunks(server);
        if (chunks <= 0) chunks = 4;

        ServerPlayNetworking.send(player, NearbyContainerScanner.scan(player, chunks * 16));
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
        int chunks = config.resolveChunks(server);
        if (chunks <= 0) return;
        if (!ServerPlayNetworking.canSend(player, ServerLimitsPayload.TYPE)) return;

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
