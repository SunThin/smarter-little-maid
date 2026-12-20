package sunthin.smarter_little_maid.ai;

import com.github.tartaricacid.touhoulittlemaid.api.event.MaidAfterEatEvent;
import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.items.ItemHandlerHelper;
import sunthin.smarter_little_maid.Smarter_little_maid;

/**
 * 大厨模式：女仆吃完东西后，把手上剩下的食物塞回背包，而不是留在主/副手。
 * 否则下次做菜切工具/盛具到主手时，会把残留在主手的食物顶掉（食物凭空消失）。
 */
@EventBusSubscriber(modid = Smarter_little_maid.MODID)
public final class MaidCookEatHandler {

    private MaidCookEatHandler() {
    }

    @SubscribeEvent
    public static void onAfterMaidEat(MaidAfterEatEvent event) {
        EntityMaid maid = event.getMaid();
        if (maid.level().isClientSide) {
            return;
        }
        // 只在大厨模式处理：厨师模式不切工具/盛具，不会顶掉手上的食物
        if (!MaidChef.isCookMode(maid)) {
            return;
        }
        ItemStack foodAfterEat = event.getFoodAfterEat();
        if (foodAfterEat.isEmpty()) {
            return;
        }
        // 找到手上残留的那份食物，塞回背包；塞不下就放回手上
        for (InteractionHand hand : InteractionHand.values()) {
            ItemStack inHand = maid.getItemInHand(hand);
            if (!inHand.isEmpty() && ItemStack.isSameItemSameComponents(inHand, foodAfterEat)) {
                ItemStack leftover = inHand.copy();
                maid.setItemInHand(hand, ItemStack.EMPTY);
                ItemStack notInserted = ItemHandlerHelper.insertItemStacked(maid.getAvailableBackpackInv(), leftover, false);
                if (!notInserted.isEmpty()) {
                    maid.setItemInHand(hand, notInserted);
                }
                break;
            }
        }
    }
}
