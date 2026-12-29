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
import red.jackf.chesttracker.api.providers.ProviderUtils;
import red.jackf.chesttracker.impl.memory.MemoryBankAccessImpl;
import red.jackf.chesttracker.impl.network.RequestNearbyContainersPayload;
import red.jackf.chesttracker.impl.server.NearbyContainers;
import red.jackf.whereisit.api.SearchRequest;
import red.jackf.whereisit.api.SearchResult;
import red.jackf.whereisit.client.api.WhereIsItClientPlugin;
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

            // 2. containers synced from the server (never opened), prefer cached data to avoid rescanning
            NearbyContainers.requestIfEmpty();
            for (var entry : NearbyContainers.entries().entrySet()) {
                for (ItemStack stack : entry.getValue()) {
                    if (SearchRequest.check(stack, request)) {
                        results.add(SearchResult.builder(entry.getKey()).item(stack).build());
                        break;
                    }
                }
            }

            // never expose hoppers or chest minecarts through search either
            results.removeIf(result -> isHidden(result.pos()));

            // If we have no data at all and the server cannot sync (singleplayer / server without
            // the mod), let WhereIsIt run its own search instead of returning an empty result.
            boolean serverCanSync = ClientPlayNetworking.canSend(RequestNearbyContainersPayload.TYPE);
            if (results.isEmpty() && NearbyContainers.entries().isEmpty() && !serverCanSync) return false;

            // otherwise handle it locally: WhereIsIt's fallback is a server side brute force scan
            // that would reveal hoppers / minecarts again, and is expensive
            resultConsumer.accept(results);
            return true;
        });
    }

    /** Chest minecarts and hopper minecarts are never exposed by search. */
    private static boolean isHidden(BlockPos pos) {
        Level level = Minecraft.getInstance().level;
        if (level == null) return false;
        return !level.getEntitiesOfClass(AbstractMinecartContainer.class, new AABB(pos).inflate(0.5)).isEmpty();
    }
}
