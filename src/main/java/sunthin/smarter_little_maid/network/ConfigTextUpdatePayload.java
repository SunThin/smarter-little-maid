package sunthin.smarter_little_maid.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;
import sunthin.smarter_little_maid.config.AiConfigField;
import sunthin.smarter_little_maid.config.AiConfigManager;

import java.util.function.Supplier;

/**
 * 服务端 → 客户端：人设/对话倾向演化后，把新的文本写回该玩家的配置文件。
 */
public final class ConfigTextUpdatePayload {

    public final AiConfigField field;
    public final String configName;
    public final String text;

    public ConfigTextUpdatePayload(AiConfigField field, String configName, String text) {
        this.field = field;
        this.configName = configName;
        this.text = text;
    }

    public static void encode(ConfigTextUpdatePayload p, FriendlyByteBuf buf) {
        buf.writeVarInt(p.field.ordinal());
        buf.writeUtf(p.configName);
        buf.writeUtf(p.text);
    }

    public static ConfigTextUpdatePayload decode(FriendlyByteBuf buf) {
        return new ConfigTextUpdatePayload(AiConfigField.values()[buf.readVarInt()], buf.readUtf(), buf.readUtf());
    }

    public static void handle(ConfigTextUpdatePayload p, Supplier<NetworkEvent.Context> ctx) {
        NetworkEvent.Context context = ctx.get();
        context.enqueueWork(() -> {
            switch (p.field) {
                case PERSONA -> AiConfigManager.saveText(p.configName, AiConfigManager.PERSONA_FILE, p.text);
                case DIALOGUE_TENDENCY ->
                        AiConfigManager.saveText(p.configName, AiConfigManager.DIALOGUE_TENDENCY_FILE, p.text);
            }
        });
        context.setPacketHandled(true);
    }
}
