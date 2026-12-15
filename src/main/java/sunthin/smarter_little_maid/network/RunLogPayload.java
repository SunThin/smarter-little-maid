package sunthin.smarter_little_maid.network;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import sunthin.smarter_little_maid.Smarter_little_maid;

/**
 * 服务端 → 客户端：把一行运行日志发给女仆的主人，由客户端写进自己本地的 AI 配置文件夹。
 */
public record RunLogPayload(String configName, String line) implements CustomPacketPayload {

    public static final Type<RunLogPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(Smarter_little_maid.MODID, "run_log"));

    public static final StreamCodec<RegistryFriendlyByteBuf, RunLogPayload> STREAM_CODEC = StreamCodec.of(
            (buf, p) -> {
                buf.writeUtf(p.configName);
                buf.writeUtf(p.line);
            },
            buf -> new RunLogPayload(buf.readUtf(), buf.readUtf())
    );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
