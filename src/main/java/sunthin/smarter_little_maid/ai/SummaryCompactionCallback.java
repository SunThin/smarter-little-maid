package sunthin.smarter_little_maid.ai;

import com.github.tartaricacid.touhoulittlemaid.ai.manager.entity.LLMCallback;
import com.github.tartaricacid.touhoulittlemaid.ai.manager.entity.MaidAIChatManager;
import com.github.tartaricacid.touhoulittlemaid.ai.manager.response.ResponseChat;
import com.github.tartaricacid.touhoulittlemaid.ai.service.llm.LLMMessage;

import java.net.http.HttpRequest;
import java.util.List;

/**
 * 记忆压缩（历史摘要）的回调：用我们自己的 {@link AiLlmClient} 压缩历史，
 * 成功后复用前置的 {@code completeHistorySummary} 落地摘要并清理已压缩的旧消息。
 * 后台任务，不写聊天历史、不显示气泡、不记录 token 用量。
 */
public class SummaryCompactionCallback extends LLMCallback {

    private final MaidAIChatManager manager;
    private final List<LLMMessage> snapshot;

    public SummaryCompactionCallback(MaidAIChatManager manager, List<LLMMessage> messages, List<LLMMessage> snapshot) {
        super(manager, messages, true); // subagents = true：不加等待气泡
        this.manager = manager;
        this.snapshot = snapshot;
    }

    @Override
    public boolean shouldCacheTokenUsage() {
        return false; // 压缩请求的 token 不算「上次聊天」用量
    }

    @Override
    public void onSuccess(ResponseChat response) {
        String summary = response.getChatText();
        runOnServerThread(() -> manager.getHistorySummaryManager().completeHistorySummary(summary, snapshot));
    }

    @Override
    public void onFailure(HttpRequest request, Throwable throwable, int errorCode) {
        runOnServerThread(() -> manager.getHistorySummaryManager().stopHistorySummary());
    }
}
