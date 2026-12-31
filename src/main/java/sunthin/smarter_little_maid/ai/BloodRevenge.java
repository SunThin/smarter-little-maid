package sunthin.smarter_little_maid.ai;

import com.github.tartaricacid.touhoulittlemaid.ai.service.llm.LLMMessage;
import com.github.tartaricacid.touhoulittlemaid.ai.service.llm.Role;
import com.github.tartaricacid.touhoulittlemaid.api.task.IMaidTask;
import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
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
 * 血债血偿：主人被生物杀死时，女仆切到攻击命令任务、追过去、近战时一击秒杀该生物。
 * 不杀玩家/女仆；主人复活（女仆被传送回主人身边）则放弃追杀并报告。
 */
@Mod.EventBusSubscriber(modid = Smarter_little_maid.MODID)
public final class BloodRevenge {

    private static final double DETECT_RADIUS = 32.0;
    private static final long TIMEOUT_TICKS = 20 * 60;
    /** 秒杀伤害：远超任何生物的满血 */
    private static final float REVENGE_DAMAGE = 1_000_000f;
    /** 复仇报告等待「担忧」回复落地的最长时间（超时兜底仍发） */
    private static final long PENDING_REPORT_TIMEOUT_MS = 30_000;

    private static final Map<UUID, RevengeTask> REVENGE = new ConcurrentHashMap<>();
    /** 复仇成功/放弃追杀的报告，先入队，等「担忧」的 LLM 回复落地后再发 */
    private static final Map<UUID, PendingReport> PENDING_REPORT = new ConcurrentHashMap<>();
    /** 同一玩家短时间内重复死亡去重 */
    private static final Map<UUID, Long> RECENT_DEATHS = new ConcurrentHashMap<>();
    private static final long DEDUP_WINDOW_MS = 5000;

    private BloodRevenge() {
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
        Entity source = event.getSource().getEntity();
        // 只追杀生物；不追杀玩家和女仆（避免「左脚踩右脚」）
        if (!(source instanceof LivingEntity killer) || killer instanceof Player || killer instanceof EntityMaid) {
            return;
        }
        List<EntityMaid> maids = deadPlayer.level().getEntitiesOfClass(
                EntityMaid.class, deadPlayer.getBoundingBox().inflate(DETECT_RADIUS), EntityMaid::isAlive);
        for (EntityMaid maid : maids) {
            if (!deadPlayer.getUUID().equals(maid.getOwnerUUID())) {
                continue;
            }
            if (maid.isSleeping()) {
                continue; // 女仆在睡觉，不触发复仇
            }
            AiConfigData config = AiConfigRegistry.resolve(maid);
            if (config == null || !config.bloodRevenge) {
                continue;
            }
            IMaidTask original = maid.getTask();
            maid.setTask(AttackCommandTask.INSTANCE);
            REVENGE.put(maid.getUUID(), new RevengeTask(maid, killer, original,
                    maid.level().getGameTime() + TIMEOUT_TICKS));
        }
    }

    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }
        flushPendingReports();
        if (REVENGE.isEmpty()) {
            return;
        }
        Iterator<Map.Entry<UUID, RevengeTask>> it = REVENGE.entrySet().iterator();
        while (it.hasNext()) {
            RevengeTask t = it.next().getValue();
            EntityMaid maid = t.maid();
            LivingEntity killer = t.killer();

            if (maid.isRemoved() || !maid.isAlive()) {
                it.remove();
                continue;
            }
            // 复仇成功：目标已死
            if (killer.isRemoved() || !killer.isAlive()) {
                it.remove();
                maid.setTask(t.originalTask());
                queueReport(maid,
                        "（系统：你的主人之前死亡时你已经表示过担忧了；现在杀死他的生物已经被你杀死了，你的复仇完成了。"
                                + "请说一句复仇完成、解气的话，不要重复担忧、不要安慰哀悼。只输出你要说的话本身。）");
                continue;
            }
            // 主人复活、且女仆被原模组传送回主人身边（离主人很近）→ 放弃追杀
            LivingEntity owner = maid.getOwner();
            if (owner != null && owner.isAlive() && maid.distanceToSqr(owner) < 8.0 * 8.0) {
                it.remove();
                maid.setTask(t.originalTask());
                queueReport(maid,
                        "（系统：你的主人复活了，你被传送回主人身边，放弃追杀。只输出你要说的话本身。）");
                continue;
            }
            // 超时
            if (maid.level().getGameTime() > t.deadline()) {
                it.remove();
                maid.setTask(t.originalTask());
                continue;
            }

            // 追过去 + 近战秒杀（走攻击流程，只是这一击秒杀）
            maid.getLookControl().setLookAt(killer);
            if (maid.isWithinMeleeAttackRange(killer)) {
                maid.swing(InteractionHand.MAIN_HAND);
                killer.hurt(killer.damageSources().mobAttack(maid), REVENGE_DAMAGE);
            } else if (maid.getNavigation().isDone()) {
                maid.getNavigation().moveTo(killer.getX(), killer.getY(), killer.getZ(), MaidToolHelper.MOVE_SPEED);
            }
        }
    }

    private static void report(EntityMaid maid, AiConfigData config, String prompt) {
        // 复仇的报告属于主动聊天，需要开「主动聊天」才发；aiChatEnabled 由 MaidChatRouter 内部把关
        if (config == null || !config.proactiveChat) {
            return;
        }
        ChatRoute route = config.privateChat ? ChatRoute.PRIVATE : ChatRoute.OWNER_ONLY;
        MaidChatRouter.send(maid, prompt, route);
    }

    /**
     * 复仇成功/放弃追杀的报告先入队，等「担忧」的 LLM 回复落地后再发。
     * 否则担忧的 user 消息还没等到 assistant 回复，复仇报告的 user 消息又追进历史，
     * 两条 user 连在一起，LLM 会把复仇报告也当成「主人死亡」的担忧来输出。
     */
    private static void queueReport(EntityMaid maid, String prompt) {
        PENDING_REPORT.put(maid.getUUID(),
                new PendingReport(maid, prompt, System.currentTimeMillis() + PENDING_REPORT_TIMEOUT_MS));
    }

    private static void flushPendingReports() {
        if (PENDING_REPORT.isEmpty()) {
            return;
        }
        Iterator<Map.Entry<UUID, PendingReport>> it = PENDING_REPORT.entrySet().iterator();
        while (it.hasNext()) {
            PendingReport pr = it.next().getValue();
            EntityMaid maid = pr.maid();
            if (maid.isRemoved() || !maid.isAlive()) {
                it.remove();
                continue;
            }
            // 历史为空或最新一条不是 user（之前的担忧已回复、没有进行中的请求），或超时兜底，就发报告
            if (readyToReport(maid) || System.currentTimeMillis() > pr.deadline()) {
                it.remove();
                report(maid, AiConfigRegistry.resolve(maid), pr.prompt());
            }
        }
    }

    /** 历史为空，或最新一条不是 user（没有「已发送但还没回复」的 user 消息）时才可发报告。 */
    private static boolean readyToReport(EntityMaid maid) {
        LLMMessage last = maid.getAiChatManager().getHistory().peek();
        return last == null || last.role() != Role.USER;
    }

    private record RevengeTask(EntityMaid maid, LivingEntity killer, IMaidTask originalTask, long deadline) {
    }

    private record PendingReport(EntityMaid maid, String prompt, long deadline) {
    }
}
