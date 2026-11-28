package red.jackf.chesttracker.impl.server;

import red.jackf.chesttracker.impl.network.ServerLimitsPayload;

/**
 * Client side store for the limits pushed by the server. Cleared on disconnect, so single player
 * and servers without Chest Tracker behave exactly as before.
 */
public final class ClientServerLimits {
    private static volatile ServerLimitsPayload current = null;

    private ClientServerLimits() {
    }

    public static void apply(ServerLimitsPayload payload) {
        int blocks = payload.maxRangeBlocks();
        // clamp so a broken/hostile server cannot make ranges negative or absurdly large
        if (blocks <= 0) {
            current = null;
            return;
        }
        int clamped = Math.max(4, Math.min(1024, blocks));
        current = clamped == blocks ? payload
                : new ServerLimitsPayload(clamped, payload.enforceItemListRange(), payload.enforceSearchRange());
    }

    public static void clear() {
        current = null;
    }

    public static ServerLimitsPayload current() {
        return current;
    }

    public static boolean hasLimit() {
        return current != null;
    }

    /**
     * Clamp a user chosen item list range to the server limit, if one was sent.
     */
    public static int capItemListRange(int requested) {
        ServerLimitsPayload limits = current;
        if (limits == null || !limits.enforceItemListRange()) return requested;
        return Math.min(requested, limits.maxRangeBlocks());
    }

    /**
     * Clamp a user chosen search range (used for in-world highlighting too) to the server limit.
     */
    public static int capSearchRange(int requested) {
        ServerLimitsPayload limits = current;
        if (limits == null || !limits.enforceSearchRange()) return requested;
        return Math.min(requested, limits.maxRangeBlocks());
    }
}
