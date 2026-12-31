package red.jackf.chesttracker.impl.server;

import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.ItemStack;

import java.util.Optional;

/**
 * Client-side dispatcher for remote take. Instead of sending a custom C2S packet, it dispatches
 * the vanilla server command {@code /chesttracker take <item> [count] [x y z] [slot]} so the
 * command length always stays short and safe (never serializing long SNBT for shulker boxes).
 */
public final class RemoteTake {
    private static final long MIN_INTERVAL_MS = 200L;
    private static final int MAX_SAFE_COMMAND_LENGTH = 240;
    private static long lastRequest;

    private RemoteTake() {
    }

    /** Send a {@code /chesttracker take ...} command for the requested item stack and count. */
    public static void request(ItemStack stack) {
        if (stack == null || stack.isEmpty()) return;
        Minecraft mc = Minecraft.getInstance();
        var connection = mc.getConnection();
        if (connection == null || mc.player == null) return;

        long now = System.currentTimeMillis();
        if (now - lastRequest < MIN_INTERVAL_MS) return;
        lastRequest = now;

        int count = Math.max(1, stack.getCount());
        String itemId = BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
        boolean hasComponents = !stack.getComponentsPatch().isEmpty();
        Optional<ClientTakeAreas.TakeTarget> target = ClientTakeAreas.findTakeTarget(stack);

        String command;
        if (target.isPresent()) {
            BlockPos pos = target.get().pos();
            int slot = target.get().sampleSlot();
            if (hasComponents && slot >= 0) {
                // Pass container coordinate + slot index instead of SNBT so filled shulker boxes
                // or complex NBT items never approach Minecraft's 256-character command limit.
                command = String.format("chesttracker take %s %d %d %d %d %d",
                        itemId, count, pos.getX(), pos.getY(), pos.getZ(), slot);
            } else {
                command = String.format("chesttracker take %s %d %d %d %d",
                        itemId, count, pos.getX(), pos.getY(), pos.getZ());
            }
        } else {
            command = String.format("chesttracker take %s %d", itemId, count);
        }

        if (command.length() > MAX_SAFE_COMMAND_LENGTH) {
            command = String.format("chesttracker take %s %d", itemId, count);
        }

        connection.sendCommand(command);
        NearbyContainers.schedulePostTakeRefresh();
    }
}
