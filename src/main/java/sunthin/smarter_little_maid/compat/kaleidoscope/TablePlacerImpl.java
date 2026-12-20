package sunthin.smarter_little_maid.compat.kaleidoscope;

import com.github.ysbbbbbb.kaleidoscopecookery.blockentity.decoration.TableBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.items.ItemStackHandler;
import sunthin.smarter_little_maid.ai.cook.TablePlacer;

/** 把成品放到森罗物语：厨房的餐桌（table_*，4 格）上。 */
public final class TablePlacerImpl {

    private TablePlacerImpl() {
    }

    public static void register() {
        TablePlacer.register(TablePlacerImpl::place);
    }

    private static boolean place(Level level, BlockPos pos, ItemStack stack) {
        if (!(level.getBlockEntity(pos) instanceof TableBlockEntity table)) {
            return false;
        }
        ItemStackHandler items = table.getItems();
        for (int i = 0; i < items.getSlots(); i++) {
            if (items.getStackInSlot(i).isEmpty()) {
                items.setStackInSlot(i, stack.copy());
                table.refresh();
                return true;
            }
        }
        return false; // 4 格都满了
    }
}
