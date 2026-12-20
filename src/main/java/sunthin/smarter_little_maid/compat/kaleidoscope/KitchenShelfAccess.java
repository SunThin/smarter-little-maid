package sunthin.smarter_little_maid.compat.kaleidoscope;

import com.github.ysbbbbbb.kaleidoscopecookery.blockentity.kitchen.KitchenShelfBlockEntity;
import sunthin.smarter_little_maid.ai.StorageAccess;

/** 让女仆能读写森罗物语：厨房的「厨架」（kitchen_shelf，它不暴露标准 ItemHandler 能力）。 */
public final class KitchenShelfAccess {

    private KitchenShelfAccess() {
    }

    public static void register() {
        StorageAccess.register((level, pos) -> {
            if (level.getBlockEntity(pos) instanceof KitchenShelfBlockEntity shelf) {
                return shelf.getItemHandler();
            }
            return null;
        });
    }
}
