package sunthin.smarter_little_maid.ai.cook;

import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.items.ItemHandlerHelper;
import net.neoforged.neoforge.items.wrapper.CombinedInvWrapper;

import java.util.function.Predicate;

/** 女仆背包/双手的通用存取，供烹饪能力（capability）复用。 */
public final class CookItemUtil {

    private CookItemUtil() {
    }

    /** 女仆背包 + 双手合并的存取视图。 */
    public static IItemHandler carried(EntityMaid maid) {
        return new CombinedInvWrapper(maid.getAvailableBackpackInv(), maid.getHandsInvWrapper());
    }

    /** 从女仆背包+双手取出 1 个匹配物品；没有返回 EMPTY。 */
    public static ItemStack extract(EntityMaid maid, Predicate<ItemStack> test) {
        IItemHandler inv = carried(maid);
        for (int i = 0; i < inv.getSlots(); i++) {
            ItemStack s = inv.getStackInSlot(i);
            if (!s.isEmpty() && test.test(s)) {
                return inv.extractItem(i, 1, false);
            }
        }
        return ItemStack.EMPTY;
    }

    /** 数一下女仆背包+双手里有多少个匹配物品。 */
    public static int count(EntityMaid maid, Predicate<ItemStack> test) {
        IItemHandler inv = carried(maid);
        int n = 0;
        for (int i = 0; i < inv.getSlots(); i++) {
            ItemStack s = inv.getStackInSlot(i);
            if (!s.isEmpty() && test.test(s)) {
                n += s.getCount();
            }
        }
        return n;
    }

    /** 把女仆双手的物品全部塞回背包（用于腾空手接成品）。 */
    public static void sweepHandsToBackpack(EntityMaid maid) {
        IItemHandler backpack = maid.getAvailableBackpackInv();
        for (InteractionHand hand : InteractionHand.values()) {
            ItemStack s = maid.getItemInHand(hand);
            if (s.isEmpty()) {
                continue;
            }
            ItemStack leftover = ItemHandlerHelper.insertItemStacked(backpack, s.copy(), false);
            maid.setItemInHand(hand, leftover);
        }
    }

    /** 塞入女仆背包，返回塞不下的剩余部分。 */
    public static ItemStack insertToBackpack(EntityMaid maid, ItemStack stack) {
        return ItemHandlerHelper.insertItemStacked(maid.getAvailableBackpackInv(), stack, false);
    }

    /** 把工具切到主手：主手已经是工具就直接用；否则从背包拿一个装到主手（原主手物品塞回背包）；没有返回 EMPTY。 */
    public static ItemStack ensureToolEquipped(EntityMaid maid, Predicate<ItemStack> toolMatch) {
        ItemStack hand = maid.getMainHandItem();
        if (!hand.isEmpty() && toolMatch.test(hand)) {
            return hand;
        }
        IItemHandler backpack = maid.getAvailableBackpackInv();
        for (int i = 0; i < backpack.getSlots(); i++) {
            ItemStack s = backpack.getStackInSlot(i);
            if (!s.isEmpty() && toolMatch.test(s)) {
                ItemStack tool = backpack.extractItem(i, 1, false);
                ItemStack oldHand = maid.getMainHandItem();
                if (!oldHand.isEmpty()) {
                    ItemHandlerHelper.insertItemStacked(backpack, oldHand, false);
                }
                maid.setItemInHand(InteractionHand.MAIN_HAND, tool);
                return tool;
            }
        }
        return ItemStack.EMPTY;
    }
}
