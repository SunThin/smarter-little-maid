package sunthin.smarter_little_maid.ai;

import com.github.tartaricacid.touhoulittlemaid.ai.manager.entity.LLMCallback;
import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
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
 * 异步「给物品」的待处理队列：女仆走到接收者（主人/女仆/玩家）身边后，再把物品丢出来。
 */
@Mod.EventBusSubscriber(modid = Smarter_little_maid.MODID)
public final class GiveItemPendingDrops {

    private static final double DROP_DISTANCE = 3.0;
    private static final long TIMEOUT_TICKS = 20 * 15;

    private static final Map<UUID, Pending> PENDING = new ConcurrentHashMap<>();

    private GiveItemPendingDrops() {
    }

    static void add(EntityMaid maid, LivingEntity recipient, ItemStack stack, LLMCallback callback,
                    String toolId, CompletableFuture<LLMCallback> future) {
        PENDING.put(maid.getUUID(), new Pending(maid, recipient, stack, callback, toolId, future,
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
            LivingEntity recipient = p.recipient();

            if (maid.isRemoved() || !maid.isAlive() || recipient.isRemoved() || !recipient.isAlive()) {
                it.remove();
                p.future().complete(p.callback().addToolResult("Could not deliver the item", p.toolId()));
                continue;
            }
            if (maid.level().getGameTime() > p.deadline()) {
                it.remove();
                p.future().complete(p.callback().addToolResult("Maid could not reach the recipient in time", p.toolId()));
                continue;
            }

            if (maid.distanceToSqr(recipient) <= DROP_DISTANCE * DROP_DISTANCE) {
                GiveItemTool.dropToward(maid, recipient, p.stack());
                it.remove();
                p.future().complete(p.callback().addToolResult(
                        "Dropped " + p.stack().getCount() + " " + p.stack().getDisplayName().getString(), p.toolId()));
                continue;
            }

            // 还没到，若路径已走完则重新寻路（比如接收者移动了）
            if (maid.getNavigation().isDone()) {
                maid.getNavigation().moveTo(recipient.getX(), recipient.getY(), recipient.getZ(), MaidToolHelper.MOVE_SPEED);
            }
        }
    }

    private record Pending(EntityMaid maid, LivingEntity recipient, ItemStack stack, LLMCallback callback,
                           String toolId, CompletableFuture<LLMCallback> future, long deadline) {
    }
}
