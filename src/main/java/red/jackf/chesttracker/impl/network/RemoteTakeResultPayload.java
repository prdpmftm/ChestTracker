package red.jackf.chesttracker.impl.network;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import org.jetbrains.annotations.NotNull;

/**
 * Server to client: result of a {@link RemoteTakePayload} request.
 *
 * @param success whether any item was moved
 * @param moved   how many items were moved into the player inventory
 * @param reason  short reason key when nothing happened (`disabled`, `permission`, `cooldown`, `missing`)
 */
public record RemoteTakeResultPayload(boolean success, int moved, String reason) implements CustomPacketPayload {
    public static final Type<RemoteTakeResultPayload> TYPE =
            new Type<>(Identifier.fromNamespaceAndPath("chesttracker", "remote_take_result"));

    public static final StreamCodec<RegistryFriendlyByteBuf, RemoteTakeResultPayload> STREAM_CODEC =
            StreamCodec.composite(
                    ByteBufCodecs.BOOL,
                    RemoteTakeResultPayload::success,
                    ByteBufCodecs.VAR_INT,
                    RemoteTakeResultPayload::moved,
                    ByteBufCodecs.stringUtf8(32),
                    RemoteTakeResultPayload::reason,
                    RemoteTakeResultPayload::new
            );

    @Override
    public @NotNull Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
