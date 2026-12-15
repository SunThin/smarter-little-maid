package sunthin.smarter_little_maid.event;

import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import sunthin.smarter_little_maid.Smarter_little_maid;
import sunthin.smarter_little_maid.data.MaidUuid;

/**
 * 在女仆首次进入世界时（服务端）为其生成唯一标识 UUID。
 */
@EventBusSubscriber(modid = Smarter_little_maid.MODID)
public final class MaidUuidEvents {

    private MaidUuidEvents() {
    }

    @SubscribeEvent
    public static void onEntityJoinLevel(EntityJoinLevelEvent event) {
        if (event.getEntity() instanceof EntityMaid maid && !maid.level().isClientSide) {
            MaidUuid.getOrCreate(maid);
        }
    }
}
