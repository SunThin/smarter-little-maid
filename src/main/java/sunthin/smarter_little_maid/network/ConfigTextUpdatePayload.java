package sunthin.smarter_little_maid.network;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import sunthin.smarter_little_maid.Smarter_little_maid;
import sunthin.smarter_little_maid.config.AiConfigField;

/**
 * 服务端 → 客户端：人设/对话倾向演化后，把新的文本写回该玩家的配置文件。
 */
public record ConfigTextUpdatePayload(AiConfigField field, String configName, String text) implements CustomPacketPayload {

    public static final Type<ConfigTextUpdatePayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(Smarter_little_maid.MODID, "config_text_update"));

    public static final StreamCodec<RegistryFriendlyByteBuf, ConfigTextUpdatePayload> STREAM_CODEC = StreamCodec.of(
            (buf, p) -> {
                buf.writeVarInt(p.field.ordinal());
                buf.writeUtf(p.configName);
                buf.writeUtf(p.text);
            },
            buf -> new ConfigTextUpdatePayload(AiConfigField.values()[buf.readVarInt()], buf.readUtf(), buf.readUtf())
    );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
