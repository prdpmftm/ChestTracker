package red.jackf.chesttracker.impl.network;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import org.jetbrains.annotations.NotNull;

/**
 * Server to client packet carrying the limits a server wants Chest Tracker clients to respect.
 *
 * <p>Sent on join (and after a data pack reload) by {@code ChestTrackerServer}. Servers without
 * the mod never send it, in which case the client keeps its local settings.</p>
 *
 * @param maxRangeBlocks max distance in blocks a player may search/see memories from, 0 = no limit
 * @param enforceItemListRange whether the item list range slider is capped on the client
 * @param enforceSearchRange whether the general search range (and therefore in-world highlights) is capped
 */
public record ServerLimitsPayload(int maxRangeBlocks, boolean enforceItemListRange, boolean enforceSearchRange) implements CustomPacketPayload {
    public static final Type<ServerLimitsPayload> TYPE = new Type<>(Identifier.fromNamespaceAndPath("chesttracker", "server_limits"));

    public static final StreamCodec<RegistryFriendlyByteBuf, ServerLimitsPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT,
            ServerLimitsPayload::maxRangeBlocks,
            ByteBufCodecs.BOOL,
            ServerLimitsPayload::enforceItemListRange,
            ByteBufCodecs.BOOL,
            ServerLimitsPayload::enforceSearchRange,
            ServerLimitsPayload::new
    );

    public boolean hasLimit() {
        return maxRangeBlocks > 0;
    }

    @Override
    public @NotNull Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
