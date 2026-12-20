package sunthin.smarter_little_maid.network;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import sunthin.smarter_little_maid.Smarter_little_maid;

/**
 * 客户端 → 服务端：绑定器选择界面选中了某个绑定类型。
 */
public record BinderModePayload(String mode) implements CustomPacketPayload {

    public static final Type<BinderModePayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(Smarter_little_maid.MODID, "binder_mode"));

    public static final StreamCodec<RegistryFriendlyByteBuf, BinderModePayload> STREAM_CODEC = StreamCodec.of(
            (buf, p) -> buf.writeUtf(p.mode),
            buf -> new BinderModePayload(buf.readUtf())
    );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
