package sunthin.smarter_little_maid.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;
import sunthin.smarter_little_maid.config.AiConfigData;
import sunthin.smarter_little_maid.config.AiConfigRegistry;
import sunthin.smarter_little_maid.config.ConfigBundle;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Supplier;

/**
 * 客户端 → 服务端：同步本玩家的客户端语言 + 所有 AI 配置（结构化 + 人设/对话倾向/工作约定文本）+ 女仆绑定。
 */
public final class AiConfigSyncPayload {

    public final String language;
    public final List<Entry> configs;
    public final List<Binding> bindings;

    public AiConfigSyncPayload(String language, List<Entry> configs, List<Binding> bindings) {
        this.language = language;
        this.configs = configs;
        this.bindings = bindings;
    }

    public static void encode(AiConfigSyncPayload p, FriendlyByteBuf buf) {
        buf.writeUtf(p.language);
        buf.writeVarInt(p.configs.size());
        for (Entry e : p.configs) {
            Entry.encode(e, buf);
        }
        buf.writeVarInt(p.bindings.size());
        for (Binding b : p.bindings) {
            Binding.encode(b, buf);
        }
    }

    public static AiConfigSyncPayload decode(FriendlyByteBuf buf) {
        String language = buf.readUtf();
        int n = buf.readVarInt();
        List<Entry> configs = new ArrayList<>(n);
        for (int i = 0; i < n; i++) {
            configs.add(Entry.decode(buf));
        }
        int m = buf.readVarInt();
        List<Binding> bindings = new ArrayList<>(m);
        for (int i = 0; i < m; i++) {
            bindings.add(Binding.decode(buf));
        }
        return new AiConfigSyncPayload(language, configs, bindings);
    }

    public static void handle(AiConfigSyncPayload p, Supplier<NetworkEvent.Context> ctx) {
        NetworkEvent.Context context = ctx.get();
        context.enqueueWork(() -> {
            ServerPlayer player = context.getSender();
            if (player != null) {
                Map<String, ConfigBundle> configs = new HashMap<>();
                for (Entry e : p.configs) {
                    configs.put(e.name, new ConfigBundle(e.data, e.persona, e.dialogueTendency, e.workConventions));
                }
                Map<UUID, String> bindings = new HashMap<>();
                for (Binding b : p.bindings) {
                    bindings.put(b.maidUuid, b.configName);
                }
                AiConfigRegistry.put(player.getUUID(), configs, bindings, p.language);
            }
        });
        context.setPacketHandled(true);
    }

    public static final class Entry {
        public final String name;
        public final AiConfigData data;
        public final String persona;
        public final String dialogueTendency;
        public final String workConventions;

        public Entry(String name, AiConfigData data, String persona, String dialogueTendency, String workConventions) {
            this.name = name;
            this.data = data;
            this.persona = persona;
            this.dialogueTendency = dialogueTendency;
            this.workConventions = workConventions;
        }

        static void encode(Entry e, FriendlyByteBuf buf) {
            buf.writeUtf(e.name);
            AiConfigData.write(buf, e.data);
            buf.writeUtf(e.persona);
            buf.writeUtf(e.dialogueTendency);
            buf.writeUtf(e.workConventions);
        }

        static Entry decode(FriendlyByteBuf buf) {
            return new Entry(buf.readUtf(), AiConfigData.read(buf), buf.readUtf(), buf.readUtf(), buf.readUtf());
        }
    }

    public static final class Binding {
        public final UUID maidUuid;
        public final String configName;

        public Binding(UUID maidUuid, String configName) {
            this.maidUuid = maidUuid;
            this.configName = configName;
        }

        static void encode(Binding b, FriendlyByteBuf buf) {
            buf.writeUUID(b.maidUuid);
            buf.writeUtf(b.configName);
        }

        static Binding decode(FriendlyByteBuf buf) {
            return new Binding(buf.readUUID(), buf.readUtf());
        }
    }
}
