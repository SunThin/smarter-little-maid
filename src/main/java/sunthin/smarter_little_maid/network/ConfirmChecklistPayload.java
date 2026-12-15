package sunthin.smarter_little_maid.network;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import sunthin.smarter_little_maid.Smarter_little_maid;

/**
 * 客户端 → 服务端：点货单点击「确认」，让服务端按当前点货单结算女仆搬运。
 */
public record ConfirmChecklistPayload(int containerId) implements CustomPacketPayload {

    public static final Type<ConfirmChecklistPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(Smarter_little_maid.MODID, "confirm_checklist"));

    public static final StreamCodec<RegistryFriendlyByteBuf, ConfirmChecklistPayload> STREAM_CODEC = StreamCodec.of(
            (buf, p) -> buf.writeVarInt(p.containerId),
            buf -> new ConfirmChecklistPayload(buf.readVarInt())
    );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
