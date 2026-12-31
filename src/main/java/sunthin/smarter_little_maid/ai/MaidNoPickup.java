package sunthin.smarter_little_maid.ai;

import com.github.tartaricacid.touhoulittlemaid.api.event.MaidPickupEvent;
import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import sunthin.smarter_little_maid.Smarter_little_maid;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 女仆丢东西后，短暂（5 秒）禁止她拾取物品，避免她刚丢出去又抢回来、和主人抢。
 */
@Mod.EventBusSubscriber(modid = Smarter_little_maid.MODID)
public final class MaidNoPickup {

    private static final long NO_PICKUP_TICKS = 20 * 5;

    private static final Map<UUID, Long> UNTIL = new ConcurrentHashMap<>();

    private MaidNoPickup() {
    }

    /** 丢东西后调用：接下来 5 秒不拾物。 */
    public static void mark(EntityMaid maid) {
        UNTIL.put(maid.getUUID(), maid.level().getGameTime() + NO_PICKUP_TICKS);
    }

    @SubscribeEvent
    public static void onPickupPre(MaidPickupEvent.ItemResultPre event) {
        EntityMaid maid = event.getMaid();
        if (maid.level().isClientSide) {
            return;
        }
        Long until = UNTIL.get(maid.getUUID());
        if (until == null) {
            return;
        }
        if (maid.level().getGameTime() < until) {
            event.setCanceled(true);
        } else {
            UNTIL.remove(maid.getUUID()); // 已过期，清理
        }
    }
}
