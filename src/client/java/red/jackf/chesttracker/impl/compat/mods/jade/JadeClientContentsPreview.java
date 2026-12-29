package red.jackf.chesttracker.impl.compat.mods.jade;

import net.minecraft.client.gui.layouts.LayoutElement;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.AbstractFurnaceBlock;
import red.jackf.chesttracker.api.memory.Memory;
import red.jackf.chesttracker.api.memory.MemoryBankAccess;
import red.jackf.chesttracker.impl.ChestTracker;
import red.jackf.chesttracker.impl.server.NearbyContainers;
import red.jackf.chesttracker.impl.util.ItemStacks;
import snownee.jade.api.BlockAccessor;
import snownee.jade.api.IBlockComponentProvider;
import snownee.jade.api.ITooltip;
import snownee.jade.api.JadeIds;
import snownee.jade.api.config.IPluginConfig;
import snownee.jade.api.theme.IThemeHelper;
import snownee.jade.api.ui.JadeUI;
import snownee.jade.api.ui.ScreenDirection;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

public class JadeClientContentsPreview implements IBlockComponentProvider {
    public static final JadeClientContentsPreview INSTANCE = new JadeClientContentsPreview();
    private JadeClientContentsPreview() {}

    public static final Identifier ID = ChestTracker.id("memory_preview");

    private static void possiblyAddItems(ITooltip tooltip, BlockAccessor accessor, IPluginConfig config, List<ItemStack> memoryItems) {
        if (config.get(JadeIds.UNIVERSAL_ITEM_STORAGE) &&
                (accessor.getServerData().contains("JadeItemStorage") // < 15.8.0
                        || accessor.getServerData().contains(JadeIds.UNIVERSAL_ITEM_STORAGE.toString()))) // >= 15.8.0
            return;

        if (config.get(JadeIds.MC_FURNACE)
                && accessor.getBlock() instanceof AbstractFurnaceBlock &&
                (accessor.getServerData().contains("furnace") // < 15.7.0
                        || accessor.getServerData().contains(JadeIds.MC_FURNACE.toString()))) // >=15.7.0
            return;

        var stacks = ItemStacks.flattenStacks(memoryItems, true);

        int configuredMax = config.getInt(accessor.showDetails() ? JadeIds.UNIVERSAL_ITEM_STORAGE_DETAILED_AMOUNT : JadeIds.UNIVERSAL_ITEM_STORAGE_NORMAL_AMOUNT);
        // show every item type in the container, not just the Jade configured amount
        int max = Math.max(configuredMax, stacks.size());
        int perLine = config.getInt(JadeIds.UNIVERSAL_ITEM_STORAGE_ITEMS_PER_LINE);

        List<List<LayoutElement>> lines = new ArrayList<>();
        List<LayoutElement> currentLine = new ArrayList<>(perLine);

        for (int i = 0; i < max && i < stacks.size(); i++) {
            ItemStack item = stacks.get(i);
            currentLine.add(JadeUI.item(item));
            if (currentLine.size() == perLine) {
                lines.add(currentLine);
                currentLine = new ArrayList<>(perLine);
            }
        }

        if (!currentLine.isEmpty()) lines.add(currentLine);

        for (List<LayoutElement> line : lines) {
            tooltip.add(line);
            tooltip.setLineMargin(-1, ScreenDirection.DOWN, -1);
        }
    }

    @Override
    public void appendTooltip(ITooltip tooltip, BlockAccessor accessor, IPluginConfig config) {
        var bank = MemoryBankAccess.INSTANCE.getLoaded();
        boolean shown = false;

        if (bank.isPresent()) {
            Optional<Memory> memory = bank.get().getMemory(accessor.getLevel(), accessor.getPosition());
            if (memory.isPresent()) {
                possiblyAddItems(tooltip, accessor, config, memory.get().items());

                Component name = memory.get().renderName();
                if (name != null) {
                    tooltip.replace(JadeIds.CORE_OBJECT_NAME, IThemeHelper.get().title(name));
                }
                tooltip.add(Component.translatable("chesttracker.jade.recorded").withStyle(ChatFormatting.DARK_GREEN));
                shown = true;
            }
        }

        // not opened yet: prefer the cached nearby container contents without triggering periodic rescans
        if (!shown) {
            var synced = NearbyContainers.get(accessor.getPosition());
            if (synced.isPresent()) {
                possiblyAddItems(tooltip, accessor, config, synced.get());
                tooltip.add(Component.translatable("chesttracker.jade.nearby").withStyle(ChatFormatting.GRAY));
            } else if (accessor.getLevel().getBlockEntity(accessor.getPosition()) instanceof net.minecraft.world.Container) {
                NearbyContainers.requestIfEmpty();
            }
        }
    }

    @Override
    public Identifier getUid() {
        return ID;
    }
}
