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
 * <p>Supports both full snapshots ({@code fullSync == true}) and incremental deltas
 * ({@code fullSync == false}, carrying only changed/added containers plus removed coordinates).
 * Large updates are sent in batches; the client applies them when {@code batchIndex == batchTotal - 1}.</p>
 */
public record NearbyContainersPayload(
        List<ContainerEntry> containers,
        List<BlockPos> removed,
        boolean fullSync,
        int batchIndex,
        int batchTotal,
        int scanId
) implements CustomPacketPayload {
    public static final Type<NearbyContainersPayload> TYPE =
            new Type<>(Identifier.fromNamespaceAndPath("chesttracker", "nearby_containers"));

    /** Containers per batch; keeps a single packet well below the network limit. */
    public static final int BATCH_SIZE = 128;
    /** Removed container coordinates per batch. */
    public static final int REMOVED_BATCH_SIZE = 1024;
    /** Maximum distinct merged stacks per container in a single entry. */
    public static final int MAX_ITEMS_PER_CONTAINER = 4096;

    public static final StreamCodec<RegistryFriendlyByteBuf, NearbyContainersPayload> STREAM_CODEC =
            StreamCodec.composite(
                    ContainerEntry.STREAM_CODEC.apply(ByteBufCodecs.list(BATCH_SIZE)),
                    NearbyContainersPayload::containers,
                    BlockPos.STREAM_CODEC.apply(ByteBufCodecs.list(REMOVED_BATCH_SIZE)),
                    NearbyContainersPayload::removed,
                    ByteBufCodecs.BOOL,
                    NearbyContainersPayload::fullSync,
                    ByteBufCodecs.VAR_INT,
                    NearbyContainersPayload::batchIndex,
                    ByteBufCodecs.VAR_INT,
                    NearbyContainersPayload::batchTotal,
                    ByteBufCodecs.VAR_INT,
                    NearbyContainersPayload::scanId,
                    NearbyContainersPayload::new
            );

    public static NearbyContainersPayload single(List<ContainerEntry> containers) {
        return new NearbyContainersPayload(containers, List.of(), true, 0, 1, 0);
    }

    @Override
    public @NotNull Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public record ContainerEntry(BlockPos pos, List<ItemStack> items, List<Integer> sampleSlots) {
        public static final StreamCodec<RegistryFriendlyByteBuf, ContainerEntry> STREAM_CODEC =
                StreamCodec.composite(
                        BlockPos.STREAM_CODEC, ContainerEntry::pos,
                        ItemStack.STREAM_CODEC.apply(ByteBufCodecs.list(MAX_ITEMS_PER_CONTAINER)), ContainerEntry::items,
                        ByteBufCodecs.VAR_INT.apply(ByteBufCodecs.list(MAX_ITEMS_PER_CONTAINER)), ContainerEntry::sampleSlots,
                        ContainerEntry::new
                );

        public ContainerEntry(BlockPos pos, List<ItemStack> items) {
            this(pos, items, List.of());
        }
    }
}
