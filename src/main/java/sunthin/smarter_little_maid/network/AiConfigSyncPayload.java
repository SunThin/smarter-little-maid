package sunthin.smarter_little_maid.network;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import sunthin.smarter_little_maid.Smarter_little_maid;
import sunthin.smarter_little_maid.config.AiConfigData;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * 客户端 → 服务端：同步本玩家的客户端语言 + 所有 AI 配置（结构化 + 人设/对话倾向/工作约定文本）+ 女仆绑定。
 */
public record AiConfigSyncPayload(String language, List<Entry> configs, List<Binding> bindings) implements CustomPacketPayload {

    public static final Type<AiConfigSyncPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(Smarter_little_maid.MODID, "ai_config_sync"));

    public record Entry(String name, AiConfigData data, String persona, String dialogueTendency, String workConventions) {
        static final StreamCodec<RegistryFriendlyByteBuf, Entry> STREAM_CODEC = StreamCodec.of(
                (buf, e) -> {
                    buf.writeUtf(e.name);
                    AiConfigData.STREAM_CODEC.encode(buf, e.data);
                    buf.writeUtf(e.persona);
                    buf.writeUtf(e.dialogueTendency);
                    buf.writeUtf(e.workConventions);
                },
                buf -> new Entry(buf.readUtf(), AiConfigData.STREAM_CODEC.decode(buf),
                        buf.readUtf(), buf.readUtf(), buf.readUtf())
        );
    }

    public record Binding(UUID maidUuid, String configName) {
        static final StreamCodec<RegistryFriendlyByteBuf, Binding> STREAM_CODEC = StreamCodec.of(
                (buf, b) -> {
                    buf.writeUUID(b.maidUuid);
                    buf.writeUtf(b.configName);
                },
                buf -> new Binding(buf.readUUID(), buf.readUtf())
        );
    }

    public static final StreamCodec<RegistryFriendlyByteBuf, AiConfigSyncPayload> STREAM_CODEC = StreamCodec.of(
            (buf, p) -> {
                buf.writeUtf(p.language);
                buf.writeVarInt(p.configs().size());
                for (Entry e : p.configs()) {
                    Entry.STREAM_CODEC.encode(buf, e);
                }
                buf.writeVarInt(p.bindings().size());
                for (Binding b : p.bindings()) {
                    Binding.STREAM_CODEC.encode(buf, b);
                }
            },
            buf -> {
                String language = buf.readUtf();
                int n = buf.readVarInt();
                List<Entry> configs = new ArrayList<>(n);
                for (int i = 0; i < n; i++) {
                    configs.add(Entry.STREAM_CODEC.decode(buf));
                }
                int m = buf.readVarInt();
                List<Binding> bindings = new ArrayList<>(m);
                for (int i = 0; i < m; i++) {
                    bindings.add(Binding.STREAM_CODEC.decode(buf));
                }
                return new AiConfigSyncPayload(language, configs, bindings);
            }
    );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
