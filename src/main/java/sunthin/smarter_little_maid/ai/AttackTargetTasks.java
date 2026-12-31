package sunthin.smarter_little_maid.ai;

import com.github.tartaricacid.touhoulittlemaid.ai.manager.entity.LLMCallback;
import com.github.tartaricacid.touhoulittlemaid.api.task.IMaidTask;
import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import sunthin.smarter_little_maid.Smarter_little_maid;

import java.util.Iterator;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 自定义攻击：自己寻路追目标 + 近战挥刀，目标死亡/超时后切回原任务。
 * 不依赖前置 TaskAttack 的敌对过滤和传感器范围。
 */
@Mod.EventBusSubscriber(modid = Smarter_little_maid.MODID)
public final class AttackTargetTasks {

    private static final long TIMEOUT_TICKS = 20 * 30;

    private static final Map<UUID, Pending> PENDING = new ConcurrentHashMap<>();
    private static final Map<UUID, Long> LAST_ATTACK = new ConcurrentHashMap<>();

    private AttackTargetTasks() {
    }

    static void add(EntityMaid maid, IMaidTask originalTask, LivingEntity target, LLMCallback callback,
                    String toolId, CompletableFuture<LLMCallback> future) {
        PENDING.put(maid.getUUID(), new Pending(maid, originalTask, target, callback, toolId, future,
                maid.level().getGameTime() + TIMEOUT_TICKS));
    }

    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }
        if (PENDING.isEmpty()) {
            return;
        }
        Iterator<Map.Entry<UUID, Pending>> it = PENDING.entrySet().iterator();
        while (it.hasNext()) {
            Pending p = it.next().getValue();
            EntityMaid maid = p.maid();
            LivingEntity target = p.target();

            if (maid.isRemoved() || !maid.isAlive()) {
                it.remove();
                LAST_ATTACK.remove(maid.getUUID());
                p.future().complete(p.callback().addToolResult("Maid is gone", p.toolId()));
                continue;
            }
            if (target.isRemoved() || !target.isAlive()) {
                it.remove();
                LAST_ATTACK.remove(maid.getUUID());
                maid.setTask(p.originalTask());
                p.future().complete(p.callback().addToolResult("Killed " + target.getName().getString(), p.toolId()));
                continue;
            }
            if (maid.level().getGameTime() > p.deadline()) {
                it.remove();
                LAST_ATTACK.remove(maid.getUUID());
                maid.setTask(p.originalTask());
                p.future().complete(p.callback().addToolResult("Could not kill " + target.getName().getString() + " in time", p.toolId()));
                continue;
            }

            // 面向目标
            maid.getLookControl().setLookAt(target);

            if (maid.isWithinMeleeAttackRange(target)) {
                long now = maid.level().getGameTime();
                Long last = LAST_ATTACK.get(maid.getUUID());
                long cooldown = attackCooldownTicks(maid);
                if (last == null || now - last >= cooldown) {
                    maid.swing(InteractionHand.MAIN_HAND);
                    maid.doHurtTarget(target);
                    LAST_ATTACK.put(maid.getUUID(), now);
                }
            } else if (maid.getNavigation().isDone()) {
                maid.getNavigation().moveTo(target.getX(), target.getY(), target.getZ(), MaidToolHelper.MOVE_SPEED);
            }
        }
    }

    private static long attackCooldownTicks(EntityMaid maid) {
        double attackSpeed = maid.getAttributeValue(Attributes.ATTACK_SPEED);
        if (attackSpeed > 0) {
            return Math.max(1, (long) (20.0 / attackSpeed));
        }
        return 20;
    }

    private record Pending(EntityMaid maid, IMaidTask originalTask, LivingEntity target, LLMCallback callback,
                           String toolId, CompletableFuture<LLMCallback> future, long deadline) {
    }
}
