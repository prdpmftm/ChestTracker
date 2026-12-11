package red.jackf.chesttracker.impl.compat.mods;

import net.fabricmc.api.EnvType;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.api.Environment;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.vehicle.minecart.AbstractMinecartContainer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import red.jackf.chesttracker.api.providers.ProviderUtils;
import red.jackf.chesttracker.impl.memory.MemoryBankAccessImpl;
import red.jackf.chesttracker.impl.network.RequestNearbyContainersPayload;
import red.jackf.chesttracker.impl.server.ClientServerLimits;
import red.jackf.chesttracker.impl.server.NearbyContainers;
import red.jackf.whereisit.api.SearchRequest;
import red.jackf.whereisit.api.SearchResult;
import red.jackf.whereisit.client.api.WhereIsItClientPlugin;
import org.jetbrains.annotations.Nullable;
import red.jackf.whereisit.client.api.events.SearchInvoker;

import java.util.ArrayList;
import java.util.List;

@Environment(EnvType.CLIENT)
public class ChestTrackerWhereIsItPlugin implements WhereIsItClientPlugin {
    @Override
    public void load() {
        SearchInvoker.EVENT.register((request, resultConsumer) -> {
            List<SearchResult> results = new ArrayList<>();

            // 1. everything Chest Tracker remembers from containers you opened
            ProviderUtils.getPlayersCurrentKey().ifPresent(key -> MemoryBankAccessImpl.INSTANCE.getLoadedInternal()
                    .ifPresent(bank -> results.addAll(bank.doSearch(key, request))));

            // 2. containers synced from the server (never opened), avoids the slow server side scan
            NearbyContainers.requestIfNeeded();
            // the server sends everything inside its own limit, which may be larger than the
            // player's configured search range; honour the smaller of the two here
            var loadedBank = MemoryBankAccessImpl.INSTANCE.getLoadedInternal().orElse(null);
            int searchRange = loadedBank == null ? Integer.MAX_VALUE
                    : ClientServerLimits.capSearchRange(loadedBank.getMetadata().getSearchSettings().searchRange);
            double rangeSq = searchRange >= Integer.MAX_VALUE / 2
                    ? Double.MAX_VALUE
                    : (double) searchRange * searchRange;
            Vec3 origin = Minecraft.getInstance().player == null ? null : Minecraft.getInstance().player.position();
            for (var entry : NearbyContainers.entries().entrySet()) {
                if (origin != null && entry.getKey().distToCenterSqr(origin) > rangeSq) continue;
                for (ItemStack stack : entry.getValue()) {
                    if (SearchRequest.check(stack, request)) {
                        results.add(SearchResult.builder(entry.getKey()).item(stack).build());
                        break;
                    }
                }
            }

            // never expose hoppers or chest minecarts through search either: query the minecarts
            // once for the whole result area instead of once per result
            List<AbstractMinecartContainer> minecarts = minecartsNear(Minecraft.getInstance().level, results);
            results.removeIf(result -> isHidden(result.pos(), minecarts));

            // If we have no data at all and the server cannot sync (singleplayer / server without
            // the mod), let WhereIsIt run its own search instead of returning an empty result.
            boolean serverCanSync = ClientPlayNetworking.canSend(RequestNearbyContainersPayload.TYPE);
            if (results.isEmpty() && NearbyContainers.entries().isEmpty()) {
                // no local data and nothing synced yet
                if (!serverCanSync) return false; // let WhereIsIt run its own search
                // warm the cache so the next search (JEI/Jade keep the screen open) has data
                NearbyContainers.requestNow();
            }

            // otherwise handle it locally: WhereIsIt's fallback is a server side brute force scan
            // that would reveal hoppers / minecarts again, and is expensive
            resultConsumer.accept(results);
            return true;
        });
    }

    /** Every container minecart inside the area covered by the current results. */
    private static List<AbstractMinecartContainer> minecartsNear(@Nullable Level level, List<SearchResult> results) {
        if (level == null || results.isEmpty()) return List.of();
        AABB bounds = null;
        for (SearchResult result : results) {
            AABB box = new AABB(result.pos());
            bounds = bounds == null ? box : bounds.minmax(box);
        }
        return level.getEntitiesOfClass(AbstractMinecartContainer.class, bounds.inflate(1.0));
    }

    /** Chest minecarts and hopper minecarts are never exposed by search. */
    private static boolean isHidden(BlockPos pos, List<AbstractMinecartContainer> minecarts) {
        Vec3 center = Vec3.atCenterOf(pos);
        for (AbstractMinecartContainer cart : minecarts) {
            if (cart.getBoundingBox().inflate(0.5).contains(center)) return true;
        }
        return false;
    }
}
