package sunthin.smarter_little_maid.network;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import sunthin.smarter_little_maid.Smarter_little_maid;

/**
 * 客户端 → 服务端：点菜单点击「点菜」，让服务端按当前点菜单让女仆开始烹饪。
 */
public record ConfirmOrderPayload(int containerId) implements CustomPacketPayload {

    public static final Type<ConfirmOrderPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(Smarter_little_maid.MODID, "confirm_order"));

    public static final StreamCodec<RegistryFriendlyByteBuf, ConfirmOrderPayload> STREAM_CODEC = StreamCodec.of(
            (buf, p) -> buf.writeVarInt(p.containerId),
            buf -> new ConfirmOrderPayload(buf.readVarInt())
    );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
