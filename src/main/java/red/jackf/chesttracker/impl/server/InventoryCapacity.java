package red.jackf.chesttracker.impl.server;

import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

/**
 * Shared real inventory capacity calculator used by both the server ({@link RemoteTakeHandler})
 * and the client UI ({@code TakeAmountScreen}) so maximum take amounts always match the item's
 * actual stack limit and full {@code DataComponents}.
 */
public final class InventoryCapacity {
    private InventoryCapacity() {
    }

    /**
     * Exact number of additional items matching {@code template} that can fit into {@code player}'s
     * main inventory (36 slots), respecting {@link ItemStack#getMaxStackSize()} (64 / 16 / 1) and
     * exact component equality ({@link ItemStack#isSameItemSameComponents}).
     */
    public static int freeSpaceFor(Player player, ItemStack template) {
        if (player == null || template == null || template.isEmpty()) return 0;
        int maxStack = Math.max(1, template.getMaxStackSize());
        Inventory inventory = player.getInventory();
        long space = 0;

        for (int i = 0; i < Inventory.INVENTORY_SIZE; i++) {
            ItemStack slot = inventory.getItem(i);
            if (slot.isEmpty()) {
                space += maxStack;
            } else if (maxStack > 1 && ItemStack.isSameItemSameComponents(slot, template)) {
                int remaining = maxStack - slot.getCount();
                if (remaining > 0) space += remaining;
            }
        }
        return (int) Math.min(space, Integer.MAX_VALUE);
    }
}
