package red.jackf.chesttracker.impl.network;

import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import org.jetbrains.annotations.NotNull;

import java.util.List;

/**
 * Server to client (OP level 2+ only): lightweight snapshot of the server-wide marked remote-take
 * area boundaries so OP clients can display accurate remote-takeable counts in hover tooltips and
 * compute dynamic take limits without extra network scans.
 */
public record RemoteTakeAreasPayload(
        boolean remoteTakeEnabled,
        int maxRangeBlocks,
        List<String> blockedBlocks,
        List<AreaBounds> areas
) implements CustomPacketPayload {
    public static final Type<RemoteTakeAreasPayload> TYPE =
            new Type<>(Identifier.fromNamespaceAndPath("chesttracker", "remote_take_areas"));

    public static final int MAX_BLOCKED_BLOCKS = 256;
    public static final int MAX_AREAS = 512;
    public static final int MAX_STRING_LEN = 128;

    public static final StreamCodec<RegistryFriendlyByteBuf, RemoteTakeAreasPayload> STREAM_CODEC =
            StreamCodec.composite(
                    ByteBufCodecs.BOOL,
                    RemoteTakeAreasPayload::remoteTakeEnabled,
                    ByteBufCodecs.VAR_INT,
                    RemoteTakeAreasPayload::maxRangeBlocks,
                    ByteBufCodecs.stringUtf8(MAX_STRING_LEN).apply(ByteBufCodecs.list(MAX_BLOCKED_BLOCKS)),
                    RemoteTakeAreasPayload::blockedBlocks,
                    AreaBounds.STREAM_CODEC.apply(ByteBufCodecs.list(MAX_AREAS)),
                    RemoteTakeAreasPayload::areas,
                    RemoteTakeAreasPayload::new
            );

    public static RemoteTakeAreasPayload empty() {
        return new RemoteTakeAreasPayload(false, 0, List.of(), List.of());
    }

    @Override
    public @NotNull Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public record AreaBounds(String dimension, BlockPos min, BlockPos max) {
        public static final StreamCodec<RegistryFriendlyByteBuf, AreaBounds> STREAM_CODEC =
                StreamCodec.composite(
                        ByteBufCodecs.stringUtf8(MAX_STRING_LEN),
                        AreaBounds::dimension,
                        BlockPos.STREAM_CODEC,
                        AreaBounds::min,
                        BlockPos.STREAM_CODEC,
                        AreaBounds::max,
                        AreaBounds::new
                );

        public boolean contains(String dimensionId, BlockPos pos) {
            if (!dimension.equals(dimensionId)) return false;
            int x = pos.getX();
            int y = pos.getY();
            int z = pos.getZ();
            return x >= min.getX() && x <= max.getX()
                    && y >= min.getY() && y <= max.getY()
                    && z >= min.getZ() && z <= max.getZ();
        }
    }
}
