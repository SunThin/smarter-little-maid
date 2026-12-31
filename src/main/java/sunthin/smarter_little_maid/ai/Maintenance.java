package sunthin.smarter_little_maid.ai;

import com.github.tartaricacid.touhoulittlemaid.ai.manager.entity.MaidAIChatManager;
import com.github.tartaricacid.touhoulittlemaid.ai.manager.entity.summary.HistorySummaryPrompts;
import com.github.tartaricacid.touhoulittlemaid.ai.service.llm.LLMMessage;
import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;
import com.github.tartaricacid.touhoulittlemaid.api.event.MaidTickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import sunthin.smarter_little_maid.Smarter_little_maid;
import sunthin.smarter_little_maid.config.AiConfigData;
import sunthin.smarter_little_maid.config.AiConfigField;
import sunthin.smarter_little_maid.config.AiConfigManager;
import sunthin.smarter_little_maid.config.AiConfigRegistry;
import sunthin.smarter_little_maid.config.ConfigBundle;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.StringJoiner;

/**
 * 后台维护：按配置的 token 阈值定时整理记忆（摘要压缩）+ 记忆落盘到 memory.md +
 * 人设演化 + 对话倾向记录（都写回配置）。
 */
@Mod.EventBusSubscriber(modid = Smarter_little_maid.MODID)
public final class Maintenance {

    /** 每 60 秒检查一次记忆是否需要压缩 */
    private static final long COMPACT_INTERVAL_TICKS = 20L * 60;
    /** 每 10 分钟检查一次人设/对话倾向演化 + 记忆落盘 */
    private static final long EVOLVE_INTERVAL_TICKS = 20L * 60 * 10;
    /** 压缩时保留最近 32 条，只压缩更旧的 */
    private static final int COMPRESS_KEEP_RECENT = 32;
    /** 至少 4 条可压缩才发起压缩 */
    private static final int COMPRESS_MIN_MESSAGES = 4;
    /** memory.md 里摘要与最近对话的分隔标记 */
    private static final String HISTORY_SEPARATOR = "--- 最近对话 ---";

    /** 历史压缩的系统提示词（压缩指令与前置保持一致） */
    private static final String SUMMARY_SYSTEM_PROMPT = """
            You compress old in-game maid chat history into a continuity summary.
            Merge the existing summary with the older messages into one concise result.
            Output plain text only, at most 12 short bullet lines.
            Focus on: long-term facts, player preferences, important outcomes, and unresolved topics.
            Omit greetings, small talk, and redundant details. Do not use markdown code fences.
            """;

    private static final String PERSONA_SYSTEM_PROMPT =
            "你是一个角色人设维护助手。用户会提供一位角色（女仆）的当前人设、最近的记忆摘要与最近对话。"
                    + "请据此输出一份更新后的人设文本：保留原有核心性格与说话风格，只追加或修正新的事实；"
                    + "称呼与语气保持与原人设一致。直接输出人设原文，不要任何解释或前缀。";

    private static final String DIALOGUE_TENDENCY_SYSTEM_PROMPT =
            "你是一个角色对话习惯维护助手。用户会提供一位角色（女仆）的当前对话倾向、最近的记忆摘要与最近对话。"
                    + "请据此输出更新后的对话倾向文本：提取玩家和女仆之间新达成的约定、称呼、说话习惯、禁忌等，"
                    + "保留原有内容，只追加或修正。直接输出对话倾向原文，不要任何解释或前缀。";

    private Maintenance() {
    }

    @SubscribeEvent
    public static void onMaidTick(MaidTickEvent event) {
        EntityMaid maid = event.getMaid();
        if (maid.level().isClientSide) {
            return;
        }
        long tick = maid.level().getGameTime();
        if (tick % COMPACT_INTERVAL_TICKS != 0 && tick % EVOLVE_INTERVAL_TICKS != 0) {
            return; // 没到维护时刻就不解析配置
        }
        ConfigBundle bundle = AiConfigRegistry.resolveBundle(maid);
        if (bundle == null || !bundle.config.aiChatEnabled) {
            return;
        }
        if (tick % COMPACT_INTERVAL_TICKS == 0) {
            compactMemory(maid, bundle.config);
        }
        if (tick % EVOLVE_INTERVAL_TICKS == 0) {
            String configName = AiConfigRegistry.resolveConfigName(maid);
            if (configName != null) {
                saveMemory(maid, configName);
                loadMemoryIfEmpty(maid, configName);
                evolvePersona(maid, bundle, configName);
                evolveDialogueTendency(maid, bundle, configName);
            }
        }
    }

    private static void compactMemory(EntityMaid maid, AiConfigData config) {
        MaidAIChatManager manager = maid.getAiChatManager();
        int compressCount = manager.getHistory().size() - COMPRESS_KEEP_RECENT;
        if (compressCount < COMPRESS_MIN_MESSAGES) {
            return; // 可压缩消息不足
        }
        if (manager.getLastChatTokenUsage() < config.historyTokenThreshold * 1024) {
            return; // 未达到我们配置的阈值
        }
        if (manager.historySummaryRunning) {
            return; // 已有压缩在进行
        }
        AiLlmClient client = MaidChatRouter.createClient(config);
        if (client == null) {
            return; // 没配 API 地址，无法压缩
        }
        List<LLMMessage> snapshot = snapshotOldestMessages(manager, compressCount);
        if (snapshot.isEmpty()) {
            return;
        }
        manager.historySummaryRunning = true;

        List<LLMMessage> messages = new ArrayList<>();
        messages.add(LLMMessage.systemChat(maid, SUMMARY_SYSTEM_PROMPT));
        messages.add(LLMMessage.userChat(maid, buildSummaryRequest(manager, snapshot)));

        SummaryCompactionCallback callback = new SummaryCompactionCallback(manager, messages, snapshot);
        callback.needAddTools = false;
        client.chat(callback);
    }

    /** 取历史里最旧的 {@code count} 条消息（descendingIterator 从旧到新）。 */
    private static List<LLMMessage> snapshotOldestMessages(MaidAIChatManager manager, int count) {
        List<LLMMessage> result = new ArrayList<>();
        Iterator<LLMMessage> it = manager.getHistory().getDeque().descendingIterator();
        while (it.hasNext() && result.size() < count) {
            result.add(it.next());
        }
        return result;
    }

    /** 拼「已有摘要 + 待压缩旧消息」的请求正文。 */
    private static String buildSummaryRequest(MaidAIChatManager manager, List<LLMMessage> snapshot) {
        String previous = manager.hasCompressedSummary() ? manager.getCompressedSummary() : "[NONE]";
        StringJoiner joiner = new StringJoiner("\n");
        for (LLMMessage message : snapshot) {
            joiner.add(HistorySummaryPrompts.buildSummaryEntry(message));
        }
        String body = joiner.length() > 0 ? joiner.toString() : "[NONE]";
        return "Existing summary:\n" + previous + "\n\nOlder messages to compress:\n" + body;
    }

    private static void saveMemory(EntityMaid maid, String configName) {
        MaidAIChatManager manager = maid.getAiChatManager();
        String summary = manager.getCompressedSummary();
        String history = recentHistory(manager, 50);
        boolean hasSummary = summary != null && !summary.isBlank();
        boolean hasHistory = !history.isBlank();
        if (!hasSummary && !hasHistory) {
            return; // 没有记忆，不写空文件
        }
        StringBuilder sb = new StringBuilder();
        if (hasSummary) {
            sb.append(summary);
        }
        sb.append("\n\n").append(HISTORY_SEPARATOR).append("\n").append(history);
        AiConfigManager.saveText(configName, AiConfigManager.MEMORY_FILE, sb.toString().trim());
    }

    /** 强制同步：用女仆当前绑定的 AI 配置里的 memory.md 覆盖女仆 NBT 记忆。 */
    public static void syncMemory(EntityMaid maid) {
        String configName = AiConfigRegistry.resolveConfigName(maid);
        if (configName == null) {
            return;
        }
        forceLoadMemory(maid, configName);
    }

    private static void forceLoadMemory(EntityMaid maid, String configName) {
        MaidAIChatManager manager = maid.getAiChatManager();
        manager.clearAllChatMemory();
        String content = AiConfigManager.loadText(configName, AiConfigManager.MEMORY_FILE, "");
        if (content.isBlank()) {
            return;
        }
        int idx = content.indexOf(HISTORY_SEPARATOR);
        String summary = idx >= 0 ? content.substring(0, idx).trim() : content.trim();
        String history = idx >= 0 ? content.substring(idx + HISTORY_SEPARATOR.length()).trim() : "";
        if (!summary.isEmpty()) {
            manager.setCompressedSummary(summary);
        }
        for (String line : history.split("\n")) {
            LLMMessage message = parseHistoryLine(maid, line);
            if (message != null) {
                manager.getHistory().add(message);
            }
        }
    }

    private static void loadMemoryIfEmpty(EntityMaid maid, String configName) {
        MaidAIChatManager manager = maid.getAiChatManager();
        boolean hasMemory = (manager.getCompressedSummary() != null && !manager.getCompressedSummary().isBlank())
                || manager.getHistory().size() > 0;
        if (hasMemory) {
            return; // 已有记忆，不覆盖
        }
        String content = AiConfigManager.loadText(configName, AiConfigManager.MEMORY_FILE, "");
        if (content.isBlank()) {
            return;
        }
        int idx = content.indexOf(HISTORY_SEPARATOR);
        String summary = idx >= 0 ? content.substring(0, idx).trim() : content.trim();
        String history = idx >= 0 ? content.substring(idx + HISTORY_SEPARATOR.length()).trim() : "";
        if (!summary.isEmpty()) {
            manager.setCompressedSummary(summary);
        }
        for (String line : history.split("\n")) {
            LLMMessage message = parseHistoryLine(maid, line);
            if (message != null) {
                manager.getHistory().add(message);
            }
        }
    }

    private static LLMMessage parseHistoryLine(EntityMaid maid, String line) {
        line = line.trim();
        if (!line.startsWith("[") || !line.contains("] ")) {
            return null;
        }
        int close = line.indexOf("] ");
        String role = line.substring(1, close);
        String content = line.substring(close + 2);
        return switch (role) {
            case "主人" -> LLMMessage.userChat(maid, content);
            case "女仆" -> LLMMessage.assistantChat(maid, content);
            case "工具" -> LLMMessage.toolChat(maid, content, "");
            default -> LLMMessage.systemChat(maid, content);
        };
    }

    private static void evolvePersona(EntityMaid maid, ConfigBundle bundle, String configName) {
        MaidAIChatManager manager = maid.getAiChatManager();
        if (manager.getHistory().size() < 4) {
            return;
        }
        String current = bundle.persona;
        if (current == null || current.isBlank()) {
            return;
        }
        AiLlmClient client = MaidChatRouter.createClient(bundle.config);
        if (client == null) {
            return;
        }

        List<LLMMessage> messages = new ArrayList<>();
        messages.add(LLMMessage.systemChat(maid, PERSONA_SYSTEM_PROMPT));
        messages.add(LLMMessage.userChat(maid, buildEvolutionPrompt(current, manager)));

        ConfigTextEvolutionCallback callback =
                new ConfigTextEvolutionCallback(manager, messages, maid, bundle, configName, AiConfigField.PERSONA);
        callback.needAddTools = false;
        client.chat(callback);
    }

    private static void evolveDialogueTendency(EntityMaid maid, ConfigBundle bundle, String configName) {
        MaidAIChatManager manager = maid.getAiChatManager();
        if (manager.getHistory().size() < 4) {
            return;
        }
        AiLlmClient client = MaidChatRouter.createClient(bundle.config);
        if (client == null) {
            return;
        }

        List<LLMMessage> messages = new ArrayList<>();
        messages.add(LLMMessage.systemChat(maid, DIALOGUE_TENDENCY_SYSTEM_PROMPT));
        messages.add(LLMMessage.userChat(maid, buildTendencyPrompt(bundle.dialogueTendency, manager)));

        ConfigTextEvolutionCallback callback =
                new ConfigTextEvolutionCallback(manager, messages, maid, bundle, configName, AiConfigField.DIALOGUE_TENDENCY);
        callback.needAddTools = false;
        client.chat(callback);
    }

    private static String buildEvolutionPrompt(String current, MaidAIChatManager manager) {
        StringBuilder sb = new StringBuilder();
        sb.append("当前人设：\n").append(current).append("\n\n");

        String summary = manager.getCompressedSummary();
        if (summary != null && !summary.isBlank()) {
            sb.append("最近记忆摘要：\n").append(summary).append("\n\n");
        }
        sb.append("最近对话：\n").append(recentHistory(manager, 20)).append("\n\n");
        sb.append("请输出更新后的人设原文。");
        return sb.toString();
    }

    private static String buildTendencyPrompt(String current, MaidAIChatManager manager) {
        StringBuilder sb = new StringBuilder();
        sb.append("当前对话倾向：\n").append(current != null && !current.isBlank() ? current : "（暂无）").append("\n\n");

        String summary = manager.getCompressedSummary();
        if (summary != null && !summary.isBlank()) {
            sb.append("最近记忆摘要：\n").append(summary).append("\n\n");
        }
        sb.append("最近对话：\n").append(recentHistory(manager, 20)).append("\n\n");
        sb.append("请输出更新后的对话倾向原文。");
        return sb.toString();
    }

    private static String recentHistory(MaidAIChatManager manager, int limit) {
        List<LLMMessage> all = new ArrayList<>();
        manager.getHistory().getDeque().descendingIterator().forEachRemaining(all::add);
        int start = Math.max(0, all.size() - limit);
        StringBuilder sb = new StringBuilder();
        for (int i = start; i < all.size(); i++) {
            LLMMessage m = all.get(i);
            // 工具调用/结果是一次性的，不落盘，避免读回时丢失 tool_calls/tool_call_id 造成孤立
            if (m.toolCallId() != null || (m.toolCalls() != null && !m.toolCalls().isEmpty())) {
                continue;
            }
            sb.append('[').append(roleLabel(m)).append("] ").append(m.message()).append('\n');
        }
        return sb.toString();
    }

    private static String roleLabel(LLMMessage m) {
        return switch (m.role()) {
            case USER -> "主人";
            case ASSISTANT -> "女仆";
            case TOOL -> "工具";
            default -> "系统";
        };
    }
}
