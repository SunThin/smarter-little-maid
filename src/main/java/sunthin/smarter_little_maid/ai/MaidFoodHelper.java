package sunthin.smarter_little_maid.ai;

import com.github.tartaricacid.touhoulittlemaid.api.task.meal.IMaidMeal;
import com.github.tartaricacid.touhoulittlemaid.api.task.meal.MaidMealType;
import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;
import com.github.tartaricacid.touhoulittlemaid.entity.task.meal.MaidMealManager;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;

/**
 * 女仆食物判定：用前置的餐食系统（MaidMealManager + IMaidMeal）判断/取用能吃的食物。
 */
public final class MaidFoodHelper {

    private MaidFoodHelper() {
    }

    /** 女仆手部或背包里有没有能吃的食物（和前置吃饭任务一致，手部也算）。 */
    public static boolean hasFood(EntityMaid maid) {
        if (isFood(maid, maid.getMainHandItem()) || isFood(maid, maid.getOffhandItem())) {
            return true;
        }
        return findFoodSlot(maid) >= 0;
    }

    private static int findFoodSlot(EntityMaid maid) {
        var inv = maid.getAvailableBackpackInv();
        for (int slot = 0; slot < inv.getSlots(); slot++) {
            ItemStack stack = inv.getStackInSlot(slot);
            if (stack.isEmpty()) {
                continue;
            }
            if (isFood(maid, stack)) {
                return slot;
            }
        }
        return -1;
    }

    private static boolean isFood(EntityMaid maid, ItemStack stack) {
        for (MaidMealType type : MaidMealType.values()) {
            for (IMaidMeal meal : MaidMealManager.getMaidMeals(type)) {
                if (meal.canMaidEat(maid, stack, InteractionHand.MAIN_HAND)) {
                    return true;
                }
            }
        }
        return false;
    }
}
