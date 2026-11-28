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
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import red.jackf.chesttracker.impl.network.NearbyContainersPayload;
import red.jackf.chesttracker.impl.network.RequestNearbyContainersPayload;
import red.jackf.chesttracker.impl.network.ServerLimitsPayload;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Server side entrypoint. Sends the search limits to clients and keeps subscribed clients up
 * to date with the contents of the containers around them.
 */
public class ChestTrackerServer implements ModInitializer {
    private static final Logger LOGGER = LogManager.getLogger("chesttracker/server");

    /** Last time an on-demand refresh was served, used to rate limit manual requests. */
    private static final Map<UUID, Long> LAST_SCAN = new HashMap<>();
    private static final long SCAN_COOLDOWN_MS = 500;

    @Override
    public void onInitialize() {
        // registered in the common initializer so both sides know the packet types
        PayloadTypeRegistry.playS2C().register(ServerLimitsPayload.TYPE, ServerLimitsPayload.STREAM_CODEC);
        PayloadTypeRegistry.playS2C().register(NearbyContainersPayload.TYPE, NearbyContainersPayload.STREAM_CODEC);
        PayloadTypeRegistry.playC2S().register(RequestNearbyContainersPayload.TYPE, RequestNearbyContainersPayload.STREAM_CODEC);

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
            long now = System.currentTimeMillis();
            Long last = LAST_SCAN.get(player.getUUID());
            if (last != null && now - last < SCAN_COOLDOWN_MS) return;
            LAST_SCAN.put(player.getUUID(), now);

            context.server().execute(() -> pushContents(player));
        });

        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> LAST_SCAN.remove(handler.player.getUUID()));

        // pick up config changes made before /reload
        ServerLifecycleEvents.END_DATA_PACK_RELOAD.register((server, resourceManager, success) -> {
            if (!success) return;
            ServerLimitsConfig.load();
            for (ServerPlayer player : server.getPlayerList().getPlayers()) sendLimits(player);
        });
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
