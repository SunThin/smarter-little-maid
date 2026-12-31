package sunthin.smarter_little_maid.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import sunthin.smarter_little_maid.inventory.OrderMenu;
import sunthin.smarter_little_maid.network.ConfirmOrderPayload;
import sunthin.smarter_little_maid.network.NetworkHandler;
import sunthin.smarter_little_maid.network.ScrollOrderMenuPayload;

/**
 * 点菜单界面：直接使用原版箱子界面纹理 generic_54.png，绘制方式与点货单一致：
 * 顶栏 + 搜索框 + 主区（12 行）+ 间隔带 + 下方区（2 行）+ 各自右侧的滚动条。
 * 区别是没有右上角 3×3 九宫格面板，整体就是一块 182 宽的原版样式窗口。
 * 滚动条平常隐藏，只在「内容溢出且鼠标在该区域内或刚滚动过」时显示。
 */
public class OrderScreen extends AbstractContainerScreen<OrderMenu> {

    /** 原版大箱子界面纹理（176×222：6 行箱子 + 玩家物品栏） */
    private static final ResourceLocation CHEST_TEXTURE =
            new ResourceLocation("minecraft", "textures/gui/container/generic_54.png");

    /** 原版纹理中一行槽位条带的起始 Y（18px 高） */
    private static final int SLOT_SRC_Y = 17;

    private static final int COL_PANEL = 0xFFC6C6C6;
    private static final int COL_SLOT = 0xFF8B8B8B;
    private static final int COL_DARK = 0xFF373737;
    private static final int COL_SHADE = 0xFF555555;
    private static final int COL_WHITE = 0xFFFFFFFF;

    /** 滚轮滚动后滚动条保持显示的时间（毫秒） */
    private static final long SCROLLBAR_REVEAL_MS = 1500L;

    private EditBox searchBox;
    private long scrollRevealUntil;
    private String searchText = "";

    public OrderScreen(OrderMenu menu, Inventory playerInventory, Component title) {
        super(menu, playerInventory, title);
        this.imageWidth = OrderMenu.GUI_WIDTH;
        this.imageHeight = OrderMenu.GUI_HEIGHT;
    }

    @Override
    protected void init() {
        super.init();
        this.leftPos = (this.width - OrderMenu.BODY_WIDTH) / 2;
        this.topPos = (this.height - this.imageHeight) / 2;
        this.searchBox = new EditBox(this.font, this.leftPos + 55, this.topPos + 6, 113, 10, Component.empty());
        this.searchBox.setMaxLength(50);
        this.searchBox.setBordered(false);
        this.searchBox.setTextColor(16777215);
        this.searchBox.setResponder(text -> this.searchText = text == null ? "" : text.trim().toLowerCase());
        this.addRenderableWidget(this.searchBox);

        // 点菜按钮：放在整个边框下方
        int buttonY = this.topPos + OrderMenu.GUI_HEIGHT;
        this.addRenderableWidget(Button.builder(
                        Component.translatable("item.smarter_little_maid.order_menu.order"),
                        b -> NetworkHandler.CHANNEL.sendToServer(new ConfirmOrderPayload(this.menu.containerId)))
                .bounds(this.leftPos + (OrderMenu.BODY_WIDTH - 100) / 2, buttonY, 100, 20)
                .build());
    }

    // ------------------------------------------------------------------
    // 背景绘制
    // ------------------------------------------------------------------

    @Override
    protected void renderBg(GuiGraphics graphics, float partialTick, int mouseX, int mouseY) {
        int x = this.leftPos;
        int y = this.topPos;

        // ---- 主体：原版箱子纹理切片拼接（宽度 BODY_WIDTH）----
        // 顶栏（标题区，含左右上圆角）
        renderHeaderBand(graphics, x, y);
        // 主区 12 行：重复原版纹理里的一行槽位
        for (int row = 0; row < OrderMenu.STORAGE_ROWS; row++) {
            renderBand(graphics, x, y + OrderMenu.HEADER_HEIGHT + row * OrderMenu.SLOT_PITCH,
                    SLOT_SRC_Y, OrderMenu.SLOT_PITCH);
        }
        // 间隔带（原版箱子与玩家物品栏之间的空白带）
        int gapY = y + OrderMenu.HEADER_HEIGHT + OrderMenu.STORAGE_ROWS * OrderMenu.SLOT_PITCH;
        renderBand(graphics, x, gapY, 126, OrderMenu.ROW_GAP);
        // 下方隔开的 2 行
        int separatedY = gapY + OrderMenu.ROW_GAP;
        for (int row = 0; row < OrderMenu.SEPARATED_ROWS; row++) {
            renderBand(graphics, x, separatedY + row * OrderMenu.SLOT_PITCH, 139, OrderMenu.SLOT_PITCH);
        }
        // 底边（含左右下圆角）
        int bottomY = separatedY + OrderMenu.SEPARATED_ROWS * OrderMenu.SLOT_PITCH;
        renderBottomBand(graphics, x, bottomY);

        // 搜索框浅灰底：右缘与第 9 列格子对齐（x=168）；上下各留 2px 间隙
        graphics.fill(x + 55, y + 5, x + 168, y + 15, COL_SLOT);

        // 两个区域各自的滚动条（平常隐藏）
        renderScrollbars(graphics, mouseX, mouseY);
    }

    /**
     * 标准横向条带（行槽位条 / 间隔带）：左侧取原纹理 0..168，中间补面板色，右侧贴回原版 3px 右边框。
     */
    private void renderBand(GuiGraphics graphics, int x, int y, int srcV, int srcH) {
        graphics.blit(CHEST_TEXTURE, x, y, 0, srcV, 169, srcH);
        graphics.fill(x + 169, y, x + OrderMenu.BODY_WIDTH - 3, y + srcH, COL_PANEL);
        graphics.blit(CHEST_TEXTURE, x + OrderMenu.BODY_WIDTH - 3, y, 173, srcV, 3, srcH);
    }

    /** 顶栏：左侧 10px 含左上圆角，中间平铺顶边（原纹理 x=20..172），右侧 4px 含右上圆角。 */
    private void renderHeaderBand(GuiGraphics graphics, int x, int y) {
        int w = OrderMenu.BODY_WIDTH;
        int h = OrderMenu.HEADER_HEIGHT;
        // 左上圆角 + 左边框
        graphics.blit(CHEST_TEXTURE, x, y, 0, 0, 10, h);
        // 顶边（原纹理 x=20..172 为统一图案，宽 153）
        int px = 10;
        int remaining = w - 14;
        while (remaining > 0) {
            int chunk = Math.min(remaining, 153);
            graphics.blit(CHEST_TEXTURE, x + px, y, 20, 0, chunk, h);
            px += chunk;
            remaining -= chunk;
        }
        // 右上圆角 + 右边框
        graphics.blit(CHEST_TEXTURE, x + w - 4, y, 172, 0, 4, h);
    }

    /** 底边：左侧 10px 含左下圆角，中间平铺底边（原纹理 x=20..171），右侧 4px 含右下圆角。 */
    private void renderBottomBand(GuiGraphics graphics, int x, int y) {
        int w = OrderMenu.BODY_WIDTH;
        int h = OrderMenu.BOTTOM_PAD;
        // 左下圆角 + 左边框
        graphics.blit(CHEST_TEXTURE, x, y, 0, 215, 10, h);
        // 底边（原纹理 x=20..171 为统一图案，宽 152）
        int px = 10;
        int remaining = w - 14;
        while (remaining > 0) {
            int chunk = Math.min(remaining, 152);
            graphics.blit(CHEST_TEXTURE, x + px, y, 20, 215, chunk, h);
            px += chunk;
            remaining -= chunk;
        }
        // 右下圆角 + 右边框
        graphics.blit(CHEST_TEXTURE, x + w - 4, y, 172, 215, 4, h);
    }

    // ------------------------------------------------------------------
    // 滚动条（平常隐藏）
    // ------------------------------------------------------------------

    /** 两个区域各自的滚动条：平常隐藏；内容溢出且鼠标在该区域或刚滚动过时才显示。 */
    private void renderScrollbars(GuiGraphics graphics, int mouseX, int mouseY) {
        int relX = mouseX - this.leftPos;
        int relY = mouseY - this.topPos;
        boolean reveal = System.currentTimeMillis() < this.scrollRevealUntil;
        if (this.menu.isMainScrollable() && (reveal || isOverMainSection(relX, relY))) {
            drawScrollbar(graphics, this.leftPos + OrderMenu.SCROLLBAR_X,
                    this.topPos + OrderMenu.MAIN_TRACK_Y, OrderMenu.MAIN_TRACK_HEIGHT,
                    OrderMenu.STORAGE_ROWS, this.menu.getMainContentRows(), this.menu.getMainScrollRow());
        }
        if (this.menu.isKeepScrollable() && (reveal || isOverKeepSection(relX, relY))) {
            drawScrollbar(graphics, this.leftPos + OrderMenu.SCROLLBAR_X,
                    this.topPos + OrderMenu.KEEP_TRACK_Y, OrderMenu.KEEP_TRACK_HEIGHT,
                    OrderMenu.SEPARATED_ROWS, this.menu.getKeepContentRows(), this.menu.getKeepScrollRow());
        }
    }

    /** 竖直滚动条：凹槽式轨道 + 原版按钮风格的滑块。 */
    private void drawScrollbar(GuiGraphics graphics, int x, int y, int height, int visibleRows, int contentRows, int scrollRow) {
        int w = OrderMenu.SCROLLBAR_WIDTH;
        // 轨道：深色 1px 外框 + 槽位灰底
        graphics.fill(x, y, x + w, y + height, COL_DARK);
        graphics.fill(x + 1, y + 1, x + w - 1, y + height - 1, COL_SLOT);
        // 滑块：高度按 可见行数/内容行数 比例，位置按滚动比例放在凹槽内
        int innerH = height - 2;
        int thumbH = Math.min(innerH, Math.max(10, Math.round(innerH * (visibleRows / (float) contentRows))));
        int maxScroll = Math.max(1, contentRows - visibleRows);
        int thumbY = y + 1 + Math.round((innerH - thumbH) * (scrollRow / (float) maxScroll));
        graphics.fill(x + 1, thumbY, x + w - 1, thumbY + thumbH, COL_PANEL);
        graphics.fill(x + 1, thumbY, x + w - 1, thumbY + 1, COL_WHITE);
        graphics.fill(x + 1, thumbY, x + 2, thumbY + thumbH, COL_WHITE);
        graphics.fill(x + 1, thumbY + thumbH - 1, x + w - 1, thumbY + thumbH, COL_SHADE);
        graphics.fill(x + w - 2, thumbY, x + w - 1, thumbY + thumbH, COL_SHADE);
    }

    private boolean isOverMainSection(int relX, int relY) {
        return relX >= OrderMenu.STORAGE_X - 1 && relX < OrderMenu.BODY_WIDTH - 3
                && relY >= OrderMenu.MAIN_TRACK_Y && relY < OrderMenu.MAIN_TRACK_Y + OrderMenu.MAIN_TRACK_HEIGHT;
    }

    private boolean isOverKeepSection(int relX, int relY) {
        return relX >= OrderMenu.STORAGE_X - 1 && relX < OrderMenu.BODY_WIDTH - 3
                && relY >= OrderMenu.KEEP_TRACK_Y && relY < OrderMenu.KEEP_TRACK_Y + OrderMenu.KEEP_TRACK_HEIGHT;
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollY) {
        if (super.mouseScrolled(mouseX, mouseY, scrollY)) {
            return true;
        }
        int delta = (int) -Math.signum(scrollY);
        if (delta == 0) {
            return false;
        }
        int relX = (int) mouseX - this.leftPos;
        int relY = (int) mouseY - this.topPos;
        int mainDelta = 0;
        int keepDelta = 0;
        if (this.menu.isMainScrollable() && isOverMainSection(relX, relY)) {
            mainDelta = delta;
        } else if (this.menu.isKeepScrollable() && isOverKeepSection(relX, relY)) {
            keepDelta = delta;
        } else {
            return false;
        }
        this.scrollRevealUntil = System.currentTimeMillis() + SCROLLBAR_REVEAL_MS;
        NetworkHandler.CHANNEL.sendToServer(new ScrollOrderMenuPayload(mainDelta, keepDelta));
        return true;
    }

    // ------------------------------------------------------------------
    // 文字与工具提示
    // ------------------------------------------------------------------

    private static boolean matchesSearch(ItemStack stack, String search) {
        return stack.getDisplayName().getString().toLowerCase().contains(search);
    }

    @Override
    protected void renderLabels(GuiGraphics graphics, int mouseX, int mouseY) {
        // 「搜索物品」标签（左边）
        graphics.drawString(this.font, Component.translatable("itemGroup.search"), 8, 6, 0xFF373737, false);
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        // Forge 1.20.1 的 AbstractContainerScreen.renderSlot 是 private，不能覆写；
        // 搜索时把不匹配的槽位临时清空再恢复（槽位背景仍显示），实现实时过滤。
        java.util.List<Slot> hiddenSlots = new java.util.ArrayList<>();
        java.util.List<ItemStack> hiddenStacks = new java.util.ArrayList<>();
        if (!this.searchText.isEmpty()) {
            for (Slot slot : this.menu.slots) {
                ItemStack stack = slot.getItem();
                if (!stack.isEmpty() && !matchesSearch(stack, this.searchText)) {
                    hiddenSlots.add(slot);
                    hiddenStacks.add(stack.copy());
                    slot.set(ItemStack.EMPTY);
                }
            }
        }
        super.render(graphics, mouseX, mouseY, partialTick);
        this.renderTooltip(graphics, mouseX, mouseY);
        for (int i = 0; i < hiddenSlots.size(); i++) {
            hiddenSlots.get(i).set(hiddenStacks.get(i));
        }
    }
}
