package sunthin.smarter_little_maid.ai;

import com.github.tartaricacid.touhoulittlemaid.api.event.MaidPickupEvent;
import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import sunthin.smarter_little_maid.Smarter_little_maid;
import sunthin.smarter_little_maid.config.AiConfigData;
import sunthin.smarter_little_maid.config.AiConfigRegistry;

/**
 * 女仆拾取到东西后，把物品名告诉 AI，由 AI 自己判断是否值得向主人报告。
 */
@Mod.EventBusSubscriber(modid = Smarter_little_maid.MODID)
public final class MaidPickupChat {

    private static final String FEATURE = "pickup";
    private static final int COOLDOWN_SECONDS = 15;

    private MaidPickupChat() {
    }

    @SubscribeEvent
    public static void onPickup(MaidPickupEvent.ItemResultPost event) {
        EntityMaid maid = event.getMaid();
        if (maid.level().isClientSide) {
            return;
        }
        ItemStack stack = event.getPickupItem();
        if (stack == null || stack.isEmpty()) {
            return;
        }
        AiConfigData config = AiConfigRegistry.resolve(maid);
        if (config == null || !config.aiChatEnabled || !config.proactiveChat) {
            return;
        }
        if (!AutoChatCooldown.ready(FEATURE, maid.getUUID())) {
            return;
        }
        AutoChatCooldown.mark(FEATURE, maid.getUUID(), COOLDOWN_SECONDS);

        String itemName = stack.getDisplayName().getString();
        ChatRoute route = config.privateChat ? ChatRoute.PRIVATE : ChatRoute.OWNER_ONLY;
        MaidChatRouter.send(maid,
                "（系统：你刚刚捡到了「" + itemName + "」，请说一句关于它的简短的话。只输出你要说的话本身。）",
                route);
    }
}
