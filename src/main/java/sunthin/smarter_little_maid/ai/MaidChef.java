package sunthin.smarter_little_maid.ai;

import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.ItemStack;
import sunthin.smarter_little_maid.item.ModItems;
import sunthin.smarter_little_maid.item.KitchenBookItem;

import java.util.List;

/**
 * 女仆厨师的共用逻辑：读取厨房簿饰品里的坐标（工作/存储/坐垫），判定厨师模式。
 * 点菜单菜单（服务端）和厨师烹饪状态机都复用这里。
 */
public final class MaidChef {

    private MaidChef() {
    }

    /** 女仆当前是否处于「更聪明的厨师」工作模式。 */
    public static boolean isChefMode(EntityMaid maid) {
        return maid.getTask() instanceof SmartChefTask;
    }

    /** 女仆当前是否处于「更聪明的大厨」工作模式。 */
    public static boolean isCookMode(EntityMaid maid) {
        return maid.getTask() instanceof SmartCookTask;
    }

    /** 女仆是否处于任一「厨房」工作模式（厨师或大厨），点菜单/厨房簿对两者通用。 */
    public static boolean isKitchenMode(EntityMaid maid) {
        return isChefMode(maid) || isCookMode(maid);
    }

    /** 找到女仆饰品栏里的厨房簿；没有返回 EMPTY。 */
    public static ItemStack findBinder(EntityMaid maid) {
        var baubles = maid.getMaidBauble();
        for (int i = 0; i < baubles.getSlots(); i++) {
            ItemStack stack = baubles.getStackInSlot(i);
            if (!stack.isEmpty() && stack.getItem() == ModItems.KITCHEN_BOOK.get()) {
                return stack;
            }
        }
        return ItemStack.EMPTY;
    }

    /** 读取绑定器记录的工作区域内的所有方块（当前维度，下游遍历过滤）。 */
    public static List<BlockPos> workPositions(EntityMaid maid) {
        ItemStack binder = findBinder(maid);
        return binder.isEmpty() ? List.of()
                : KitchenBookItem.readRegionPositions(binder, KitchenBookItem.TAG_WORK, maid.level().dimension());
    }

    /** 读取绑定器记录的存储区域内的所有方块（当前维度，下游遍历过滤）。 */
    public static List<BlockPos> storePositions(EntityMaid maid) {
        ItemStack binder = findBinder(maid);
        return binder.isEmpty() ? List.of()
                : KitchenBookItem.readRegionPositions(binder, KitchenBookItem.TAG_STORE, maid.level().dimension());
    }

    /** 读取绑定器记录的坐垫坐标（当前维度）；没有返回 null。 */
    public static BlockPos sitPosition(EntityMaid maid) {
        ItemStack binder = findBinder(maid);
        return binder.isEmpty() ? null
                : KitchenBookItem.readSitPos(binder, maid.level().dimension());
    }

    /** 读取绑定器记录的餐桌坐标（当前维度）；没有返回 null。 */
    public static BlockPos tablePosition(EntityMaid maid) {
        ItemStack binder = findBinder(maid);
        return binder.isEmpty() ? null
                : KitchenBookItem.readTablePos(binder, maid.level().dimension());
    }
}
