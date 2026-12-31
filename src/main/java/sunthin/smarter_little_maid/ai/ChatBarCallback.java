package sunthin.smarter_little_maid.ai;

import com.github.tartaricacid.touhoulittlemaid.ai.manager.entity.LLMCallback;
import com.github.tartaricacid.touhoulittlemaid.ai.manager.entity.MaidAIChatManager;
import com.github.tartaricacid.touhoulittlemaid.ai.manager.response.ResponseChat;
import com.github.tartaricacid.touhoulittlemaid.ai.service.llm.LLMMessage;
import com.github.tartaricacid.touhoulittlemaid.entity.chatbubble.implement.TextChatBubbleData;
import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import org.jetbrains.annotations.Nullable;
import sunthin.smarter_little_maid.config.AiConfigRegistry;
import sunthin.smarter_little_maid.network.NetworkHandler;

import java.net.http.HttpRequest;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;

/**
 * 在前置默认回复行为（写历史 + 头顶气泡 + 主人聊天栏灰字）基础上，
 * 额外把回复广播到聊天栏（全体 / 附近玩家），名字用配置里的「女仆名称」。
 * 可选 {@code onReply} 在拿到回复文本后回调（供女仆间对话接力用）；
 * 可选 {@code extraRecipient} / {@code extraMaidName} 用于「女仆对女仆」的投递。
 */
public class ChatBarCallback extends LLMCallback {

    private static final double NEARBY_DISTANCE = 12.0;

    private final ChatRoute route;
    @Nullable
    private final Consumer<String> onReply;
    @Nullable
    private final UUID extraRecipient;
    @Nullable
    private final String extraMaidName;

    public ChatBarCallback(MaidAIChatManager chatManager, List<LLMMessage> messages, ChatRoute route,
                           @Nullable Consumer<String> onReply, @Nullable UUID extraRecipient, @Nullable String extraMaidName) {
        super(chatManager, messages);
        this.route = route;
        this.onReply = onReply;
        this.extraRecipient = extraRecipient;
        this.extraMaidName = extraMaidName;
    }

    @Override
    public void onSuccess(ResponseChat responseChat) {
        String text = responseChat.getChatText();
        if (text == null || text.isBlank()) {
            return;
        }
        log("[回复] 女仆=" + AiConfigRegistry.displayName(getMaid())
                + " tokens=" + getChatManager().getLastChatTokenUsage()
                + " 文本=" + text);
        runOnServerThread(() -> {
            deliver(responseChat, text);
            if (onReply != null) {
                onReply.accept(text);
            }
        });
    }

    @Override
    public void onFailure(HttpRequest request, Throwable throwable, int errorCode) {
        super.onFailure(request, throwable, errorCode);
        log("[错误] 女仆=" + AiConfigRegistry.displayName(getMaid())
                + " HTTP=" + errorCode
                + " " + (throwable != null ? String.valueOf(throwable.getMessage()) : ""));
    }

    private void log(String content) {
        String configName = AiConfigRegistry.resolveConfigName(getMaid());
        if (configName != null) {
            NetworkHandler.sendRunLog(getMaid(), configName, content);
        }
    }

    /**
     * 统一投递：自己写历史 + 换气泡 + 发消息。
     * 投递归属只看对话意图（extraMaidName / extraRecipient）。
     */
    private void deliver(ResponseChat responseChat, String text) {
        EntityMaid maid = getMaid();
        getChatManager().addAssistantHistory(responseChat.toString());
        maid.getChatBubbleManager().removeChatBubble(getWaitingChatBubbleId());
        maid.getChatBubbleManager().addChatBubble(TextChatBubbleData.type2(Component.literal(text)));

        if (!(maid.level() instanceof ServerLevel level)) {
            return;
        }
        Component display = Component.literal(AiConfigRegistry.displayName(maid));

        if (route == ChatRoute.PRIVATE) {
            Component msg;
            if (extraMaidName != null && !extraMaidName.isBlank()) {
                // 女仆对女仆：对 xx 小声说（两个不同主人时，双方主人都收到这一条）
                msg = Component.translatable("chat.smarter_little_maid.private_maid",
                        display, Component.literal(extraMaidName), Component.literal(text))
                        .withStyle(ChatFormatting.GRAY);
            } else {
                // 女仆对主人：对你小声说
                msg = Component.translatable("chat.smarter_little_maid.private",
                        display, Component.literal(text))
                        .withStyle(ChatFormatting.GRAY);
            }
            UUID ownerId = maid.getOwnerUUID();
            Set<UUID> sent = new HashSet<>();
            if (ownerId != null) {
                ServerPlayer owner = level.getServer().getPlayerList().getPlayer(ownerId);
                if (owner != null) {
                    owner.sendSystemMessage(msg);
                    sent.add(ownerId);
                }
            }
            if (extraRecipient != null && !extraRecipient.equals(ownerId) && !sent.contains(extraRecipient)) {
                ServerPlayer extra = level.getServer().getPlayerList().getPlayer(extraRecipient);
                if (extra != null && extra.level() == level) {
                    extra.sendSystemMessage(msg);
                }
            }
            return;
        }

        // 非私聊：主人灰字（用女仆名称）
        MutableComponent ownerMsg = Component.literal("<")
                .append(display)
                .append("> ")
                .append(text)
                .withStyle(ChatFormatting.GRAY);
        UUID ownerId = maid.getOwnerUUID();
        if (ownerId != null) {
            ServerPlayer owner = level.getServer().getPlayerList().getPlayer(ownerId);
            if (owner != null) {
                owner.sendSystemMessage(ownerMsg);
            }
        }
        if (route != ChatRoute.OWNER_ONLY) {
            broadcast(text);
        }
    }

    private void broadcast(String text) {
        EntityMaid maid = getMaid();
        if (!(maid.level() instanceof ServerLevel level)) {
            return;
        }
        MutableComponent msg = Component.literal("<")
                .append(AiConfigRegistry.displayName(maid))
                .append("> ")
                .append(text)
                .withStyle(ChatFormatting.GRAY);

        UUID ownerId = maid.getOwnerUUID();
        Set<UUID> sent = new HashSet<>();
        for (ServerPlayer player : level.getServer().getPlayerList().getPlayers()) {
            if (player.getUUID().equals(ownerId)) {
                continue; // 主人已在 deliver 里收到灰字，避免重复
            }
            boolean deliver;
            if (route == ChatRoute.BROADCAST) {
                deliver = true;
            } else {
                deliver = player.level() == level && player.distanceToSqr(maid) <= NEARBY_DISTANCE * NEARBY_DISTANCE;
            }
            if (deliver) {
                player.sendSystemMessage(msg);
                sent.add(player.getUUID());
            }
        }
        // 额外接收者（另一只女仆的主人）无论距离都收到
        if (extraRecipient != null && !extraRecipient.equals(ownerId) && !sent.contains(extraRecipient)) {
            ServerPlayer extra = level.getServer().getPlayerList().getPlayer(extraRecipient);
            if (extra != null && extra.level() == level) {
                extra.sendSystemMessage(msg);
            }
        }
    }
}
