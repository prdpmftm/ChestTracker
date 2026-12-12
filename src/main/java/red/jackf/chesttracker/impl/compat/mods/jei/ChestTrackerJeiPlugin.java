package red.jackf.chesttracker.impl.compat.mods.jei;

import mezz.jei.api.IModPlugin;
import mezz.jei.api.JeiPlugin;
import mezz.jei.api.runtime.IJeiRuntime;
import net.minecraft.resources.Identifier;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

/**
 * JEI entrypoint. Kept in the common source set so a dedicated server can instantiate it when JEI
 * is installed; the actual client-side logic lives in {@code JeiBookmarkSearch} and is reached
 * reflectively.
 */
@JeiPlugin
public class ChestTrackerJeiPlugin implements IModPlugin {
    private static final Logger LOGGER = LogManager.getLogger("chesttracker/jei");
    private static final Identifier UID = Identifier.fromNamespaceAndPath("chesttracker", "jei");

    @Override
    public Identifier getPluginUid() {
        return UID;
    }

    @Override
    public void onRuntimeAvailable(IJeiRuntime runtime) {
        try {
            Class<?> bridge = Class.forName("red.jackf.chesttracker.impl.compat.mods.jei.JeiBookmarkSearch");
            bridge.getMethod("onRuntime", IJeiRuntime.class).invoke(null, runtime);
        } catch (Throwable throwable) {
            LOGGER.debug("JEI bookmark search unavailable: {}", throwable.toString());
        }
    }
}
