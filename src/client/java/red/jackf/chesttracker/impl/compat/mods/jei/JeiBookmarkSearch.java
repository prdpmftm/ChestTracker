package red.jackf.chesttracker.impl.compat.mods.jei;

import mezz.jei.api.constants.VanillaTypes;
import mezz.jei.api.runtime.IJeiRuntime;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenKeyboardEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.world.item.ItemStack;
import org.lwjgl.glfw.GLFW;
import red.jackf.chesttracker.impl.ChestTracker;
import red.jackf.whereisit.api.SearchRequest;
import red.jackf.whereisit.client.api.events.SearchInvoker;
import red.jackf.whereisit.client.api.events.SearchRequestPopulator;

/**
 * Client side of the JEI integration: while the JEI recipe screen is open, pressing the search key
 * over a bookmarked ingredient searches for it.
 */
public final class JeiBookmarkSearch {
    /** Matches the WhereIsIt default search key. */
    private static final int SEARCH_KEY = GLFW.GLFW_KEY_Y;

    private JeiBookmarkSearch() {
    }

    public static void onRuntime(IJeiRuntime runtime) {
        ChestTracker.LOGGER.info("Chest Tracker: JEI bookmark search enabled");
        ScreenEvents.AFTER_INIT.register((client, screen, scaledWidth, scaledHeight) -> {
            if (screen == null) return;
            if (!screen.getClass().getName().equals("mezz.jei.gui.recipes.RecipesGui")) return;

            ScreenKeyboardEvents.afterKeyPress(screen).register((parent, key) -> {
                if (key.key() != SEARCH_KEY) return;
                ItemStack stack = runtime.getBookmarkOverlay()
                        .getIngredientUnderMouse(VanillaTypes.ITEM_STACK);
                if (stack != null && !stack.isEmpty()) search(stack);
            });
        });
    }

    private static void search(ItemStack stack) {
        if (stack == null || stack.isEmpty()) return;
        SearchRequest request = new SearchRequest();
        SearchRequestPopulator.addItemStack(request, stack, SearchRequestPopulator.Context.INVENTORY_PRECISE);
        SearchInvoker.doSearch(request);
        Minecraft.getInstance().setScreen(null);
    }
}
