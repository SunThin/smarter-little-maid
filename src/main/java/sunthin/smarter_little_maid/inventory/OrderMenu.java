package sunthin.smarter_little_maid.inventory;

import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.ContainerData;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import sunthin.smarter_little_maid.ai.ChefCookingManager;
import sunthin.smarter_little_maid.ai.MaidWarehouse;
import sunthin.smarter_little_maid.ai.cook.SmartCookManager;
import sunthin.smarter_little_maid.item.OrderMenuItem;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * 点菜单的菜单：主区 12 行显示游戏内所有食物（目录，数量 1），下方隔开 2 行是「点菜」列表。
 * 交互：目录里左键添加 1、中键添加一组；点菜列表里左键减 1、中键整格删掉、右键减半；
 * 前面的被删掉后后面的自动前移。
 */
public class OrderMenu extends AbstractContainerMenu {

    public static final int STORAGE_ROWS = 12;
    public static final int STORAGE_COLS = 9;
    public static final int SEPARATED_ROWS = 2;

    /** 主区槽位数：12×9 = 108 */
    public static final int STORAGE_SLOTS = STORAGE_ROWS * STORAGE_COLS;
    /** 下方隔开的 2 行槽位数：2×9 = 18 */
    public static final int SEPARATED_SLOTS = SEPARATED_ROWS * STORAGE_COLS;
    /** 整个容器的槽位总数 */
    public static final int CONTAINER_SLOTS = STORAGE_SLOTS + SEPARATED_SLOTS; // 126

    // ---- 界面几何常量：菜单与界面共用 ----
    public static final int SLOT_PITCH = 18;
    public static final int HEADER_HEIGHT = 17;
    public static final int ROW_GAP = 13;
    public static final int BOTTOM_PAD = 7;
    public static final int BODY_WIDTH = 182;
    public static final int GUI_WIDTH = BODY_WIDTH; // 182
    public static final int GUI_HEIGHT = HEADER_HEIGHT + STORAGE_ROWS * SLOT_PITCH + ROW_GAP
            + SEPARATED_ROWS * SLOT_PITCH + BOTTOM_PAD; // 289

    public static final int STORAGE_X = 8;
    public static final int STORAGE_Y = 18;
    public static final int SEPARATED_Y = STORAGE_Y + STORAGE_ROWS * SLOT_PITCH + ROW_GAP; // 247

    public static final int SCROLLBAR_X = 171;
    public static final int SCROLLBAR_WIDTH = 6;
    public static final int MAIN_TRACK_Y = HEADER_HEIGHT; // 17
    public static final int MAIN_TRACK_HEIGHT = STORAGE_ROWS * SLOT_PITCH; // 216
    public static final int KEEP_TRACK_Y = SEPARATED_Y - 1; // 246
    public static final int KEEP_TRACK_HEIGHT = SEPARATED_ROWS * SLOT_PITCH; // 36

    private final Container storage;
    private final UUID maidUuid;
    private final ItemStack orderStack;
    /** 绑定的是大厨（森罗物语厨房）还是厨师（原版炉子） */
    private final boolean cookMode;

    /** 游戏内所有食物（目录，数量固定 1） */
    private final List<ItemStack> catalog = new ArrayList<>();
    /** 点菜列表（带数量，服务端为真源） */
    private final List<ItemStack> order = new ArrayList<>();

    /** 0=主区滚动行，1=下方区滚动行，2=主区内容行数，3=下方区内容行数 */
    private final int[] scroll = new int[4];
    private final ContainerData scrollData = new ContainerData() {
        @Override
        public int get(int i) {
            return i >= 0 && i < 4 ? scroll[i] : 0;
        }

        @Override
        public void set(int i, int v) {
            if (i >= 0 && i < 4) {
                scroll[i] = v;
            }
        }

        @Override
        public int getCount() {
            return 4;
        }
    };

    public OrderMenu(int containerId, Inventory playerInventory) {
        this(containerId, playerInventory, null, null, false);
    }

    public OrderMenu(int containerId, Inventory playerInventory, UUID maidUuid, ItemStack orderStack, boolean cookMode) {
        super(ModMenuTypes.ORDER_MENU.get(), containerId);
        this.storage = new SimpleContainer(CONTAINER_SLOTS);
        this.maidUuid = maidUuid;
        this.orderStack = orderStack;
        this.cookMode = cookMode;
        this.storage.startOpen(playerInventory.player);

        // 主区 12 行 × 9 列（容器索引 0..107）
        for (int row = 0; row < STORAGE_ROWS; row++) {
            for (int col = 0; col < STORAGE_COLS; col++) {
                this.addSlot(new Slot(storage, row * STORAGE_COLS + col,
                        STORAGE_X + col * SLOT_PITCH, STORAGE_Y + row * SLOT_PITCH));
            }
        }
        // 下方隔开的 2 行（容器索引 108..125）
        for (int row = 0; row < SEPARATED_ROWS; row++) {
            for (int col = 0; col < STORAGE_COLS; col++) {
                this.addSlot(new Slot(storage, STORAGE_SLOTS + row * STORAGE_COLS + col,
                        STORAGE_X + col * SLOT_PITCH, SEPARATED_Y + row * SLOT_PITCH));
            }
        }

        this.scroll[2] = STORAGE_ROWS;
        this.scroll[3] = SEPARATED_ROWS;
        this.addDataSlots(scrollData);

        if (!playerInventory.player.level().isClientSide) {
            loadCatalog(playerInventory.player.level());
            applyScroll();
        }
    }

    // ---- 滚动状态访问器（经 ContainerData 同步到客户端）----

    public int getMainScrollRow() {
        return scrollData.get(0);
    }

    public int getKeepScrollRow() {
        return scrollData.get(1);
    }

    public int getMainContentRows() {
        return scrollData.get(2);
    }

    public int getKeepContentRows() {
        return scrollData.get(3);
    }

    public int getMainMaxScroll() {
        return Math.max(0, getMainContentRows() - STORAGE_ROWS);
    }

    public int getKeepMaxScroll() {
        return Math.max(0, getKeepContentRows() - SEPARATED_ROWS);
    }

    public boolean isMainScrollable() {
        return getMainContentRows() > STORAGE_ROWS;
    }

    public boolean isKeepScrollable() {
        return getKeepContentRows() > SEPARATED_ROWS;
    }

    /** 服务端滚动：改偏移后按新窗口重填容器。 */
    public void scrollBy(int mainDelta, int keepDelta) {
        scrollData.set(0, Mth.clamp(getMainScrollRow() + mainDelta, 0, getMainMaxScroll()));
        scrollData.set(1, Mth.clamp(getKeepScrollRow() + keepDelta, 0, getKeepMaxScroll()));
        applyScroll();
    }

    @Override
    public void clicked(int slotId, int button, ClickType clickType, Player player) {
        if (slotId < 0 || slotId >= CONTAINER_SLOTS || clickType != ClickType.PICKUP) {
            return; // 只处理普通点击
        }
        if (slotId < STORAGE_SLOTS) {
            handleCatalogClick(slotId, button);
        } else {
            handleOrderClick(slotId, button);
        }
        refresh();
    }

    /** 目录：左键添加 1 个，中键添加一组（一满组）。 */
    private void handleCatalogClick(int slotId, int button) {
        int idx = getMainScrollRow() * STORAGE_COLS + slotId;
        if (idx >= catalog.size()) {
            return;
        }
        ItemStack food = catalog.get(idx);
        int amount = (button == 2) ? food.getMaxStackSize() : 1;
        addToOrder(food, amount);
    }

    /** 点菜列表：左键减 1、中键整格删掉、右键减半；减到 0 就移除（后面的自动前移）。 */
    private void handleOrderClick(int slotId, int button) {
        int idx = getKeepScrollRow() * STORAGE_COLS + (slotId - STORAGE_SLOTS);
        if (idx >= order.size()) {
            return;
        }
        ItemStack entry = order.get(idx);
        if (button == 2) {
            order.remove(idx);
        } else if (button == 1) {
            entry.setCount(entry.getCount() / 2);
            if (entry.getCount() <= 0) {
                order.remove(idx);
            }
        } else {
            entry.setCount(entry.getCount() - 1);
            if (entry.getCount() <= 0) {
                order.remove(idx);
            }
        }
    }

    private void addToOrder(ItemStack food, int amount) {
        for (ItemStack entry : order) {
            if (ItemStack.isSameItemSameTags(entry, food)) {
                entry.setCount(entry.getCount() + amount);
                return;
            }
        }
        order.add(food.copyWithCount(amount));
    }

    private void loadCatalog(net.minecraft.world.level.Level level) {
        // 目录统一 = 所有可食用物品（厨师与大厨一致）。大厨模式里，能匹配到森罗物语配方就走大厨流程，
        // 匹配不到的原版食物由 SmartCookManager 从存储直接取现成的。
        for (Item item : BuiltInRegistries.ITEM) {
            if (item.getDefaultInstance().getItem().getFoodProperties() != null) { // Forge 1.20.1: Item#getFoodProperties() 无参
                catalog.add(new ItemStack(item));
            }
        }
        this.scroll[2] = Math.max(STORAGE_ROWS, rows(catalog.size()));
    }

    /** 把目录 / 点菜列表按当前滚动偏移填入容器窗口。 */
    private void applyScroll() {
        for (int i = 0; i < STORAGE_SLOTS; i++) {
            int idx = getMainScrollRow() * STORAGE_COLS + i;
            storage.setItem(i, idx < catalog.size() ? catalog.get(idx) : ItemStack.EMPTY);
        }
        for (int i = 0; i < SEPARATED_SLOTS; i++) {
            int idx = getKeepScrollRow() * STORAGE_COLS + i;
            storage.setItem(STORAGE_SLOTS + i, idx < order.size() ? order.get(idx) : ItemStack.EMPTY);
        }
    }

    private void refresh() {
        this.scroll[3] = Math.max(SEPARATED_ROWS, rows(order.size()));
        applyScroll();
    }

    private static int rows(int count) {
        return (count + STORAGE_COLS - 1) / STORAGE_COLS;
    }

    /** 点菜单确认：把当前点菜列表交给女仆烹饪；要求女仆在 6 格内。 */
    public void confirm(ServerPlayer player) {
        if (maidUuid == null) {
            return;
        }
        if (order.isEmpty()) {
            return;
        }
        EntityMaid maid = MaidWarehouse.findMaid(player.serverLevel(), player.blockPosition(),
                player.getUUID(), maidUuid, 8.0);
        if (maid == null || maid.distanceToSqr(player.position()) > 36.0) {
            player.displayClientMessage(Component.translatable(
                    "item.smarter_little_maid.order_menu.too_far"), true);
            player.closeContainer();
            return;
        }
        boolean busy = cookMode ? SmartCookManager.isCooking(maid) : ChefCookingManager.isCooking(maid);
        if (busy) {
            player.displayClientMessage(Component.translatable(
                    "item.smarter_little_maid.order_menu.busy"), true);
            player.closeContainer();
            return;
        }
        List<ItemStack> orderCopy = new ArrayList<>();
        for (ItemStack s : order) {
            if (!s.isEmpty()) {
                orderCopy.add(s.copy());
            }
        }
        if (cookMode) {
            SmartCookManager.submit(maid, orderCopy, player, orderStack);
        } else {
            ChefCookingManager.submit(maid, orderCopy, player, orderStack);
        }
        if (orderStack != null) {
            OrderMenuItem.writeOrderItems(orderStack, orderCopy);
        }
        order.clear(); // 提交后清空，避免快速双击重复提交
        player.displayClientMessage(Component.translatable(
                "item.smarter_little_maid.order_menu.success"), true);
        player.closeContainer();
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        return ItemStack.EMPTY;
    }

    @Override
    public boolean stillValid(Player player) {
        return this.storage.stillValid(player);
    }

    @Override
    public void removed(Player player) {
        super.removed(player);
        this.storage.stopOpen(player);
    }
}
