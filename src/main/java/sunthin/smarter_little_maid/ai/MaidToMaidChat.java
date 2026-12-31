package sunthin.smarter_little_maid.ai;

import com.github.tartaricacid.touhoulittlemaid.api.event.MaidTickEvent;
import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import sunthin.smarter_little_maid.Smarter_little_maid;
import sunthin.smarter_little_maid.config.AiConfigData;
import sunthin.smarter_little_maid.config.AiConfigRegistry;

import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 与其它女仆聊天：两只都启用该功能的女仆靠近时，互相有来有回地聊几句。
 * 每句话之间间隔几秒；同一对女仆两次交谈之间按配置冷却（默认 3 分钟，跟不同女仆聊是独立的冷却）。
 */
@Mod.EventBusSubscriber(modid = Smarter_little_maid.MODID)
public final class MaidToMaidChat {

    private static final double TALK_RADIUS = 4.0;
    /** 对话中每句话之间的间隔（刻，20 刻 = 1 秒） */
    private static final long TURN_DELAY_TICKS = 20 * 3;
    /** 总消息数（含首句），控制对话长度 */
    private static final int MAX_MESSAGES = 3;

    /** 女仆对（排序后的 UUID 对）→ 下次可交谈时间（毫秒） */
    private static final Map<String, Long> PAIR_COOLDOWN = new ConcurrentHashMap<>();
    /** 待触发的下一句（按女仆对隔离，避免同一女仆卷入多段对话时互相覆盖） */
    private static final Map<String, Pending> PENDING = new ConcurrentHashMap<>();

    private MaidToMaidChat() {
    }

    @SubscribeEvent
    public static void onMaidTick(MaidTickEvent event) {
        EntityMaid maid = event.getMaid();
        if (maid.level().isClientSide || !maid.isAlive()) {
            return;
        }
        if (maid.level().getGameTime() % 20 != 0) {
            return; // 每秒查一次
        }
        AiConfigData config = AiConfigRegistry.resolve(maid);
        if (config == null || !config.aiChatEnabled || !config.chatWithMaids) {
            return;
        }
        // 找附近一只「能聊」的其它女仆：跳过冷却中的女仆对，这样她还能找别的女仆聊
        EntityMaid other = findAvailableOtherMaid(maid, TALK_RADIUS);
        if (other == null) {
            return;
        }
        startConversation(maid, other);
    }

    /** 让 speaker 主动对 other 说第一句（检查配置 + 冷却 + 投递）。 */
    private static boolean startConversation(EntityMaid speaker, EntityMaid other) {
        AiConfigData config = AiConfigRegistry.resolve(speaker);
        if (config == null || !config.aiChatEnabled || !config.chatWithMaids) {
            return false;
        }
        AiConfigData otherConfig = AiConfigRegistry.resolve(other);
        if (otherConfig == null || !otherConfig.chatWithMaids) {
            return false;
        }
        String pair = pairKey(speaker, other);
        if (inCooldown(pair)) {
            return false;
        }
        markCooldown(config, pair);
        ChatRoute route = resolveRoute(config);
        String name = AiConfigRegistry.displayName(other);
        String clarify = ownerClarifyNote(speaker, other);
        MaidChatRouter.send(speaker,
                "你注意到身边有另一位女仆「" + name + "」，请主动对她说一句简短的话。请用「" + name
                        + "」称呼她，不要用你对主人的称呼。" + clarify + "只输出你要说的话本身。",
                route,
                reply -> scheduleRespond(other, speaker, reply, 1, route),
                ownerId(other),
                name);
        return true;
    }

    private static void scheduleRespond(EntityMaid speaker, EntityMaid other, String otherSaid,
                                        int messageCount, ChatRoute route) {
        PENDING.put(pairKey(speaker, other), new Pending(speaker, other, otherSaid, messageCount, route,
                speaker.level().getGameTime() + TURN_DELAY_TICKS));
    }

    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }
        if (PENDING.isEmpty()) {
            return;
        }
        Iterator<Map.Entry<String, Pending>> it = PENDING.entrySet().iterator();
        while (it.hasNext()) {
            Pending p = it.next().getValue();
            EntityMaid speaker = p.speaker();
            if (speaker.isRemoved() || !speaker.isAlive()) {
                it.remove();
                continue;
            }
            if (speaker.level().getGameTime() >= p.fireAt()) {
                it.remove();
                respond(speaker, p.other(), p.otherSaid(), p.messageCount(), p.route());
            }
        }
    }

    private static void respond(EntityMaid speaker, EntityMaid other, String otherSaid, int messageCount, ChatRoute route) {
        if (messageCount >= MAX_MESSAGES) {
            return;
        }
        String otherName = AiConfigRegistry.displayName(other);
        String clarify = ownerClarifyNote(speaker, other);
        String prompt = "女仆「" + otherName + "」对你说：「" + otherSaid
                + "」，请简短地回应她一句。请用「" + otherName + "」称呼她，不要用你对主人的称呼。" + clarify + "只输出你要说的话本身。";
        MaidChatRouter.send(speaker, prompt, route,
                reply -> scheduleRespond(other, speaker, reply, messageCount + 1, route),
                ownerId(other),
                AiConfigRegistry.displayName(other));
    }

    private static boolean inCooldown(String pair) {
        Long next = PAIR_COOLDOWN.get(pair);
        return next != null && System.currentTimeMillis() < next;
    }

    private static void markCooldown(AiConfigData config, String pair) {
        int intervalMinutes = config.chatIntervalMinutes > 0
                ? config.chatIntervalMinutes : AiConfigData.DEFAULT_CHAT_INTERVAL_MINUTES;
        PAIR_COOLDOWN.put(pair, System.currentTimeMillis() + intervalMinutes * 60L * 1000L);
    }

    private static ChatRoute resolveRoute(AiConfigData config) {
        if (config.privateChat) {
            return ChatRoute.PRIVATE;
        }
        return config.chatWithPlayers ? ChatRoute.BROADCAST : ChatRoute.NEARBY;
    }

    private static String pairKey(EntityMaid a, EntityMaid b) {
        UUID ua = a.getUUID();
        UUID ub = b.getUUID();
        return ua.compareTo(ub) < 0 ? ua + ":" + ub : ub + ":" + ua;
    }

    private static UUID ownerId(EntityMaid maid) {
        return maid.getOwnerUUID();
    }

    /** 两只女仆属于不同主人时，让说话方提到主人时带上主人名，避免两个主人都收到对话时分不清。 */
    private static String ownerClarifyNote(EntityMaid speaker, EntityMaid other) {
        UUID a = speaker.getOwnerUUID();
        UUID b = other.getOwnerUUID();
        if (a == null || b == null || a.equals(b)) {
            return ""; // 同一个主人（或无主人），不会混淆
        }
        if (speaker.getOwner() instanceof Player owner) {
            return "另外，你提到你的主人时，请在称呼后面加上主人名，例如「主人（" + owner.getName().getString()
                    + "）」，以免别人分不清你说的是哪位主人。";
        }
        return "";
    }

    /** 找附近一只「能聊」的其它女仆：跳过未启用该功能、处于冷却中的女仆对，以及 UUID 较大的一方。 */
    private static EntityMaid findAvailableOtherMaid(EntityMaid maid, double radius) {
        List<EntityMaid> others = maid.level().getEntitiesOfClass(
                EntityMaid.class,
                maid.getBoundingBox().inflate(radius),
                m -> m != maid && m.isAlive());
        others.sort(java.util.Comparator.comparingDouble(maid::distanceToSqr));
        for (EntityMaid other : others) {
            // 同一对女仆只允许 UUID 较小的一方主动开口，避免两只女仆同一秒互相打招呼各触发一轮对话
            if (maid.getUUID().compareTo(other.getUUID()) > 0) {
                continue;
            }
            AiConfigData otherConfig = AiConfigRegistry.resolve(other);
            if (otherConfig == null || !otherConfig.chatWithMaids) {
                continue;
            }
            if (inCooldown(pairKey(maid, other))) {
                continue;
            }
            return other;
        }
        return null;
    }

    private record Pending(EntityMaid speaker, EntityMaid other, String otherSaid,
                           int messageCount, ChatRoute route, long fireAt) {
    }
}
