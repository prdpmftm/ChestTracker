package red.jackf.chesttracker.impl.server;

import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.world.item.ItemStack;
import red.jackf.chesttracker.impl.network.RemoteTakePayload;

/**
 * Client side of the experimental remote-take feature. Only sends the intent; the server decides
 * whether the request is allowed and which container is used.
 */
public final class RemoteTake {
    private static final long MIN_INTERVAL_MS = 200;
    private static long lastRequest;

    private RemoteTake() {
    }

    /** Sends a request for {@code stack.getCount()} items (clamped to one stack). */
    public static void request(ItemStack stack) {
        if (stack == null || stack.isEmpty()) return;
        if (!ClientPlayNetworking.canSend(RemoteTakePayload.TYPE)) return;
        int count = Math.max(1, Math.min(stack.getCount(), 65536));
        long now = System.currentTimeMillis();
        if (now - lastRequest < MIN_INTERVAL_MS) return;
        lastRequest = now;
        ClientPlayNetworking.send(new RemoteTakePayload(stack.copyWithCount(count)));
    }
}
