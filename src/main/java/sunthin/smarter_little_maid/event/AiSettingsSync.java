package sunthin.smarter_little_maid.event;

import net.minecraft.client.Minecraft;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import sunthin.smarter_little_maid.Smarter_little_maid;
import sunthin.smarter_little_maid.config.AiConfigData;
import sunthin.smarter_little_maid.config.AiConfigManager;
import sunthin.smarter_little_maid.config.ClientConfig;
import sunthin.smarter_little_maid.network.AiConfigSyncPayload;
import sunthin.smarter_little_maid.network.NetworkHandler;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * 客户端：登录时同步 AI 配置 + 女仆绑定；此后每 20 秒重发一次。
 */
@Mod.EventBusSubscriber(modid = Smarter_little_maid.MODID, value = Dist.CLIENT)
public final class AiSettingsSync {

    private static int tickCounter = 0;

    private AiSettingsSync() {
    }

    @SubscribeEvent
    public static void onLoggingIn(ClientPlayerNetworkEvent.LoggingIn event) {
        sendSync();
    }

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.getConnection() == null) {
            return;
        }
        if (++tickCounter % 400 != 0) {
            return; // 每 20 秒重发一次
        }
        sendSync();
    }

    public static void sendSync() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.getConnection() == null) {
            return;
        }
        String language = mc.getLanguageManager().getSelected();
        List<AiConfigSyncPayload.Entry> configs = new ArrayList<>();
        for (String name : AiConfigManager.listNames()) {
            AiConfigData data = AiConfigManager.load(name);
            String persona = AiConfigManager.loadText(name, AiConfigManager.PERSONA_FILE, AiConfigData.defaultPersona(language));
            String tendency = AiConfigManager.loadText(name, AiConfigManager.DIALOGUE_TENDENCY_FILE, "");
            String conventions = AiConfigManager.loadText(name, AiConfigManager.WORK_CONVENTIONS_FILE, "");
            configs.add(new AiConfigSyncPayload.Entry(name, data, persona, tendency, conventions));
        }
        List<AiConfigSyncPayload.Binding> bindings = new ArrayList<>();
        for (String binding : ClientConfig.BINDINGS.get()) {
            int idx = binding.indexOf('=');
            if (idx <= 0) {
                continue;
            }
            try {
                UUID maidUuid = UUID.fromString(binding.substring(0, idx));
                String configName = binding.substring(idx + 1);
                bindings.add(new AiConfigSyncPayload.Binding(maidUuid, configName));
            } catch (IllegalArgumentException ignored) {
            }
        }
        NetworkHandler.CHANNEL.sendToServer(new AiConfigSyncPayload(language, configs, bindings));
    }
}
