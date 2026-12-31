package red.jackf.chesttracker.impl.server;

import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.HopperBlockEntity;
import net.minecraft.world.level.chunk.LevelChunk;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Server-side handler for {@code /chesttracker take <item> [count] [x y z] [slot]}.
 *
 * <p>Hard-locked to OP level 2+ and strictly restricted to containers inside server-wide marked
 * take areas ({@link RemoteTakeAreaManager}). Caps transfers by real inventory free space so excess
 * items always stay in their source containers without ever being dropped or lost.</p>
 */
public final class RemoteTakeHandler {
    private static final Logger LOGGER = LogManager.getLogger("chesttracker/server");
    private static final Map<UUID, Long> LAST_TAKE = new ConcurrentHashMap<>();

    private RemoteTakeHandler() {
    }

    public static int handleCommand(
            CommandSourceStack source,
            ItemStack wanted,
            int requestedCount,
            @Nullable BlockPos hintedPos,
            int hintedSlot
    ) {
        if (!(source.getEntity() instanceof ServerPlayer player)) {
            source.sendFailure(Component.literal("该指令只能由玩家执行"));
            return 0;
        }
        if (wanted == null || wanted.isEmpty() || requestedCount <= 0) {
            source.sendFailure(Component.literal("无效的物品或数量"));
            return 0;
        }

        ServerLimitsConfig config = ServerLimitsConfig.get();
        if (!config.remoteTakeEnabled) {
            source.sendFailure(Component.literal("服务端未开启远程拿取功能"));
            return 0;
        }

        // Hard lock: non-OP players (level < 2) can never remotely take items.
        int requiredLevel = Math.max(2, config.remoteTakePermissionLevel);
        if (!ChestTrackerServer.hasPermissionLevel(player, requiredLevel)) {
            source.sendFailure(Component.literal("无权限：仅 OP（等级 >= " + requiredLevel + "）可使用远程拿取"));
            return 0;
        }

        if (RemoteTakeAreaManager.isEmpty()) {
            source.sendFailure(Component.literal("尚未标记任何可取物区域，请先使用 /chesttracker area pos1 / pos2 / add 或 point 标记区域"));
            return 0;
        }

        long now = System.currentTimeMillis();
        long cooldown = Math.max(100, config.remoteTakeCooldownMs);
        Long last = LAST_TAKE.get(player.getUUID());
        if (last != null && now - last < cooldown) {
            source.sendFailure(Component.literal("操作过快，请稍后再试"));
            return 0;
        }

        MinecraftServer server = player.level().getServer();
        if (server == null) return 0;

        int range = config.remoteTakeMaxRangeBlocks > 0 ? config.remoteTakeMaxRangeBlocks : 6 * 16;

        // If a target coordinate was provided, it MUST lie inside a marked take area (never fall back outside).
        if (hintedPos != null && !RemoteTakeAreaManager.contains(player.level().dimension(), hintedPos)) {
            source.sendFailure(Component.literal("目标坐标不在已标记的取物区域内，拒绝拿取"));
            return 0;
        }

        // Resolve exact template stack. When hintedSlot >= 0 is passed by the UI for complex-component
        // items (e.g. filled shulker boxes), read the exact server-side DataComponents from that slot
        // instead of transmitting long SNBT over command chat.
        ItemStack template = wanted.copyWithCount(1);
        Container hintedContainer = null;
        if (hintedPos != null) {
            hintedContainer = resolveContainerForInspection(player, hintedPos, range, config);
            if (hintedSlot >= 0) {
                if (hintedContainer == null || hintedSlot >= hintedContainer.getContainerSize()) {
                    source.sendFailure(Component.literal("目标容器不可用或已超出范围"));
                    return 0;
                }
                ItemStack slotStack = hintedContainer.getItem(hintedSlot);
                if (slotStack == null || slotStack.isEmpty() || slotStack.getItem() != wanted.getItem()) {
                    source.sendFailure(Component.literal("目标槽位物品已变动，请刷新后重试"));
                    return 0;
                }
                template = slotStack.copyWithCount(1);
            }
        }

        // Real inventory capacity check (64 / 16 / 1 + exact DataComponents match).
        int freeSpace = InventoryCapacity.freeSpaceFor(player, template);
        if (freeSpace <= 0) {
            source.sendFailure(Component.literal("背包已满，无法装入更多该物品"));
            return 0;
        }

        int safetyCap = config.remoteTakeMaxPerRequest > 0 ? config.remoteTakeMaxPerRequest : Integer.MAX_VALUE;
        int targetCount = Math.min(requestedCount, Math.min(freeSpace, safetyCap));
        if (targetCount <= 0) {
            source.sendFailure(Component.literal("背包剩余空间不足"));
            return 0;
        }

        LAST_TAKE.put(player.getUUID(), now);

        TakeOutcome outcome = takeAcrossMarkedAreas(player, hintedPos, hintedContainer, hintedSlot, template, range, config, targetCount);
        if (!outcome.foundAny()) {
            source.sendFailure(Component.literal("已标记取物区域范围内未找到匹配物品"));
            return 0;
        }

        int moved = outcome.moved();
        if (moved <= 0) {
            source.sendFailure(Component.literal("背包已满，未取出物品"));
            return 0;
        }

        if (config.logRemoteTake) {
            LOGGER.info("Remote take: {} moved {}x {} (range {})", player.getName().getString(),
                    moved, template.getHoverName().getString(), range);
        } else {
            LOGGER.debug("Remote take: {} moved {}x {} (range {})", player.getName().getString(),
                    moved, template.getHoverName().getString(), range);
        }

        int finalMoved = moved;
        Component itemName = template.getHoverName();
        source.sendSuccess(() -> Component.literal("已从标记区域取出 " + finalMoved + " 个 ").append(itemName), false);
        return finalMoved;
    }

    public static void forget(UUID player) {
        LAST_TAKE.remove(player);
    }

    private record TakeOutcome(boolean foundAny, int moved) {}
    private record Candidate(BlockPos pos, Container container, double distSq) {}

    /**
     * Take up to {@code targetCount} strictly exact-component matching items, starting from
     * {@code hintedPos} (if valid and inside a marked area) and topping up from the closest
     * remaining valid containers inside marked areas within {@code range}.
     */
    private static TakeOutcome takeAcrossMarkedAreas(
            ServerPlayer player,
            @Nullable BlockPos hintedPos,
            @Nullable Container hintedContainer,
            int hintedSlot,
            ItemStack template,
            int range,
            ServerLimitsConfig config,
            int targetCount
    ) {
        int remaining = targetCount;
        int totalMoved = 0;
        boolean foundAny = false;
        Set<BlockPos> visited = new HashSet<>();

        if (hintedPos != null && hintedContainer != null && containsExact(hintedContainer, template)) {
            foundAny = true;
            visited.add(hintedPos);
            int moved = moveOut(player, hintedContainer, template, hintedSlot, remaining);
            totalMoved += moved;
            remaining -= moved;
        }

        if (remaining > 0) {
            List<Candidate> others = findMatchingMarkedContainers(player, template, range, config, visited);
            for (Candidate candidate : others) {
                if (remaining <= 0) break;
                foundAny = true;
                int moved = moveOut(player, candidate.container(), template, -1, remaining);
                totalMoved += moved;
                remaining -= moved;
            }
        }

        return new TakeOutcome(foundAny, totalMoved);
    }

    private static @Nullable Container resolveContainerForInspection(
            ServerPlayer player,
            BlockPos pos,
            int range,
            ServerLimitsConfig config
    ) {
        if (!RemoteTakeAreaManager.contains(player.level().dimension(), pos)) return null;
        double rangeSq = (double) range * range;
        if (pos.distSqr(player.blockPosition()) > rangeSq) return null;
        int cx = pos.getX() >> 4;
        int cz = pos.getZ() >> 4;
        if (!player.level().hasChunk(cx, cz)) return null;
        LevelChunk chunk = player.level().getChunkSource().getChunkNow(cx, cz);
        if (chunk == null) return null;
        BlockEntity blockEntity = chunk.getBlockEntities().get(pos);
        if (blockEntity == null) return null;
        return validateContainer(player, blockEntity, config);
    }

    /** All valid loaded containers inside marked take areas within {@code range} holding exact matches, sorted closest-first. */
    private static List<Candidate> findMatchingMarkedContainers(
            ServerPlayer player,
            ItemStack template,
            int range,
            ServerLimitsConfig config,
            Set<BlockPos> exclude
    ) {
        ServerLevel level = player.level();
        BlockPos center = player.blockPosition();
        double rangeSq = (double) range * range;
        int chunkRadius = (range >> 4) + 1;
        int centerChunkX = center.getX() >> 4;
        int centerChunkZ = center.getZ() >> 4;

        List<Candidate> candidates = new ArrayList<>();

        for (int dx = -chunkRadius; dx <= chunkRadius; dx++) {
            for (int dz = -chunkRadius; dz <= chunkRadius; dz++) {
                int cx = centerChunkX + dx;
                int cz = centerChunkZ + dz;
                if (!level.hasChunk(cx, cz)) continue;
                LevelChunk chunk = level.getChunkSource().getChunkNow(cx, cz);
                if (chunk == null) continue;
                for (BlockEntity blockEntity : chunk.getBlockEntities().values()) {
                    BlockPos pos = blockEntity.getBlockPos();
                    if (exclude.contains(pos)) continue;
                    // Strict area isolation: never touch containers outside marked take areas.
                    if (!RemoteTakeAreaManager.contains(level.dimension(), pos)) continue;
                    double dist = pos.distSqr(center);
                    if (dist > rangeSq) continue;
                    Container container = validateContainer(player, blockEntity, config);
                    if (container == null || !containsExact(container, template)) continue;
                    candidates.add(new Candidate(pos, container, dist));
                }
            }
        }
        candidates.sort(Comparator.comparingDouble(Candidate::distSq));
        return candidates;
    }

    private static @Nullable Container validateContainer(ServerPlayer player, BlockEntity blockEntity, ServerLimitsConfig config) {
        // hoppers are never a valid remote-take target, and neither is anything in remoteTakeBlockedBlocks
        if (blockEntity instanceof HopperBlockEntity) return null;
        String blockId = blockId(blockEntity);
        if (isBlocked(config, blockId)) return null;
        if (!passesPerBlockPermission(player, config, blockId)) return null;
        if (!(blockEntity instanceof Container container)) return null;
        if (!container.stillValid(player)) return null;
        return container;
    }

    private static String blockId(BlockEntity blockEntity) {
        return net.minecraft.core.registries.BuiltInRegistries.BLOCK
                .getKey(blockEntity.getBlockState().getBlock()).toString();
    }

    private static boolean isBlocked(ServerLimitsConfig config, String blockId) {
        return config.remoteTakeBlockedBlocks != null && config.remoteTakeBlockedBlocks.contains(blockId);
    }

    /** Per-block levels only ever make a container stricter than the global default. */
    private static boolean passesPerBlockPermission(ServerPlayer player, ServerLimitsConfig config, String blockId) {
        if (config.remoteTakeBlockPermissions == null) return true;
        Integer required = config.remoteTakeBlockPermissions.get(blockId);
        if (required == null || required <= 0) return true;
        return ChestTrackerServer.hasPermissionLevel(player, required);
    }

    private static boolean containsExact(Container container, ItemStack template) {
        for (int i = 0; i < container.getContainerSize(); i++) {
            ItemStack stack = container.getItem(i);
            if (stack != null && !stack.isEmpty() && ItemStack.isSameItemSameComponents(stack, template)) return true;
        }
        return false;
    }

    /**
     * Move up to {@code maxToMove} exact-matching items out of {@code container} into the player's
     * inventory, strictly bounded by real inventory free space so excess items stay in the container
     * (never dropped on the ground and never lost).
     */
    private static int moveOut(
            ServerPlayer player,
            Container container,
            ItemStack template,
            int preferredSlot,
            int maxToMove
    ) {
        int moved = 0;
        int size = container.getContainerSize();

        if (preferredSlot >= 0 && preferredSlot < size && moved < maxToMove) {
            moved += moveFromSlot(player, container, preferredSlot, template, maxToMove - moved);
        }

        for (int i = 0; i < size && moved < maxToMove; i++) {
            if (i == preferredSlot) continue;
            if (!container.stillValid(player)) break;
            int taken = moveFromSlot(player, container, i, template, maxToMove - moved);
            moved += taken;
            if (InventoryCapacity.freeSpaceFor(player, template) <= 0) break;
        }

        if (moved > 0) player.containerMenu.broadcastChanges();
        return moved;
    }

    private static int moveFromSlot(
            ServerPlayer player,
            Container container,
            int slotIndex,
            ItemStack template,
            int remainingNeeded
    ) {
        if (!container.stillValid(player) || remainingNeeded <= 0) return 0;
        ItemStack slot = container.getItem(slotIndex);
        if (slot == null || slot.isEmpty()) return 0;
        if (!ItemStack.isSameItemSameComponents(slot, template)) return 0;

        int canFit = InventoryCapacity.freeSpaceFor(player, slot);
        int take = Math.min(Math.min(slot.getCount(), remainingNeeded), canFit);
        if (take <= 0) return 0;

        // Add to player inventory first and only remove what actually fit; excess stays in container.
        ItemStack remainder = slot.copyWithCount(take);
        player.getInventory().add(remainder);
        int actuallyAdded = take - remainder.getCount();
        if (actuallyAdded > 0) {
            container.removeItem(slotIndex, actuallyAdded);
            container.setChanged();
        }
        return actuallyAdded;
    }
}
