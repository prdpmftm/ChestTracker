package red.jackf.chesttracker.impl.compat.mods;

import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.world.item.ItemStack;
import red.jackf.chesttracker.api.providers.ProviderUtils;
import red.jackf.chesttracker.impl.memory.MemoryBankAccessImpl;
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

            // 2. containers synced from the server (never opened), avoids the slow server side scan
            NearbyContainers.requestNow();
            for (var entry : NearbyContainers.entries().entrySet()) {
                for (ItemStack stack : entry.getValue()) {
                    if (SearchRequest.check(stack, request)) {
                        results.add(SearchResult.builder(entry.getKey()).item(stack).build());
                        break;
                    }
                }
            }

            if (results.isEmpty()) return false; // fall back to WhereIsIt's own server search
            resultConsumer.accept(results);
            return true;
        });
    }
}
