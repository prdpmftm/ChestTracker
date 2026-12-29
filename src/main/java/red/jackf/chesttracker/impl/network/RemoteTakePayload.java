package red.jackf.chesttracker.impl.network;

import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.NotNull;

import java.util.Optional;

/**
 * Client to server: "take this item from the hinted or closest container around me".
 *
 * <p>Experimental. The server decides whether it is allowed, how far away the container may be
 * and whether the player has the permission; the client only sends the intent and an optional
 * target position hint.</p>
 */
public record RemoteTakePayload(ItemStack stack, boolean hasTargetPos, BlockPos rawTargetPos)
        implements CustomPacketPayload {
    public static final Type<RemoteTakePayload> TYPE =
            new Type<>(Identifier.fromNamespaceAndPath("chesttracker", "remote_take"));

    public static final StreamCodec<RegistryFriendlyByteBuf, RemoteTakePayload> STREAM_CODEC =
            StreamCodec.composite(
                    ItemStack.STREAM_CODEC,
                    RemoteTakePayload::stack,
                    ByteBufCodecs.BOOL,
                    RemoteTakePayload::hasTargetPos,
                    BlockPos.STREAM_CODEC,
                    RemoteTakePayload::rawTargetPos,
                    RemoteTakePayload::new
            );

    public RemoteTakePayload(ItemStack stack, Optional<BlockPos> targetPos) {
        this(stack, targetPos.isPresent(), targetPos.orElse(BlockPos.ZERO));
    }

    public RemoteTakePayload(ItemStack stack) {
        this(stack, false, BlockPos.ZERO);
    }

    public Optional<BlockPos> targetPos() {
        return hasTargetPos ? Optional.of(rawTargetPos) : Optional.empty();
    }

    @Override
    public @NotNull Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
