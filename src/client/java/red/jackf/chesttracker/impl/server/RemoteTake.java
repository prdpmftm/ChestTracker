package red.jackf.chesttracker.impl.server;

import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.ItemStack;
import red.jackf.chesttracker.impl.network.RemoteTakePayload;

import java.util.Optional;

/**
 * Client side of the experimental remote-take feature. Only sends the intent and an optional
 * target position hint; the server decides whether the request is allowed and validates the container.
 */
public final class RemoteTake {
    /** Matches the default server cap (a full player inventory: 36 slots * 64). */
    public static final int MAX_PER_REQUEST = 2304;
    private static final long MIN_INTERVAL_MS = 200;
    private static long lastRequest;

    private RemoteTake() {
    }

    /** Sends a request for {@code stack.getCount()} items (clamped to {@link #MAX_PER_REQUEST}). */
    public static void request(ItemStack stack) {
        request(stack, NearbyContainers.findClosestContainer(stack));
    }

    /** Sends a request with an explicit optional target container hint. */
    public static void request(ItemStack stack, Optional<BlockPos> targetPos) {
        if (stack == null || stack.isEmpty()) return;
        if (!ClientPlayNetworking.canSend(RemoteTakePayload.TYPE)) return;
        int count = Math.max(1, Math.min(stack.getCount(), MAX_PER_REQUEST));
        long now = System.currentTimeMillis();
        if (now - lastRequest < MIN_INTERVAL_MS) return;
        lastRequest = now;
        ClientPlayNetworking.send(new RemoteTakePayload(stack.copyWithCount(count), targetPos));
    }
}
