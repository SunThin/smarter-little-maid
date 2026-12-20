package sunthin.smarter_little_maid.inventory;

import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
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
import net.minecraft.world.item.ItemStack;
import sunthin.smarter_little_maid.ai.MaidWarehouse;
import sunthin.smarter_little_maid.ai.WarehouseTransferManager;
import sunthin.smarter_little_maid.item.ChecklistItem;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

/**
 * 点货单的菜单：主存储区 11 行显示「存入方块」物品、下方 3 行显示「取出方块」物品，各带滚动条；
 * 右侧 3×3 九宫格保留为「保留物品」区（本轮不接功能，仅界面视觉）。每种物品占一格、数量封顶
 * {@link MaidWarehouse#DISPLAY_CAP}，超出部分显示为封顶值但实际数量单独记录。
 * 打开时服务端把存取方块内容汇总填充进来；点「确认」后按差量让女仆搬运。
 */
public class ChecklistMenu extends AbstractContainerMenu {

    public static final int STORAGE_ROWS = 11;
    public static final int STORAGE_COLS = 9;
    public static final int SEPARATED_ROWS = 3;

    /** 主存储区槽位数：11×9 = 99 */
    public static final int STORAGE_SLOTS = STORAGE_ROWS * STORAGE_COLS;
    /** 下方隔开的 3 行槽位数：3×9 = 27 */
    public static final int SEPARATED_SLOTS = SEPARATED_ROWS * STORAGE_COLS;
    /** 右上角九宫格「保留物品」槽位数 */
    public static final int GRID_SLOTS = 9;
    /** 九宫格槽位在容器里的起始索引 */
    public static final int GRID_START = STORAGE_SLOTS + SEPARATED_SLOTS; // 126
    /** 整个容器的槽位总数 */
    public static final int CONTAINER_SLOTS = STORAGE_SLOTS + SEPARATED_SLOTS + GRID_SLOTS; // 135

    // ---- 界面几何常量：菜单与界面共用 ----
    public static final int SLOT_PITCH = 18;
    public static final int HEADER_HEIGHT = 17;
    public static final int ROW_GAP = 13;
    public static final int BOTTOM_PAD = 7;
    public static final int BODY_WIDTH = 182;
    public static final int TAB_WIDTH = 64;
    public static final int TAB_HEIGHT = HEADER_HEIGHT + 3 * SLOT_PITCH + BOTTOM_PAD; // 78
    public static final int GUI_WIDTH = BODY_WIDTH + TAB_WIDTH; // 246
    public static final int GUI_HEIGHT = HEADER_HEIGHT + STORAGE_ROWS * SLOT_PITCH + ROW_GAP
            + SEPARATED_ROWS * SLOT_PITCH + BOTTOM_PAD; // 289

    public static final int STORAGE_X = 8;
    public static final int STORAGE_Y = 18;
    public static final int SEPARATED_Y = STORAGE_Y + STORAGE_ROWS * SLOT_PITCH + ROW_GAP; // 229
    /** 九宫格槽位（物品/悬停高亮）坐标：是槽位内框起点，比背景槽位块（BODY_WIDTH+3, HEADER_HEIGHT）各偏移 1px */
    public static final int GRID_X = BODY_WIDTH + 4; // 186
    public static final int GRID_Y = STORAGE_Y; // 18

    public static final int SCROLLBAR_X = 171;
    public static final int SCROLLBAR_WIDTH = 6;
    public static final int MAIN_TRACK_Y = HEADER_HEIGHT; // 17
    public static final int MAIN_TRACK_HEIGHT = STORAGE_ROWS * SLOT_PITCH; // 198
    public static final int KEEP_TRACK_Y = SEPARATED_Y - 1; // 228
    public static final int KEEP_TRACK_HEIGHT = SEPARATED_ROWS * SLOT_PITCH; // 54

    /** 按显示名（不区分大小写）排序 */
    private static final Comparator<ItemStack> BY_NAME = (a, b) ->
            String.CASE_INSENSITIVE_ORDER.compare(a.getHoverName().getString(), b.getHoverName().getString());

    private final Container storage;
    private final UUID maidUuid;
    private final ItemStack checklistStack;

    /** 服务端完整内容（显示版，封顶 DISPLAY_CAP） */
    private final List<ItemStack> fullStore = new ArrayList<>();
    private final List<ItemStack> fullRetrieve = new ArrayList<>();
    /** 打开时的原始内容（不封顶，用于算搬运差量） */
    private final List<ItemStack> origStore = new ArrayList<>();
    private final List<ItemStack> origRetrieve = new ArrayList<>();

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

    /** 客户端构造（MenuType 工厂）：空内容，由原版同步填充。 */
    public ChecklistMenu(int containerId, Inventory playerInventory) {
        this(containerId, playerInventory, null, null, null);
    }

    /** 服务端构造：绑定女仆 + 读取其绑定器坐标，汇总填充存取方块内容，并加载九宫格保留物品。 */
    public ChecklistMenu(int containerId, Inventory playerInventory, UUID maidUuid, EntityMaid maid, ItemStack checklistStack) {
        super(ModMenuTypes.CHECKLIST.get(), containerId);
        this.storage = new NoClampContainer(CONTAINER_SLOTS);
        this.maidUuid = maidUuid;
        this.checklistStack = checklistStack;
        this.storage.startOpen(playerInventory.player);

        // 主存储区 11 行（容器索引 0..98）
        for (int row = 0; row < STORAGE_ROWS; row++) {
            for (int col = 0; col < STORAGE_COLS; col++) {
                this.addSlot(new Slot(storage, row * STORAGE_COLS + col,
                        STORAGE_X + col * SLOT_PITCH, STORAGE_Y + row * SLOT_PITCH));
            }
        }
        // 下方隔开的 3 行（容器索引 99..125）
        for (int row = 0; row < SEPARATED_ROWS; row++) {
            for (int col = 0; col < STORAGE_COLS; col++) {
                this.addSlot(new Slot(storage, STORAGE_SLOTS + row * STORAGE_COLS + col,
                        STORAGE_X + col * SLOT_PITCH, SEPARATED_Y + row * SLOT_PITCH));
            }
        }
        // 右上角 3×3 九宫格「保留物品」（容器索引 126..134）：幽灵槽位，只复制标记、不减数量
        for (int i = 0; i < GRID_SLOTS; i++) {
            int row = i / 3;
            int col = i % 3;
            this.addSlot(new KeepSlot(storage, GRID_START + i,
                    GRID_X + col * SLOT_PITCH, GRID_Y + row * SLOT_PITCH));
        }

        this.scroll[2] = STORAGE_ROWS;
        this.scroll[3] = SEPARATED_ROWS;
        this.addDataSlots(scrollData);

        if (maid != null) {
            load(maid);
        }
        if (checklistStack != null) {
            loadKeepList();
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

    /** 服务端滚动：把当前窗口写回完整列表，改偏移，再按新窗口重填容器。 */
    public void scrollBy(int mainDelta, int keepDelta) {
        writeBack();
        scrollData.set(0, Mth.clamp(getMainScrollRow() + mainDelta, 0, getMainMaxScroll()));
        scrollData.set(1, Mth.clamp(getKeepScrollRow() + keepDelta, 0, getKeepMaxScroll()));
        applyScroll();
    }

    /** 点货单确认：按差量让女仆在存入/取出方块之间搬运；要求在女仆 6 格内。 */
    public void confirm(ServerPlayer player) {
        if (maidUuid == null) {
            return;
        }
        writeBack();
        EntityMaid maid = MaidWarehouse.findMaid(player.serverLevel(), player.blockPosition(),
                player.getUUID(), maidUuid, 8.0);
        if (maid == null || maid.distanceToSqr(player.position()) > 36.0) {
            player.displayClientMessage(Component.translatable(
                    "item.smarter_little_maid.checklist.too_far"), false);
            return;
        }
        List<BlockPos> stores = MaidWarehouse.storePositions(maid);
        List<BlockPos> retrieve = MaidWarehouse.retrievePositions(maid);
        if (stores.isEmpty() || retrieve.isEmpty()) {
            return;
        }

        List<ItemStack> types = new ArrayList<>();
        for (ItemStack s : origStore) {
            addDistinctType(types, s);
        }
        for (ItemStack s : origRetrieve) {
            addDistinctType(types, s);
        }
        List<WarehouseTransferManager.TransferItem> toRetrieve = new ArrayList<>();
        List<WarehouseTransferManager.TransferItem> toStore = new ArrayList<>();
        for (ItemStack type : types) {
            // origStore 是不封顶的真实数量，fullStore 是封顶 DISPLAY_CAP 的显示值；
            // 差量要和「封顶后的原始值」比，否则真实数量超过 999 时会算出多出来的 remaining。
            int delta = countOf(fullStore, type) - Math.min(countOf(origStore, type), MaidWarehouse.DISPLAY_CAP);
            if (delta < 0) {
                toRetrieve.add(new WarehouseTransferManager.TransferItem(type, -delta));
            } else if (delta > 0) {
                toStore.add(new WarehouseTransferManager.TransferItem(type, delta));
            }
        }
        if (!toRetrieve.isEmpty()) {
            WarehouseTransferManager.submit(maid, stores, retrieve, toRetrieve);
        }
        if (!toStore.isEmpty()) {
            WarehouseTransferManager.submit(maid, retrieve, stores, toStore);
        }
        saveKeepList();
        player.closeContainer();
    }

    // ---- 内部：加载 / 窗口读写 ----

    /** 从点货单读九宫格「保留物品」并填入容器。 */
    private void loadKeepList() {
        List<ItemStack> keeps = ChecklistItem.readKeepList(checklistStack);
        for (int i = 0; i < GRID_SLOTS && i < keeps.size(); i++) {
            storage.setItem(GRID_START + i, keeps.get(i).copyWithCount(1));
        }
    }

    /** 把容器九宫格的「保留物品」写回点货单（只留类型，数量恒为 1）。 */
    private void saveKeepList() {
        List<ItemStack> keeps = new ArrayList<>();
        for (int i = 0; i < GRID_SLOTS; i++) {
            ItemStack s = storage.getItem(GRID_START + i);
            if (!s.isEmpty()) {
                keeps.add(s.copyWithCount(1));
            }
        }
        ChecklistItem.writeKeepList(checklistStack, keeps);
    }

    private void load(EntityMaid maid) {
        ServerLevel level = (ServerLevel) maid.level();
        List<BlockPos> stores = MaidWarehouse.storePositions(maid);
        List<BlockPos> retrieve = MaidWarehouse.retrievePositions(maid);
        if (!retrieve.isEmpty()) {
            this.origRetrieve.clear();
            this.origRetrieve.addAll(MaidWarehouse.aggregate(level, retrieve));
            this.fullRetrieve.clear();
            this.fullRetrieve.addAll(MaidWarehouse.cappedCopy(origRetrieve));
        }
        if (!stores.isEmpty()) {
            this.origStore.clear();
            this.origStore.addAll(MaidWarehouse.aggregate(level, stores));
            this.fullStore.clear();
            this.fullStore.addAll(MaidWarehouse.cappedCopy(origStore));
        }
        this.fullStore.sort(BY_NAME);
        this.fullRetrieve.sort(BY_NAME);
        this.scroll[2] = Math.max(STORAGE_ROWS, rows(fullStore.size()));
        this.scroll[3] = Math.max(SEPARATED_ROWS, rows(fullRetrieve.size()));
        applyScroll();
    }

    /** 把完整列表按当前滚动偏移填入容器窗口。 */
    private void applyScroll() {
        for (int i = 0; i < STORAGE_SLOTS; i++) {
            int idx = getMainScrollRow() * STORAGE_COLS + i;
            storage.setItem(i, idx < fullStore.size() ? fullStore.get(idx) : ItemStack.EMPTY);
        }
        for (int i = 0; i < SEPARATED_SLOTS; i++) {
            int idx = getKeepScrollRow() * STORAGE_COLS + i;
            storage.setItem(STORAGE_SLOTS + i, idx < fullRetrieve.size() ? fullRetrieve.get(idx) : ItemStack.EMPTY);
        }
    }

    /** 把容器当前窗口写回完整列表（滚动/确认前调用），并清掉尾部空位。 */
    private void writeBack() {
        for (int i = 0; i < STORAGE_SLOTS; i++) {
            setListAt(fullStore, getMainScrollRow() * STORAGE_COLS + i, storage.getItem(i).copy());
        }
        for (int i = 0; i < SEPARATED_SLOTS; i++) {
            setListAt(fullRetrieve, getKeepScrollRow() * STORAGE_COLS + i, storage.getItem(STORAGE_SLOTS + i).copy());
        }
        trim(fullStore);
        trim(fullRetrieve);
    }

    private static void setListAt(List<ItemStack> list, int idx, ItemStack stack) {
        while (list.size() <= idx) {
            list.add(ItemStack.EMPTY);
        }
        list.set(idx, stack);
    }

    private static void trim(List<ItemStack> list) {
        while (!list.isEmpty() && list.get(list.size() - 1).isEmpty()) {
            list.remove(list.size() - 1);
        }
    }

    private static int rows(int count) {
        return (count + STORAGE_COLS - 1) / STORAGE_COLS;
    }

    private static void addDistinctType(List<ItemStack> types, ItemStack stack) {
        for (ItemStack t : types) {
            if (ItemStack.isSameItemSameComponents(t, stack)) {
                return;
            }
        }
        types.add(stack.copyWithCount(1));
    }

    private static int countOf(List<ItemStack> list, ItemStack type) {
        int total = 0;
        for (ItemStack s : list) {
            if (ItemStack.isSameItemSameComponents(s, type)) {
                total += s.getCount();
            }
        }
        return total;
    }

    @Override
    public void clicked(int slotId, int button, ClickType clickType, Player player) {
        if (slotId >= 0 && slotId < this.slots.size()) {
            Slot slot = this.slots.get(slotId);
            if (slot.index >= GRID_START) {
                // 九宫格「保留物品」：空手点击清空；手持物品点击复制一份（数量 1），不消耗手持
                ItemStack carried = this.getCarried();
                if (carried.isEmpty()) {
                    if (clickType == ClickType.PICKUP) {
                        slot.container.setItem(slot.index, ItemStack.EMPTY);
                    }
                } else {
                    slot.container.setItem(slot.index, carried.copyWithCount(1));
                }
                this.broadcastChanges();
                return;
            }
        }
        super.clicked(slotId, button, clickType, player);
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        if (index < 0 || index >= CONTAINER_SLOTS) {
            return ItemStack.EMPTY;
        }
        int start;
        int end;
        if (index < STORAGE_SLOTS) {
            // 主存储区（存入）→ 下方 3 行（取出）
            start = STORAGE_SLOTS;
            end = GRID_START;
        } else if (index < GRID_START) {
            // 下方 3 行（取出）→ 主存储区（存入）
            start = 0;
            end = STORAGE_SLOTS;
        } else {
            return ItemStack.EMPTY; // 九宫格保留物品：无快捷移动
        }

        ItemStack moving = storage.getItem(index);
        if (moving.isEmpty()) {
            return ItemStack.EMPTY;
        }
        // 只有「11 → 3」方向才限制为最多一组（一个标准堆叠），「3 → 11」整格搬
        int moveCount = moving.getCount();
        if (index < STORAGE_SLOTS) {
            moveCount = Math.min(moveCount, moving.getMaxStackSize());
        }
        ItemStack toMove = moving.copyWithCount(moveCount);
        int rest = moving.getCount() - moveCount;
        storage.setItem(index, rest > 0 ? moving.copyWithCount(rest) : ItemStack.EMPTY);

        ItemStack leftover = quickInsert(toMove, start, end);
        if (!leftover.isEmpty()) {
            // 目标区放不下，把塞不下的放回原位
            ItemStack remain = storage.getItem(index);
            if (remain.isEmpty()) {
                storage.setItem(index, leftover);
            } else {
                remain.grow(leftover.getCount());
                storage.setItem(index, remain);
            }
        }
        return ItemStack.EMPTY;
    }

    /** 把 stack 尽量塞进 [start, end) 槽位（先堆同类、再填空位），返回塞不下的部分。 */
    private ItemStack quickInsert(ItemStack stack, int start, int end) {
        for (int i = start; i < end && !stack.isEmpty(); i++) {
            ItemStack existing = storage.getItem(i);
            if (!existing.isEmpty() && ItemStack.isSameItemSameComponents(existing, stack)) {
                int combined = existing.getCount() + stack.getCount();
                if (combined <= MaidWarehouse.DISPLAY_CAP) {
                    existing.setCount(combined);
                    stack.setCount(0);
                } else {
                    int add = MaidWarehouse.DISPLAY_CAP - existing.getCount();
                    existing.setCount(MaidWarehouse.DISPLAY_CAP);
                    stack.setCount(stack.getCount() - add);
                }
                storage.setItem(i, existing);
            }
        }
        for (int i = start; i < end && !stack.isEmpty(); i++) {
            if (storage.getItem(i).isEmpty()) {
                storage.setItem(i, stack.copy());
                stack.setCount(0);
            }
        }
        return stack;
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

    /** 九宫格「保留物品」槽位：不接受原版放置/取出（由 {@link #clicked} 复制处理）。 */
    private static final class KeepSlot extends Slot {
        KeepSlot(Container container, int index, int x, int y) {
            super(container, index, x, y);
        }

        @Override
        public boolean mayPlace(ItemStack stack) {
            return false;
        }

        @Override
        public boolean mayPickup(Player player) {
            return false;
        }
    }

    /** 不把物品数量夹到默认堆叠上限（64）的容器，让点货单能显示到 999。 */
    private static final class NoClampContainer extends SimpleContainer {
        NoClampContainer(int size) {
            super(size);
        }

        @Override
        public int getMaxStackSize() {
            return MaidWarehouse.DISPLAY_CAP;
        }

        @Override
        public int getMaxStackSize(ItemStack stack) {
            return MaidWarehouse.DISPLAY_CAP;
        }
    }
}
