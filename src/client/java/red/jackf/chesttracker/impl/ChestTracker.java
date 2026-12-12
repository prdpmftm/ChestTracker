package red.jackf.chesttracker.impl;

import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenKeyboardEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.resource.v1.ResourceLoader;
import net.fabricmc.fabric.api.resource.v1.pack.PackActivationType;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.entrypoint.EntrypointContainer;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import red.jackf.whereisit.api.SearchRequest;
import red.jackf.whereisit.api.criteria.builtin.AnyOfCriterion;
import red.jackf.whereisit.client.api.events.SearchInvoker;
import red.jackf.whereisit.client.api.events.SearchRequestPopulator;
import java.util.List;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.jetbrains.annotations.Nullable;
import red.jackf.chesttracker.api.ChestTrackerPlugin;
import red.jackf.chesttracker.api.gui.ScreenBlacklist;
import red.jackf.chesttracker.impl.config.ChestTrackerConfig;
import red.jackf.chesttracker.impl.gui.DeveloperOverlay;
import red.jackf.chesttracker.impl.gui.invbutton.ButtonPositionMap;
import red.jackf.chesttracker.impl.gui.invbutton.CTButtonScreenDuck;
import red.jackf.chesttracker.impl.gui.invbutton.InventoryButtonFeature;
import red.jackf.chesttracker.impl.gui.screen.ChestTrackerScreen;
import red.jackf.chesttracker.impl.gui.util.CTTitleOverrideDuck;
import red.jackf.chesttracker.impl.gui.util.ImagePixelReader;
import red.jackf.chesttracker.impl.memory.MemoryBankAccessImpl;
import red.jackf.chesttracker.impl.memory.MemoryIntegrity;
import red.jackf.chesttracker.impl.memory.MemoryKeyImpl;
import red.jackf.chesttracker.impl.memory.key.OverrideInfo;
import red.jackf.chesttracker.impl.network.NearbyContainersPayload;
import red.jackf.chesttracker.impl.network.RemoteTakeResultPayload;
import red.jackf.chesttracker.impl.network.ServerLimitsPayload;
import red.jackf.chesttracker.impl.providers.InteractionTrackerImpl;
import red.jackf.chesttracker.impl.providers.ProviderHandler;
import red.jackf.chesttracker.impl.providers.ScreenCloseContextImpl;
import red.jackf.chesttracker.impl.server.ClientServerLimits;
import red.jackf.chesttracker.impl.server.NearbyContainers;
import red.jackf.chesttracker.impl.providers.ScreenOpenContextImpl;
import red.jackf.chesttracker.impl.storage.ConnectionSettings;
import red.jackf.chesttracker.impl.storage.GlobalMemoryBankDefaults;
import red.jackf.chesttracker.impl.storage.Storage;
import red.jackf.chesttracker.impl.storage.backend.JsonBackend;
import red.jackf.chesttracker.impl.storage.backend.NbtBackend;
import red.jackf.whereisit.client.api.events.ShouldIgnoreKey;
import static red.jackf.chesttracker.impl.storage.Storage.backend;

import java.util.Optional;

public class ChestTracker implements ClientModInitializer {
    public static final String ID = "chesttracker";

    public static Identifier id(String path) {
        return Identifier.fromNamespaceAndPath(ID, path);
    }

    public static final Logger LOGGER = LogManager.getLogger();

    private static boolean shouldSkipProviderForNextGuiClose = false;

    public static Logger getLogger(String suffix) {
        return LogManager.getLogger(ChestTracker.class.getCanonicalName() + "/" + suffix);
    }
    public static final KeyMapping.Category CHESTTRACKER_CATEGORY =
            new KeyMapping.Category(Identifier.fromNamespaceAndPath("chesttracker", "title"));
    public static final KeyMapping OPEN_GUI = KeyBindingHelper.registerKeyBinding(
            new KeyMapping("key.chesttracker.open_gui", InputConstants.Type.KEYSYM, InputConstants.KEY_GRAVE, CHESTTRACKER_CATEGORY)
    );
    /** Search the contents of the block the player is looking at. */
    public static final KeyMapping SEARCH_POINTED = KeyBindingHelper.registerKeyBinding(
            new KeyMapping("key.chesttracker.search_pointed", InputConstants.Type.KEYSYM, InputConstants.KEY_H, CHESTTRACKER_CATEGORY)
    );

    public static void openInGame(Minecraft client, @Nullable Screen parent) {
        // ask the server for the contents of the containers around us when the screen opens
        NearbyContainers.requestNow();
        client.setScreen(new ChestTrackerScreen(parent));
    }

    public static void skipProviderForNextGuiClose() {
        shouldSkipProviderForNextGuiClose = true;
    }

    /** Search for the items inside the container the player is looking at. */
    private static void searchPointedBlock(Minecraft client) {
        if (client.level == null) return;
        if (!(client.hitResult instanceof BlockHitResult hit) || hit.getType() != HitResult.Type.BLOCK) return;

        net.minecraft.core.BlockPos pos = hit.getBlockPos();
        List<net.minecraft.world.item.ItemStack> items = new java.util.ArrayList<>();

        var bank = MemoryBankAccessImpl.INSTANCE.getLoadedInternal().orElse(null);
        if (bank != null) bank.getMemory(client.level, pos).ifPresent(memory -> items.addAll(memory.items()));

        if (items.isEmpty() && client.level.getBlockEntity(pos) instanceof net.minecraft.world.Container container) {
            for (int i = 0; i < container.getContainerSize(); i++) {
                var stack = container.getItem(i);
                if (stack != null && !stack.isEmpty()) items.add(stack);
            }
        }

        if (items.isEmpty()) NearbyContainers.get(pos).ifPresent(items::addAll);
        if (items.isEmpty()) return;

        SearchRequest request = new SearchRequest();
        AnyOfCriterion any = new AnyOfCriterion();
        for (var stack : items) {
            SearchRequestPopulator.addItemStack(any, stack, SearchRequestPopulator.Context.INVENTORY_PRECISE);
        }
        if (!any.valid()) return;
        request.accept(any.compact());
        SearchInvoker.doSearch(request);
    }

    @Override
    public void onInitializeClient() {
        ChestTrackerConfig.init();
        LOGGER.debug("Loading ChestTracker");

        // server pushed limits (radius in blocks); cleared again on disconnect
        ClientPlayNetworking.registerGlobalReceiver(ServerLimitsPayload.TYPE, (payload, context) -> context.client().execute(() -> {
            ClientServerLimits.apply(payload);
            if (payload.hasLimit() && context.client().player != null)
                context.client().player.displayClientMessage(Component.translatable("chesttracker.server.limit",
                        payload.maxRangeBlocks(), payload.maxRangeBlocks() / 16), false);
            LOGGER.debug("Applied server limits: {}", payload);
        }));
        ClientPlayNetworking.registerGlobalReceiver(NearbyContainersPayload.TYPE, (payload, context) ->
                context.client().execute(() -> {
                    // only redraw once the last batch arrives
                    if (NearbyContainers.accept(payload) && context.client().screen instanceof ChestTrackerScreen screen)
                        screen.refreshFromNearby();
                }));

        ClientPlayNetworking.registerGlobalReceiver(RemoteTakeResultPayload.TYPE, (payload, context) ->
                context.client().execute(() -> {
                    if (context.client().player == null) return;
                    Component message = payload.success()
                            ? Component.translatable("chesttracker.remote_take.success", payload.moved())
                            : Component.translatable("chesttracker.remote_take.fail."
                                    + (payload.reason().isEmpty() ? "unknown" : payload.reason()));
                    context.client().player.displayClientMessage(message, true);
                }));

        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
            ClientServerLimits.clear();
            NearbyContainers.clear();
        });
        // Register darkmode resourcepack
        ResourceLoader.registerBuiltinPack(
                Identifier.fromNamespaceAndPath("chesttracker", "darkmode_texture"),
                FabricLoader.getInstance().getModContainer("chesttracker").orElseThrow(),
                Component.literal("Chest Tracker (Unofficial port) - Dark Mode"),
                PackActivationType.NORMAL
        );

        ClientTickEvents.START_CLIENT_TICK.register(client -> {
            // opening Chest Tracker GUI with no screen open
            if (client.screen == null && client.getOverlay() == null)
                while (OPEN_GUI.consumeClick())
                    openInGame(client, null);

            if (client.screen == null && client.level != null)
                while (SEARCH_POINTED.consumeClick())
                    searchPointedBlock(client);

            // keep nearby container data warm while looking at a block, so Jade can show it immediately
            if (client.screen == null && client.level != null
                    && client.hitResult instanceof BlockHitResult hit
                    && hit.getType() == HitResult.Type.BLOCK) {
                NearbyContainers.requestIfNeeded();
            }
        });

        ClientTickEvents.START_WORLD_TICK.register(ignored -> MemoryBankAccessImpl.INSTANCE.getLoadedInternal().ifPresent(bank -> {
            bank.getMetadata().incrementLoadedTime();
        }));

        ScreenEvents.BEFORE_INIT.register((client, screen, scaledWidth, scaledHeight) -> {
            if (screen instanceof AbstractContainerScreen<?> containerScreen) {
                ProviderHandler.INSTANCE.getCurrentProvider().ifPresent(provider -> {
                    ScreenOpenContextImpl openContext = ScreenOpenContextImpl.createFor(containerScreen);

                    provider.onScreenOpen(openContext);

                    ((CTButtonScreenDuck) containerScreen).chesttracker$setContext(openContext);

                    if (ChestTrackerConfig.INSTANCE.instance().gui.useCustomNameInGUIs) {
                        MemoryBankAccessImpl.INSTANCE.getLoadedInternal().ifPresent(bank -> {
                            if (openContext.getTarget() != null) {
                                Optional<MemoryKeyImpl> key = bank.getKeyInternal(openContext.getTarget().memoryKey());
                                if (key.isPresent()) {
                                    OverrideInfo override = key.get().overrides().get(openContext.getTarget().position());
                                    if (override != null) {
                                        if (override.getCustomName() != null) {
                                            ((CTTitleOverrideDuck) containerScreen).chesttracker$setTitleOverride(Component.literal(override.getCustomName()));
                                        } else {
                                            ((CTTitleOverrideDuck) containerScreen).chesttracker$clearTitleOverride();
                                        }
                                    } else {
                                        ((CTTitleOverrideDuck) containerScreen).chesttracker$clearTitleOverride();
                                    }
                                }
                            }
                        });
                    }
                });
            }
        });

        ScreenEvents.AFTER_INIT.register((client, screen, scaledWidth, scaledHeight) -> {
            if (Minecraft.getInstance().level == null) return;
            if (screen instanceof AbstractContainerScreen<?>) {
                // opening Chest Tracker GUI with a screen open
                ScreenKeyboardEvents.afterKeyPress(screen).register((parent, key) -> {
                    // don't search in search bars, etc
                    if (ShouldIgnoreKey.EVENT.invoker().shouldIgnoreKey()) {
                        return;
                    }

                    if (OPEN_GUI.matches(key)) {
                        openInGame(client, parent);
                    }
                });

                InventoryButtonFeature.onScreenOpen(client, screen, scaledWidth, scaledHeight);

                // counting items after screen close
                if (!ScreenBlacklist.isBlacklisted(screen.getClass()))
                    ScreenEvents.remove(screen).register(screen1 -> {
                        if (!shouldSkipProviderForNextGuiClose) {
                            ProviderHandler.INSTANCE.getCurrentProvider().ifPresent(provider -> {
                                provider.onScreenClose(ScreenCloseContextImpl.createFor((AbstractContainerScreen<?>) screen1));
                            });
                            InteractionTrackerImpl.INSTANCE.clear();
                        } else {
                            shouldSkipProviderForNextGuiClose = false;
                        }
                    });
                else
                    LOGGER.debug("Blacklisted screen class, ignoring");
            }
        });
        // Saving the data file before closing game
        ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
            LOGGER.info("Server stopping, waiting for ChestTracker saves...");
            if (backend instanceof NbtBackend nbtBackend) {
                nbtBackend.waitForPendingSaves();
            }
            if (backend instanceof JsonBackend jsonBackend) {
                jsonBackend.waitForPendingSaves();
            }
        });

        InventoryButtonFeature.setup();

        // auto add placed blocks with data, such as shulker boxes
        ProviderHandler.INSTANCE.setupEvents();
        InteractionTrackerImpl.setup();
        MemoryIntegrity.setup();
        ImagePixelReader.setup();
        Storage.setup();
        DeveloperOverlay.setup();
        ConnectionSettings.load();
        GlobalMemoryBankDefaults.load();
        ButtonPositionMap.loadUserPositions();

        for (EntrypointContainer<ChestTrackerPlugin> container : FabricLoader.getInstance().getEntrypointContainers("chesttracker", ChestTrackerPlugin.class)) {
            LOGGER.debug("Loading entrypoint from mod {}", container.getProvider().getMetadata().getId());
            container.getEntrypoint().load();
        }
    }
}
