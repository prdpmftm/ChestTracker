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
 * <p>Lets clients show container contents they never opened, without trusting the client:
 * the server decides what it is allowed to see.</p>
 */
public record NearbyContainersPayload(List<ContainerEntry> containers) implements CustomPacketPayload {
    public static final Type<NearbyContainersPayload> TYPE =
            new Type<>(Identifier.fromNamespaceAndPath("chesttracker", "nearby_containers"));

    public static final StreamCodec<RegistryFriendlyByteBuf, NearbyContainersPayload> STREAM_CODEC =
            StreamCodec.composite(
                    ContainerEntry.STREAM_CODEC.apply(ByteBufCodecs.list(256)),
                    NearbyContainersPayload::containers,
                    NearbyContainersPayload::new
            );

    @Override
    public @NotNull Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public record ContainerEntry(BlockPos pos, List<ItemStack> items) {
        public static final StreamCodec<RegistryFriendlyByteBuf, ContainerEntry> STREAM_CODEC =
                StreamCodec.composite(
                        BlockPos.STREAM_CODEC, ContainerEntry::pos,
                        ItemStack.STREAM_CODEC.apply(ByteBufCodecs.list(64)), ContainerEntry::items,
                        ContainerEntry::new
                );
    }
}
