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
import red.jackf.chesttracker.impl.config.ChestTrackerConfig;
import red.jackf.chesttracker.impl.memory.MemoryBankAccessImpl;
import red.jackf.chesttracker.impl.network.RequestNearbyContainersPayload;
import red.jackf.chesttracker.impl.server.NearbyContainers;
import red.jackf.whereisit.api.SearchRequest;
import red.jackf.whereisit.api.SearchResult;
import red.jackf.whereisit.client.api.WhereIsItClientPlugin;
import red.jackf.whereisit.client.api.events.SearchInvoker;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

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

            // deduplicate by block position so a container present in both caches is highlighted once
            List<SearchResult> output = results;
            if (output.size() > 1) {
                Map<BlockPos, SearchResult> deduped = new LinkedHashMap<>(output.size());
                for (SearchResult result : output) {
                    deduped.putIfAbsent(result.pos(), result);
                }
                output = new ArrayList<>(deduped.values());
            }

            // If we have no data at all and the server cannot sync (singleplayer / server without
            // the mod), let WhereIsIt run its own search instead of returning an empty result.
            boolean serverCanSync = ClientPlayNetworking.canSend(RequestNearbyContainersPayload.TYPE);
            if (output.isEmpty() && NearbyContainers.entries().isEmpty() && !serverCanSync) return false;

            // cap rendered highlights closest-first to protect FPS in dense storage halls
            int maxHighlights = ChestTrackerConfig.INSTANCE.instance().rendering.maxHighlights;
            var player = Minecraft.getInstance().player;
            if (maxHighlights > 0 && output.size() > maxHighlights && player != null) {
                var origin = player.position();
                output.sort(Comparator.comparingDouble(r -> r.pos().distToCenterSqr(origin)));
                output = new ArrayList<>(output.subList(0, maxHighlights));
            }

            // otherwise handle it locally: WhereIsIt's fallback is a server side brute force scan
            // that would reveal hoppers / minecarts again, and is expensive
            resultConsumer.accept(output);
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
