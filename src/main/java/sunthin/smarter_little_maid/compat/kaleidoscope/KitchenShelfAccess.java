package sunthin.smarter_little_maid.compat.kaleidoscope;

import com.github.ysbbbbbb.kaleidoscopecookery.blockentity.kitchen.KitchenShelfBlockEntity;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import sunthin.smarter_little_maid.ai.StorageAccess;

/** 让女仆能读写森罗物语：厨房的「厨架」（kitchen_shelf，1.20.1 版没有公开的 getItemHandler，走物品栏能力）。 */
public final class KitchenShelfAccess {

    private KitchenShelfAccess() {
    }

    public static void register() {
        StorageAccess.register((level, pos) -> {
            if (level.getBlockEntity(pos) instanceof KitchenShelfBlockEntity shelf) {
                return shelf.getCapability(ForgeCapabilities.ITEM_HANDLER, null).resolve().orElse(null);
            }
            return null;
        });
    }
}
