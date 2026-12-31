package sunthin.smarter_little_maid.network;

import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;
import sunthin.smarter_little_maid.Smarter_little_maid;
import sunthin.smarter_little_maid.config.AiConfigData;
import sunthin.smarter_little_maid.config.AiConfigRegistry;

import java.util.UUID;

/**
 * 注册网络包并处理同步。{@link #register} 在主类构造器里直接调用。
 */
public final class NetworkHandler {

    private static final String PROTOCOL_VERSION = "1";
    public static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(
            new ResourceLocation(Smarter_little_maid.MODID, "main"),
            () -> PROTOCOL_VERSION,
            PROTOCOL_VERSION::equals,
            PROTOCOL_VERSION::equals
    );

    private static int id = 0;

    private NetworkHandler() {
    }

    public static void register() {
        CHANNEL.registerMessage(id++, AiConfigSyncPayload.class, AiConfigSyncPayload::encode, AiConfigSyncPayload::decode, AiConfigSyncPayload::handle);
        CHANNEL.registerMessage(id++, MemorySyncPayload.class, MemorySyncPayload::encode, MemorySyncPayload::decode, MemorySyncPayload::handle);
        CHANNEL.registerMessage(id++, ConfigTextUpdatePayload.class, ConfigTextUpdatePayload::encode, ConfigTextUpdatePayload::decode, ConfigTextUpdatePayload::handle);
        CHANNEL.registerMessage(id++, RunLogPayload.class, RunLogPayload::encode, RunLogPayload::decode, RunLogPayload::handle);
        CHANNEL.registerMessage(id++, ConfirmChecklistPayload.class, ConfirmChecklistPayload::encode, ConfirmChecklistPayload::decode, ConfirmChecklistPayload::handle);
        CHANNEL.registerMessage(id++, ScrollChecklistPayload.class, ScrollChecklistPayload::encode, ScrollChecklistPayload::decode, ScrollChecklistPayload::handle);
        CHANNEL.registerMessage(id++, ScrollOrderMenuPayload.class, ScrollOrderMenuPayload::encode, ScrollOrderMenuPayload::decode, ScrollOrderMenuPayload::handle);
        CHANNEL.registerMessage(id++, ConfirmOrderPayload.class, ConfirmOrderPayload::encode, ConfirmOrderPayload::decode, ConfirmOrderPayload::handle);
        CHANNEL.registerMessage(id++, BinderModePayload.class, BinderModePayload::encode, BinderModePayload::decode, BinderModePayload::handle);
    }

    /** 把一行运行日志发给女仆的主人（由客户端写进自己的 AI 配置文件夹），并打码 API key。 */
    public static void sendRunLog(EntityMaid maid, String configName, String content) {
        if (configName == null || !(maid.level() instanceof ServerLevel level)) {
            return;
        }
        AiConfigData config = AiConfigRegistry.resolve(maid);
        if (config != null && config.apiKey != null && !config.apiKey.isBlank()) {
            content = content.replace(config.apiKey, "***");
        }
        UUID ownerId = maid.getOwnerUUID();
        if (ownerId == null) {
            return;
        }
        ServerPlayer owner = level.getServer().getPlayerList().getPlayer(ownerId);
        if (owner != null) {
            CHANNEL.send(PacketDistributor.PLAYER.with(() -> owner), new RunLogPayload(configName, content));
        }
    }
}
