package sunthin.smarter_little_maid.item;

import com.github.tartaricacid.touhoulittlemaid.init.InitCreativeTabs;
import net.minecraft.world.item.Item;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;
import sunthin.smarter_little_maid.Smarter_little_maid;

/**
 * 本模组的物品注册。
 */
public final class ModItems {

    public static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(Smarter_little_maid.MODID);

    /** 存储方块绑定器：记录存入/取出位置的存储方块，为后续仓管功能做准备 */
    public static final DeferredItem<Item> STORAGE_BLOCK_BINDER = ITEMS.register(
            "storage_block_binder",
            () -> new StorageBlockBinderItem(new Item.Properties().stacksTo(1)));

    /** 点货单：右键打开点货界面 */
    public static final DeferredItem<Item> CHECKLIST = ITEMS.register(
            "checklist",
            () -> new ChecklistItem(new Item.Properties().stacksTo(1)));

    /** 工作方块绑定器：记录工作方块/存储方块坐标 */
    public static final DeferredItem<Item> WORK_BLOCK_BINDER = ITEMS.register(
            "work_block_binder",
            () -> new WorkBlockBinderItem(new Item.Properties().stacksTo(1)));

    /** 点菜单：右键打开点菜界面 */
    public static final DeferredItem<Item> ORDER_MENU = ITEMS.register(
            "order_menu",
            () -> new OrderMenuItem(new Item.Properties().stacksTo(1)));

    /** 把本模组物品加进车万女仆的「主体」创造模式物品栏。 */
    public static void onBuildCreativeTabContents(BuildCreativeModeTabContentsEvent event) {
        if (event.getTabKey().equals(InitCreativeTabs.MAIN_TAB.getKey())) {
            event.accept(STORAGE_BLOCK_BINDER.get());
            event.accept(CHECKLIST.get());
            event.accept(WORK_BLOCK_BINDER.get());
            event.accept(ORDER_MENU.get());
        }
    }

    private ModItems() {
    }
}
