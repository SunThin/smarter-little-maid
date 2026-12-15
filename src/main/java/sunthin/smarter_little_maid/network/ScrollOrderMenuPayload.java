package sunthin.smarter_little_maid.network;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import sunthin.smarter_little_maid.Smarter_little_maid;

/**
 * 客户端 → 服务端：点菜单界面滚轮滚动，服务端据此改变主区 / 下方区的滚动窗口。
 */
public record ScrollOrderMenuPayload(int mainDelta, int keepDelta) implements CustomPacketPayload {

    public static final Type<ScrollOrderMenuPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(Smarter_little_maid.MODID, "scroll_order_menu"));

    public static final StreamCodec<RegistryFriendlyByteBuf, ScrollOrderMenuPayload> STREAM_CODEC = StreamCodec.of(
            (buf, p) -> {
                buf.writeVarInt(p.mainDelta);
                buf.writeVarInt(p.keepDelta);
            },
            buf -> new ScrollOrderMenuPayload(buf.readVarInt(), buf.readVarInt())
    );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
