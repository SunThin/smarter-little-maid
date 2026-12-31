package sunthin.smarter_little_maid.item;

import com.github.tartaricacid.touhoulittlemaid.init.InitCreativeTabs;
import net.minecraft.world.item.Item;
import net.minecraftforge.event.BuildCreativeModeTabContentsEvent;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;
import sunthin.smarter_little_maid.Smarter_little_maid;

/**
 * 本模组的物品注册。
 */
public final class ModItems {

    public static final DeferredRegister<Item> ITEMS = DeferredRegister.create(ForgeRegistries.ITEMS, Smarter_little_maid.MODID);

    /** 仓库簿：记录存入/取出位置的存储方块，为仓管功能做准备 */
    public static final RegistryObject<Item> WAREHOUSE_BOOK = ITEMS.register(
            "warehouse_book",
            () -> new WarehouseBookItem(new Item.Properties().stacksTo(1)));

    /** 点货单：右键打开点货界面 */
    public static final RegistryObject<Item> CHECKLIST = ITEMS.register(
            "checklist",
            () -> new ChecklistItem(new Item.Properties().stacksTo(1)));

    /** 厨房簿：记录烹饪方块/存储方块坐标 */
    public static final RegistryObject<Item> KITCHEN_BOOK = ITEMS.register(
            "kitchen_book",
            () -> new KitchenBookItem(new Item.Properties().stacksTo(1)));

    /** 点菜单：右键打开点菜界面 */
    public static final RegistryObject<Item> ORDER_MENU = ITEMS.register(
            "order_menu",
            () -> new OrderMenuItem(new Item.Properties().stacksTo(1)));

    /** 把本模组物品加进车万女仆的「主体」创造模式物品栏。 */
    public static void onBuildCreativeTabContents(BuildCreativeModeTabContentsEvent event) {
        if (event.getTabKey().equals(InitCreativeTabs.MAIN_TAB.getKey())) {
            event.accept(WAREHOUSE_BOOK);
            event.accept(CHECKLIST);
            event.accept(KITCHEN_BOOK);
            event.accept(ORDER_MENU);
        }
    }

    private ModItems() {
    }
}
