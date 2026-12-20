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

    /** 仓库簿：记录存入/取出位置的存储方块，为后续仓管功能做准备 */
    public static final DeferredItem<Item> WAREHOUSE_BOOK = ITEMS.register(
            "warehouse_book",
            () -> new WarehouseBookItem(new Item.Properties().stacksTo(1)));

    /** 点货单：右键打开点货界面 */
    public static final DeferredItem<Item> CHECKLIST = ITEMS.register(
            "checklist",
            () -> new ChecklistItem(new Item.Properties().stacksTo(1)));

    /** 厨房簿：记录烹饪方块/存储方块坐标 */
    public static final DeferredItem<Item> KITCHEN_BOOK = ITEMS.register(
            "kitchen_book",
            () -> new KitchenBookItem(new Item.Properties().stacksTo(1)));

    /** 点菜单：右键打开点菜界面 */
    public static final DeferredItem<Item> ORDER_MENU = ITEMS.register(
            "order_menu",
            () -> new OrderMenuItem(new Item.Properties().stacksTo(1)));

    /** 把本模组物品加进车万女仆的「主体」创造模式物品栏。 */
    public static void onBuildCreativeTabContents(BuildCreativeModeTabContentsEvent event) {
        if (event.getTabKey().equals(InitCreativeTabs.MAIN_TAB.getKey())) {
            event.accept(WAREHOUSE_BOOK.get());
            event.accept(CHECKLIST.get());
            event.accept(KITCHEN_BOOK.get());
            event.accept(ORDER_MENU.get());
        }
    }

    private ModItems() {
    }
}
