package sunthin.smarter_little_maid.client;

import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ScreenEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import sunthin.smarter_little_maid.Smarter_little_maid;
import sunthin.smarter_little_maid.config.AiConfigManager;

/**
 * 私聊功能开启时，按下聊天键（t）打开聊天栏会自动预填 /msgmaid 命令。
 * 按下 / 打开命令输入时 input 为 "/"（非空），不会被覆盖。
 */
@Mod.EventBusSubscriber(modid = Smarter_little_maid.MODID, value = Dist.CLIENT)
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
        // ChatScreen.input 是 protected，这里直接遍历子控件找到那个输入框（避免 access transformer 依赖）
        for (GuiEventListener child : chatScreen.children()) {
            if (child instanceof EditBox editBox && editBox.getValue().isEmpty()) {
                editBox.setValue(PREFIX);
                break;
            }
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
