package sunthin.smarter_little_maid.ai;

import com.github.tartaricacid.touhoulittlemaid.ai.manager.entity.LLMCallback;
import com.github.tartaricacid.touhoulittlemaid.ai.manager.entity.MaidAIChatManager;
import com.github.tartaricacid.touhoulittlemaid.ai.manager.response.ResponseChat;
import com.github.tartaricacid.touhoulittlemaid.ai.service.llm.LLMMessage;
import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.PacketDistributor;
import sunthin.smarter_little_maid.config.AiConfigField;
import sunthin.smarter_little_maid.config.ConfigBundle;
import sunthin.smarter_little_maid.network.ConfigTextUpdatePayload;
import sunthin.smarter_little_maid.network.NetworkHandler;

import java.util.List;

/**
 * 配置文本字段（人设/对话倾向）演化的回调：把 LLM 返回的新文本写回配置
 * （服务端注册表 + 客户端 .md 文件）。后台任务，不写聊天历史、不显示气泡。
 */
public class ConfigTextEvolutionCallback extends LLMCallback {

    private final EntityMaid maid;
    private final ConfigBundle bundle;
    private final String configName;
    private final AiConfigField field;

    public ConfigTextEvolutionCallback(MaidAIChatManager chatManager, List<LLMMessage> messages,
                                       EntityMaid maid, ConfigBundle bundle, String configName, AiConfigField field) {
        super(chatManager, messages, true); // subagents = true：不加气泡
        this.maid = maid;
        this.bundle = bundle;
        this.configName = configName;
        this.field = field;
    }

    @Override
    public void onSuccess(ResponseChat responseChat) {
        String evolved = responseChat.getChatText();
        if (evolved == null || evolved.isBlank()) {
            return;
        }
        String value = evolved.trim();
        runOnServerThread(() -> {
            switch (field) {
                case PERSONA -> bundle.persona = value;
                case DIALOGUE_TENDENCY -> bundle.dialogueTendency = value;
            }
            if (maid.getOwner() instanceof ServerPlayer owner) {
                NetworkHandler.CHANNEL.send(PacketDistributor.PLAYER.with(() -> owner),
                        new ConfigTextUpdatePayload(field, configName, value));
            }
        });
    }
}
