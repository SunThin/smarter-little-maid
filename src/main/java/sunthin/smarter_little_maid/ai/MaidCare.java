package sunthin.smarter_little_maid.ai;

import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import sunthin.smarter_little_maid.Smarter_little_maid;
import sunthin.smarter_little_maid.config.AiConfigData;
import sunthin.smarter_little_maid.config.AiConfigRegistry;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 女仆关怀：玩家死亡时，主人的女仆表示担忧（主动聊天），其他玩家的女仆在公共聊天嘲讽（女仆关怀）。
 */
@EventBusSubscriber(modid = Smarter_little_maid.MODID)
public final class MaidCare {

    private static final double DETECT_RADIUS = 32.0;
    /** 同一玩家短时间内重复死亡去重（防止死亡事件重复触发导致担忧说两次） */
    private static final Map<UUID, Long> RECENT_DEATHS = new ConcurrentHashMap<>();
    private static final long DEDUP_WINDOW_MS = 5000;

    private MaidCare() {
    }

    @SubscribeEvent
    public static void onLivingDeath(LivingDeathEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer deadPlayer)) {
            return;
        }
        if (deadPlayer.level().isClientSide) {
            return;
        }
        long now = System.currentTimeMillis();
        RECENT_DEATHS.entrySet().removeIf(e -> now - e.getValue() > DEDUP_WINDOW_MS);
        Long prev = RECENT_DEATHS.put(deadPlayer.getUUID(), now);
        if (prev != null && now - prev < DEDUP_WINDOW_MS) {
            return; // 刚处理过这个玩家的死亡，跳过（去重）
        }
        List<EntityMaid> maids = deadPlayer.level().getEntitiesOfClass(
                EntityMaid.class, deadPlayer.getBoundingBox().inflate(DETECT_RADIUS), EntityMaid::isAlive);

        String deadName = deadPlayer.getName().getString();
        for (EntityMaid maid : maids) {
            AiConfigData config = AiConfigRegistry.resolve(maid);
            if (config == null || !config.aiChatEnabled) {
                continue;
            }
            UUID ownerId = maid.getOwnerUUID();
            boolean isOwner = ownerId != null && ownerId.equals(deadPlayer.getUUID());
            if (isOwner) {
                if (config.proactiveChat) {
                    ChatRoute route = config.privateChat ? ChatRoute.PRIVATE : ChatRoute.BROADCAST;
                    MaidChatRouter.send(maid,
                            "（系统：你的主人「" + deadName + "」刚刚死亡了，请表示一下担忧。只输出你要说的话本身。）",
                            route);
                }
            } else {
                if (config.maidCare) {
                    MaidChatRouter.send(maid,
                            "（系统：玩家「" + deadName + "」刚刚死亡了，请你在公共聊天中嘲讽他一句，语气要挖苦、幸灾乐祸，不要安慰或哀悼。嘲讽内容优先用对话倾向里的约定，没有约定就自己简短地嘲讽。只输出嘲讽的话本身。）",
                            ChatRoute.BROADCAST);
                }
            }
        }
    }
}
