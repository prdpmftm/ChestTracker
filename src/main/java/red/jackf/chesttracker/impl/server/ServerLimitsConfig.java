package red.jackf.chesttracker.impl.server;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.fabricmc.loader.api.FabricLoader;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Dedicated server side configuration, stored in {@code config/chesttracker-server.json}.
 *
 * <p>The value written here is pushed to every connecting client that has Chest Tracker
 * installed (see {@link ChestTrackerServer}); clients without the mod are unaffected.</p>
 */
public final class ServerLimitsConfig {
    private static final Logger LOGGER = LogManager.getLogger("chesttracker/server");
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final String FILE_NAME = "chesttracker-server.json";

    private static volatile ServerLimitsConfig current = new ServerLimitsConfig();

    public boolean enabled = true;
    /**
     * Fixed radius in chunks. 0 (default) = follow the server view-distance from server.properties,
     * so the limit moves with the server settings. Any positive value overrides the view distance.
     */
    public int maxRangeChunks = 0;
    /**
     * GUI item list range. Off by default: the full memory bank stays searchable, only the
     * in-world highlights are limited.
     */
    public boolean enforceItemListRange = false;
    /**
     * Search range, used for WhereIsIt highlights and in-world container names.
     * On by default: this is the actual "you can only see containers near you" rule.
     */
    public boolean enforceSearchRange = true;

    /** Allow clients to request the contents of the containers around them. */
    public boolean nearbyContainerSyncEnabled = true;
    /** 0 = every player, 2 = operators only, 4 = server owners only (vanilla permission levels). */
    public int nearbyContainerSyncPermissionLevel = 0;
    /** Minimum time between two scans for the same player, in milliseconds. */
    public int nearbyContainerScanCooldownMs = 500;
    /** Maximum number of nearby container scans running concurrently across all players (extras are queued). */
    public int nearbyContainerMaxConcurrentScans = 2;
    /** Number of chunks scanned per server tick for each running scan job. */
    public int nearbyContainerChunksPerTick = 4;
    /** Log every nearby-container sync batch summary at INFO level (DEBUG when false). */
    public boolean logNearbyContainerSync = false;

    /**
     * Experimental: allow clients to take an item from the closest container around them.
     * Off by default; only enable it where remote access is acceptable.
     */
    public boolean remoteTakeEnabled = true;
    /** Max distance in blocks for a remote take; 0 = follow the resolved search radius. */
    public int remoteTakeMaxRangeBlocks = 0;
    /** Minimum vanilla permission level for remote take (hard-locked to >= 2 / OP). */
    public int remoteTakePermissionLevel = 2;
    /** Minimum time between two remote takes by the same player, in milliseconds. */
    public int remoteTakeCooldownMs = 400;
    /** Global safety cap for a single remote-take request; real cap is also bounded by free inventory space. */
    public int remoteTakeMaxPerRequest = 2304;
    /** Log every remote-take transfer at INFO level (DEBUG when false). */
    public boolean logRemoteTake = false;
    /**
     * Block ids that are never used as a remote-take target. Hoppers are excluded by default;
     * add e.g. "minecraft:dropper" or "minecraft:blast_furnace" to restrict more blocks.
     * An empty list allows every container the server can see.
     */
    public java.util.List<String> remoteTakeBlockedBlocks = new java.util.ArrayList<>(java.util.List.of("minecraft:hopper"));

    /**
     * Per-block permission levels for remote take, e.g.
     * `{"minecraft:chest": 0, "minecraft:shulker_box": 2, "minecraft:ender_chest": 4}`.
     * Blocks not listed fall back to {@link #remoteTakePermissionLevel}. Values here can only make
     * a block stricter than the global level, never looser.
     */
    public java.util.Map<String, Integer> remoteTakeBlockPermissions = new java.util.HashMap<>();


    public static ServerLimitsConfig get() {
        return current;
    }

    public static Path path() {
        return FabricLoader.getInstance().getConfigDir().resolve(FILE_NAME);
    }

    /** Human readable radius for logs; does not require a server instance. */
    public String describeRadius() {
        if (!enabled) return "disabled";
        if (maxRangeChunks > 0) return maxRangeChunks + " chunks (fixed)";
        return "follow server view-distance";
    }

    public static void load() {
        Path path = path();
        if (!Files.exists(path)) {
            current = new ServerLimitsConfig();
            save();
            LOGGER.info("Created default server config at {} (radius: {})", path, current.describeRadius());
            return;
        }

        try {
            ServerLimitsConfig loaded = GSON.fromJson(Files.readString(path), ServerLimitsConfig.class);
            current = loaded != null ? loaded : new ServerLimitsConfig();
        } catch (Exception e) {
            LOGGER.error("Failed to read {}, using defaults", path, e);
            current = new ServerLimitsConfig();
        }
    }

    public static void save() {
        try {
            Path path = path();
            Files.createDirectories(path.getParent());
            Files.writeString(path, GSON.toJson(current));
        } catch (IOException e) {
            LOGGER.error("Failed to save server config", e);
        }
    }

    /**
     * Chunk radius to send to clients: the fixed override if set, otherwise the server view distance.
     * Returns 0 when limits are disabled.
     */
    public int resolveChunks(net.minecraft.server.MinecraftServer server) {
        if (!enabled) return 0;
        // clamp so a malformed config cannot overflow chunks * 16 when sent to the client
        if (maxRangeChunks > 0) return Math.min(maxRangeChunks, 512);
        int viewDistance = 10;
        try {
            viewDistance = server.getPlayerList().getViewDistance();
        } catch (Exception ignored) {
            // fall back to the vanilla default if the view distance is unavailable
        }
        return Math.max(3, viewDistance);
    }

    /** Convert the resolved chunk radius to blocks; 0 means "no limit". */
    public int maxRangeBlocks(net.minecraft.server.MinecraftServer server) {
        int chunks = resolveChunks(server);
        return chunks <= 0 ? 0 : chunks * 16;
    }
}
