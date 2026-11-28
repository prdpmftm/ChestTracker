package red.jackf.chesttracker.impl.network;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import org.jetbrains.annotations.NotNull;

/**
 * Client to server: "send me the contents of the containers around me".
 *
 * <p>Sent lazily (Jade tooltip / material list open) and rate limited server side.</p>
 */
public record RequestNearbyContainersPayload() implements CustomPacketPayload {
    public static final Type<RequestNearbyContainersPayload> TYPE =
            new Type<>(Identifier.fromNamespaceAndPath("chesttracker", "request_nearby_containers"));

    public static final StreamCodec<RegistryFriendlyByteBuf, RequestNearbyContainersPayload> STREAM_CODEC =
            StreamCodec.unit(new RequestNearbyContainersPayload());

    @Override
    public @NotNull Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
