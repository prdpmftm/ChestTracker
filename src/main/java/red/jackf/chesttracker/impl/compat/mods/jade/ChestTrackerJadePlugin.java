package red.jackf.chesttracker.impl.compat.mods.jade;

import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.block.Block;
import snownee.jade.api.IBlockComponentProvider;
import snownee.jade.api.IWailaClientRegistration;
import snownee.jade.api.IWailaPlugin;

/**
 * Jade entrypoint. Kept in the common source set so a dedicated server can instantiate it:
 * Jade loads every {@code jade} entrypoint on both sides. The client-only preview class is
 * looked up reflectively, so this class has no hard reference to client classes on a server.
 */
public class ChestTrackerJadePlugin implements IWailaPlugin {
    @Override
    @Environment(EnvType.CLIENT)
    public void registerClient(IWailaClientRegistration registration) {
        try {
            Class<?> previewClass = Class.forName("red.jackf.chesttracker.impl.compat.mods.jade.JadeClientContentsPreview");
            IBlockComponentProvider preview = (IBlockComponentProvider) previewClass.getField("INSTANCE").get(null);
            Identifier id = (Identifier) previewClass.getField("ID").get(null);
            registration.registerBlockComponent(preview, Block.class);
            registration.markAsClientFeature(id);
        } catch (Throwable ignored) {
            // Dedicated server (or a stripped client class): nothing to register here.
        }
    }
}
