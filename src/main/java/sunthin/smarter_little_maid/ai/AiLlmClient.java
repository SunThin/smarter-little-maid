package sunthin.smarter_little_maid.ai;

import com.github.tartaricacid.touhoulittlemaid.ai.agent.tool.ITool;
import com.github.tartaricacid.touhoulittlemaid.ai.agent.tool.ToolRegister;
import com.github.tartaricacid.touhoulittlemaid.ai.manager.entity.LLMCallback;
import com.github.tartaricacid.touhoulittlemaid.ai.manager.response.ResponseChat;
import com.github.tartaricacid.touhoulittlemaid.ai.service.Client;
import com.github.tartaricacid.touhoulittlemaid.ai.service.ErrorCode;
import com.github.tartaricacid.touhoulittlemaid.ai.service.function.schema.FunctionTool;
import com.github.tartaricacid.touhoulittlemaid.ai.service.function.schema.parameter.ObjectParameter;
import com.github.tartaricacid.touhoulittlemaid.ai.service.function.schema.parameter.Parameter;
import com.github.tartaricacid.touhoulittlemaid.ai.service.llm.LLMClient;
import com.github.tartaricacid.touhoulittlemaid.ai.service.llm.LLMMessage;
import com.github.tartaricacid.touhoulittlemaid.ai.service.llm.openai.request.ChatCompletion;
import com.github.tartaricacid.touhoulittlemaid.ai.service.llm.openai.request.ResponseFormat;
import com.github.tartaricacid.touhoulittlemaid.ai.service.llm.openai.response.ChatCompletionResponse;
import com.github.tartaricacid.touhoulittlemaid.ai.service.llm.openai.response.Message;
import com.github.tartaricacid.touhoulittlemaid.ai.service.llm.openai.response.Usage;
import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;
import com.google.common.net.HttpHeaders;
import com.google.common.net.MediaType;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;

/**
 * 我们自己的 OpenAI 兼容 LLM 客户端：用配置里填的地址/密钥/模型直接调 LLM，
 * 复用前置的 {@link ChatCompletion}/{@link ChatCompletionResponse}/{@link LLMCallback} 等协议类。
 * 同时把前置注册的工具（{@link ToolRegister}）加进请求，支持工具调用（行为）。
 */
public class AiLlmClient implements LLMClient {

    private static final HttpClient HTTP = HttpClient.newHttpClient();
    private static final Duration TIMEOUT = Duration.ofSeconds(60);

    private final String url;
    private final String apiKey;
    private final String model;

    public AiLlmClient(String url, String apiKey, String model) {
        this.url = url;
        this.apiKey = apiKey;
        this.model = model;
    }

    @Override
    public void chat(LLMCallback callback) {
        EntityMaid maid = callback.getMaid();
        ChatCompletion completion = ChatCompletion.create().model(model).setResponseFormat(ResponseFormat.text());
        // 历史压缩 / 记忆落盘可能把 tool 消息弄成孤立的（前面没有带 tool_calls 的 assistant），
        // 直接发送会被 LLM 以 400 拒绝，这里跳过这些孤立的 tool 消息。
        boolean inToolGroup = false;
        for (LLMMessage message : callback.getMessages()) {
            switch (message.role()) {
                case USER -> {
                    inToolGroup = false;
                    completion.userChat(message.message());
                }
                case ASSISTANT -> {
                    boolean hasToolCalls = message.toolCalls() != null && !message.toolCalls().isEmpty();
                    inToolGroup = hasToolCalls;
                    completion.assistantChat(message.message(), message.toolCalls());
                }
                case SYSTEM -> {
                    inToolGroup = false;
                    completion.systemChat(message.message());
                }
                case TOOL -> {
                    if (inToolGroup) {
                        completion.toolChat(message.message(), message.toolCallId());
                    }
                }
                default -> {
                    inToolGroup = false;
                    completion.systemChat(message.message());
                }
            }
        }

        // 添加工具（复用前置注册的 ITool，比如跟随/坐下/换工作等）
        if (callback.needAddTools) {
            for (var entry : ToolRegister.getAllTools().entrySet()) {
                ITool<?> tool = entry.getValue();
                if (tool == null || !tool.trigger(maid, completion)) {
                    continue;
                }
                String summary = tool.summary(maid);
                ObjectParameter root = ObjectParameter.create();
                Parameter parameter = tool.parameters(root, maid);
                completion.addTool(FunctionTool.create()
                        .setName(entry.getKey())
                        .setDescription(summary)
                        .setParameters(parameter)
                        .build());
            }
        }

        HttpRequest request = HttpRequest.newBuilder()
                .header(HttpHeaders.CONTENT_TYPE, MediaType.JSON_UTF_8.toString())
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + apiKey)
                .POST(HttpRequest.BodyPublishers.ofString(Client.GSON.toJson(completion)))
                .timeout(TIMEOUT)
                .uri(URI.create(url))
                .build();

        HTTP.sendAsync(request, HttpResponse.BodyHandlers.ofString())
                .whenComplete((response, throwable) -> handle(callback, response, throwable, request));
    }

    private void handle(LLMCallback callback, HttpResponse<String> response, Throwable throwable, HttpRequest request) {
        this.<ChatCompletionResponse>handleResponse(callback, response, throwable, request, chat -> {
            Usage usage = chat.getUsage();
            if (usage != null && usage.getTotalTokens() > 0 && callback.shouldCacheTokenUsage()) {
                callback.getMaid().getAiChatManager().setLastChatTokenUsage(usage.getTotalTokens());
            }
            Message firstChoice = chat.getFirstChoice();
            if (firstChoice == null) {
                callback.onFailure(request, new Throwable("No Choice Found"), ErrorCode.CHAT_CHOICE_IS_EMPTY);
                return;
            }
            if (firstChoice.hasToolCall()) {
                callback.onFunctionCall(firstChoice, this);
            } else {
                String content = firstChoice.getContent();
                callback.onSuccess(new ResponseChat(content == null ? "" : content));
            }
        }, ChatCompletionResponse.class);
    }
}
