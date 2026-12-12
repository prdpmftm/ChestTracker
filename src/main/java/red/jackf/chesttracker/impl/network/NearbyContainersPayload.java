package red.jackf.chesttracker.impl.network;

import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.NotNull;

import java.util.List;

/**
 * Server to client: contents of the containers around the player, gathered server side.
 *
 * <p>Large areas are sent in several batches so a warehouse never exceeds the packet size limit:
 * the client collects batches until {@code batchIndex == batchTotal - 1}.</p>
 */
public record NearbyContainersPayload(List<ContainerEntry> containers, int batchIndex, int batchTotal, int scanId)
        implements CustomPacketPayload {
    public static final Type<NearbyContainersPayload> TYPE =
            new Type<>(Identifier.fromNamespaceAndPath("chesttracker", "nearby_containers"));

    /** Containers per batch; keeps a single packet well below the network limit. */
    public static final int BATCH_SIZE = 128;

    public static final StreamCodec<RegistryFriendlyByteBuf, NearbyContainersPayload> STREAM_CODEC =
            StreamCodec.composite(
                    ContainerEntry.STREAM_CODEC.apply(ByteBufCodecs.list(BATCH_SIZE)),
                    NearbyContainersPayload::containers,
                    ByteBufCodecs.VAR_INT,
                    NearbyContainersPayload::batchIndex,
                    ByteBufCodecs.VAR_INT,
                    NearbyContainersPayload::batchTotal,
                    ByteBufCodecs.VAR_INT,
                    NearbyContainersPayload::scanId,
                    NearbyContainersPayload::new
            );

    public static NearbyContainersPayload single(List<ContainerEntry> containers) {
        return new NearbyContainersPayload(containers, 0, 1, 0);
    }

    @Override
    public @NotNull Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public record ContainerEntry(BlockPos pos, List<ItemStack> items) {
        public static final StreamCodec<RegistryFriendlyByteBuf, ContainerEntry> STREAM_CODEC =
                StreamCodec.composite(
                        BlockPos.STREAM_CODEC, ContainerEntry::pos,
                        ItemStack.STREAM_CODEC.apply(ByteBufCodecs.list(4096)), ContainerEntry::items,
                        ContainerEntry::new
                );
    }
}
