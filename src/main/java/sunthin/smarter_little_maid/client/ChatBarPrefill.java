package sunthin.smarter_little_maid.client;

import net.minecraft.client.gui.screens.ChatScreen;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ScreenEvent;
import sunthin.smarter_little_maid.Smarter_little_maid;
import sunthin.smarter_little_maid.config.AiConfigManager;

/**
 * 私聊功能开启时，按下聊天键（t）打开聊天栏会自动预填 /msgmaid 命令。
 * 按下 / 打开命令输入时 input 为 "/"（非空），不会被覆盖。
 */
@EventBusSubscriber(modid = Smarter_little_maid.MODID, value = Dist.CLIENT)
public final class ChatBarPrefill {

    private static final String PREFIX = "/msgmaid ";

    private ChatBarPrefill() {
    }

    @SubscribeEvent
    public static void onScreenInit(ScreenEvent.Init.Post event) {
        if (!(event.getScreen() instanceof ChatScreen chatScreen)) {
            return;
        }
        if (!isPrivateChatEnabled()) {
            return;
        }
        if (chatScreen.input.getValue().isEmpty()) {
            chatScreen.input.setValue(PREFIX);
        }
    }

    /** 任一 AI 配置开启了私聊功能，就预填。 */
    private static boolean isPrivateChatEnabled() {
        for (String name : AiConfigManager.listNames()) {
            if (AiConfigManager.load(name).privateChat) {
                return true;
            }
        }
        return false;
    }
}
