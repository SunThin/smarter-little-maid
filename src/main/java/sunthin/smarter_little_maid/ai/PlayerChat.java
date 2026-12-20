package sunthin.smarter_little_maid.ai;

import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.AABB;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.ServerChatEvent;
import sunthin.smarter_little_maid.Smarter_little_maid;
import sunthin.smarter_little_maid.config.AiConfigData;
import sunthin.smarter_little_maid.config.AiConfigRegistry;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 与其它玩家聊天：玩家在聊天栏发言时，附近女仆应答。
 * 仅女仆被呼叫模式下，被叫到名字后 3 分钟内持续参与，超时未再被叫到则停止。
 */
@EventBusSubscriber(modid = Smarter_little_maid.MODID)
public final class PlayerChat {

    private static final String FEATURE = "player";
    private static final double SEARCH_RADIUS = 1024.0;
    private static final double CHAT_DISTANCE = 1024.0;
    private static final int COOLDOWN_SECONDS = 8;
    private static final long CALLED_WINDOW_MS = 3 * 60 * 1000L;

    /** 女仆 UUID → 最近被叫到名字的时间（毫秒） */
    private static final Map<UUID, Long> LAST_CALLED = new ConcurrentHashMap<>();

    private PlayerChat() {
    }

    @SubscribeEvent
    public static void onServerChat(ServerChatEvent event) {
        ServerPlayer player = event.getPlayer();
        String raw = event.getRawText();
        AABB area = player.getBoundingBox().inflate(SEARCH_RADIUS);
        List<EntityMaid> maids = player.level().getEntitiesOfClass(EntityMaid.class, area, EntityMaid::isAlive);

        for (EntityMaid maid : maids) {
            AiConfigData config = AiConfigRegistry.resolve(maid);
            if (config == null || !config.aiChatEnabled) {
                continue;
            }
            boolean isOwner = player.getUUID().equals(maid.getOwnerUUID());
            if (!isOwner && !config.chatWithPlayers) {
                continue; // 非主人，且没开「与其他玩家聊天」→ 不应答
            }
            if (!AutoChatCooldown.ready(FEATURE, maid.getUUID())) {
                continue;
            }
            if (player.distanceToSqr(maid) > CHAT_DISTANCE * CHAT_DISTANCE) {
                continue;
            }
            if (isOwner) {
                // 主人：叫名字（私聊关闭时，只有说出对女仆的称呼才回复）
                if (config.callByName && !config.privateChat && !isCalledByAddress(raw, config)) {
                    continue;
                }
                // 测量模式指令：主人聊天栏关键字指挥女仆测距（命中则直接触发行为，不再喂 LLM）
                if (config.maidMeasure && SurveyingManager.handleCommand(maid, player, raw)) {
                    continue;
                }
            } else {
                // 非主人：仅女仆被呼叫
                if (config.onlyWhenCalled) {
                    boolean called = isCalled(raw, maid, config);
                    if (called) {
                        LAST_CALLED.put(maid.getUUID(), System.currentTimeMillis());
                    } else {
                        Long last = LAST_CALLED.get(maid.getUUID());
                        if (last == null || System.currentTimeMillis() - last > CALLED_WINDOW_MS) {
                            continue; // 超过 3 分钟没被叫到，不参与
                        }
                    }
                }
            }
            AutoChatCooldown.mark(FEATURE, maid.getUUID(), COOLDOWN_SECONDS);
            MaidChatRouter.send(maid, "（玩家「" + player.getName().getString() + "」说：）" + raw, ChatRoute.BROADCAST);
        }
    }

    private static boolean isCalled(String raw, EntityMaid maid, AiConfigData config) {
        String lower = raw.toLowerCase(Locale.ROOT);
        if (lower.contains(maid.getName().getString().toLowerCase(Locale.ROOT))) {
            return true;
        }
        if (config.maidName != null && !config.maidName.isBlank()
                && lower.contains(config.maidName.toLowerCase(Locale.ROOT))) {
            return true;
        }
        return config.addressMaid != null && !config.addressMaid.isBlank()
                && lower.contains(config.addressMaid.toLowerCase(Locale.ROOT));
    }

    private static boolean isCalledByAddress(String raw, AiConfigData config) {
        if (config.addressMaid == null || config.addressMaid.isBlank()) {
            return false;
        }
        return raw.toLowerCase(Locale.ROOT).contains(config.addressMaid.toLowerCase(Locale.ROOT));
    }
}
