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
import sunthin.smarter_little_maid.inventory.ChecklistMenu;
import sunthin.smarter_little_maid.network.ConfirmChecklistPayload;
import sunthin.smarter_little_maid.network.NetworkHandler;
import sunthin.smarter_little_maid.network.ScrollChecklistPayload;

/**
 * 点货单界面：直接使用原版箱子界面纹理 generic_54.png。
 * 原版纹理只有 6 行箱子，这里按「顶栏 + 单行槽位循环 + 间隔带 + 隔开的三行 + 底边」拼接，
 * 行数随意扩展；右侧 3×3 九宫格面板复用同一张纹理的边框像素和单个槽位像素。
 * 主体右侧加宽出 6px，供主存储区（11 行）和下方区域（3 行）各自的细滚动条使用；
 * 滚动条平常隐藏，只在「内容溢出且鼠标在该区域内或刚滚动过」时显示。
 */
public class ChecklistScreen extends AbstractContainerScreen<ChecklistMenu> {

    /** 原版大箱子界面纹理（176×222：6 行箱子 + 玩家物品栏） */
    private static final ResourceLocation CHEST_TEXTURE =
            new ResourceLocation("minecraft", "textures/gui/container/generic_54.png");

    /** 原版纹理中单个槽位的 18×18 像素块起点 */
    private static final int SLOT_SRC_X = 7;
    private static final int SLOT_SRC_Y = 17;

    private static final int COL_PANEL = 0xFFC6C6C6;
    private static final int COL_SLOT = 0xFF8B8B8B;
    private static final int COL_DARK = 0xFF373737;
    private static final int COL_SHADE = 0xFF555555;
    private static final int COL_BLACK = 0xFF000000;
    private static final int COL_WHITE = 0xFFFFFFFF;

    /** 滚轮滚动后滚动条保持显示的时间（毫秒） */
    private static final long SCROLLBAR_REVEAL_MS = 1500L;

    private EditBox searchBox;
    private long scrollRevealUntil;
    private String searchText = "";

    public ChecklistScreen(ChecklistMenu menu, Inventory playerInventory, Component title) {
        super(menu, playerInventory, title);
        this.imageWidth = ChecklistMenu.GUI_WIDTH;
        this.imageHeight = ChecklistMenu.GUI_HEIGHT;
    }

    @Override
    protected void init() {
        super.init();
        // 主体（BODY_WIDTH 宽）居中，右侧九宫格面板向右延伸
        this.leftPos = (this.width - ChecklistMenu.BODY_WIDTH) / 2;
        this.topPos = (this.height - this.imageHeight) / 2;
        this.searchBox = new EditBox(this.font, this.leftPos + 55, this.topPos + 6, 113, 10, Component.empty());
        this.searchBox.setMaxLength(50);
        this.searchBox.setBordered(false);
        this.searchBox.setTextColor(16777215);
        this.searchBox.setResponder(text -> this.searchText = text == null ? "" : text.trim().toLowerCase());
        this.addRenderableWidget(this.searchBox);

        // 确认按钮：放在整个边框下方
        int buttonY = this.topPos + ChecklistMenu.GUI_HEIGHT;
        this.addRenderableWidget(Button.builder(
                        Component.translatable("item.smarter_little_maid.checklist.confirm"),
                        b -> {
                            NetworkHandler.CHANNEL.sendToServer(new ConfirmChecklistPayload(this.menu.containerId));
                        })
                .bounds(this.leftPos + (ChecklistMenu.BODY_WIDTH - 100) / 2, buttonY, 100, 20)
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
        // 主存储区 11 行：重复原版纹理里的一行槽位
        for (int row = 0; row < ChecklistMenu.STORAGE_ROWS; row++) {
            renderBand(graphics, x, y + ChecklistMenu.HEADER_HEIGHT + row * ChecklistMenu.SLOT_PITCH,
                    SLOT_SRC_Y, ChecklistMenu.SLOT_PITCH);
        }
        // 间隔带（原版箱子与玩家物品栏之间的空白带）
        int gapY = y + ChecklistMenu.HEADER_HEIGHT + ChecklistMenu.STORAGE_ROWS * ChecklistMenu.SLOT_PITCH;
        renderBand(graphics, x, gapY, 126, ChecklistMenu.ROW_GAP);
        // 下方隔开的 3 行（同样是存储行，不是快捷栏）
        int separatedY = gapY + ChecklistMenu.ROW_GAP;
        for (int row = 0; row < ChecklistMenu.SEPARATED_ROWS; row++) {
            renderBand(graphics, x, separatedY + row * ChecklistMenu.SLOT_PITCH, 139, ChecklistMenu.SLOT_PITCH);
        }
        // 底边（含左右下圆角）
        int bottomY = separatedY + ChecklistMenu.SEPARATED_ROWS * ChecklistMenu.SLOT_PITCH;
        renderBottomBand(graphics, x, bottomY);

        // ---- 右上角 3×3 面板 ----
        renderGridTab(graphics, x + ChecklistMenu.BODY_WIDTH, y);
        // 面板底边与主体右边相交的内直角做圆角过渡
        renderInnerCorner(graphics, x + ChecklistMenu.BODY_WIDTH, y + ChecklistMenu.TAB_HEIGHT);

        // 搜索框浅灰底：右缘与第 9 列格子对齐（x=168）；顶边 y=2、第一行格子顶端 y=17，
        // 中间 14px 按 2 + 10 + 2 分配，搜索框上下各留 2px 间隙
        graphics.fill(x + 55, y + 5, x + 168, y + 15, COL_SLOT);

        // 两个区域各自的滚动条（平常隐藏）
        renderScrollbars(graphics, mouseX, mouseY);
    }

    /**
     * 标准横向条带（行槽位条 / 间隔带）：左侧取原纹理 0..168（左边框 + 9 列槽位/面板），
     * 中间补面板色，右侧贴回原版 3px 右边框（阴影 2 + 黑 1）。
     */
    private void renderBand(GuiGraphics graphics, int x, int y, int srcV, int srcH) {
        graphics.blit(CHEST_TEXTURE, x, y, 0, srcV, 169, srcH);
        graphics.fill(x + 169, y, x + ChecklistMenu.BODY_WIDTH - 3, y + srcH, COL_PANEL);
        graphics.blit(CHEST_TEXTURE, x + ChecklistMenu.BODY_WIDTH - 3, y, 173, srcV, 3, srcH);
    }

    /** 顶栏：左侧 10px 含左上圆角，中间平铺顶边（原纹理 x=20..172），右侧 4px 含右上圆角。 */
    private void renderHeaderBand(GuiGraphics graphics, int x, int y) {
        int w = ChecklistMenu.BODY_WIDTH;
        int h = ChecklistMenu.HEADER_HEIGHT;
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
        int w = ChecklistMenu.BODY_WIDTH;
        int h = ChecklistMenu.BOTTOM_PAD;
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

    /**
     * 右侧九宫格面板：顶部和左侧第一行槽位对齐，底边只包住 3 行，不向下延伸。
     * 面板边框和槽位都取自原版箱子纹理。
     */
    private void renderGridTab(GuiGraphics graphics, int tabLeft, int tabTop) {
        int w = ChecklistMenu.TAB_WIDTH;
        int h = ChecklistMenu.TAB_HEIGHT;
        int right = tabLeft + w;

        // 面板底色：顺带盖住主体在这一段的右边框，让两块连成一个整体窗口
        graphics.fill(tabLeft - 3, tabTop + 3, right - 3, tabTop + h - 3, COL_PANEL);
        // 顶边（从主体右上角开始连续延伸）
        graphics.blit(CHEST_TEXTURE, tabLeft - 3, tabTop, 20, 0, w - 1, 3);
        // 右上圆角
        graphics.blit(CHEST_TEXTURE, right - 4, tabTop, 172, 0, 4, 4);
        // 右边
        graphics.blit(CHEST_TEXTURE, right - 3, tabTop + 4, 173, 4, 3, h - 7);
        // 右下圆角
        graphics.blit(CHEST_TEXTURE, right - 4, tabTop + h - 3, 172, 219, 4, 3);
        // 底边
        graphics.blit(CHEST_TEXTURE, tabLeft - 3, tabTop + h - 3, 20, 219, w - 1, 3);

        // 3×3 槽位（取原版纹理中的单个槽位 18×18）
        for (int row = 0; row < 3; row++) {
            for (int col = 0; col < 3; col++) {
                graphics.blit(CHEST_TEXTURE, tabLeft + 3 + col * ChecklistMenu.SLOT_PITCH,
                        tabTop + ChecklistMenu.HEADER_HEIGHT + row * ChecklistMenu.SLOT_PITCH,
                        SLOT_SRC_X, SLOT_SRC_Y, 18, 18);
            }
        }
    }

    /**
     * 九宫格面板底边与主体右边相交的内直角：用半径 3px 的圆弧做平滑过渡。
     * 直角顶点（cx-1, cy-1）内侧补一小块圆角材料，边框沿用原版「黑 1px + 阴影 2px + 面板」的层次。
     */
    private void renderInnerCorner(GuiGraphics graphics, int cx, int cy) {
        final int r = 3;
        float centerX = cx + r;
        float centerY = cy + r;
        for (int py = cy - 3; py <= cy + r + 1; py++) {
            for (int px = cx - 3; px <= cx + r + 1; px++) {
                float dx = px + 0.5F - centerX;
                float dy = py + 0.5F - centerY;
                float dist = (float) Math.sqrt(dx * dx + dy * dy);
                boolean inNotch = px >= cx && py >= cy;
                if (inNotch) {
                    // 缺口里只保留圆弧到直角顶点之间的小块材料，圆弧内侧保持透明
                    if (px > cx + r || py > cy + r || dist < r) {
                        continue;
                    }
                }
                float d = Math.abs(dist - r);
                int color;
                if (d <= 1.0F) {
                    color = COL_BLACK;
                } else if (d <= 3.0F) {
                    color = COL_SHADE;
                } else {
                    color = COL_PANEL;
                }
                graphics.fill(px, py, px + 1, py + 1, color);
            }
        }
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
            drawScrollbar(graphics, this.leftPos + ChecklistMenu.SCROLLBAR_X,
                    this.topPos + ChecklistMenu.MAIN_TRACK_Y, ChecklistMenu.MAIN_TRACK_HEIGHT,
                    ChecklistMenu.STORAGE_ROWS, this.menu.getMainContentRows(), this.menu.getMainScrollRow());
        }
        if (this.menu.isKeepScrollable() && (reveal || isOverKeepSection(relX, relY))) {
            drawScrollbar(graphics, this.leftPos + ChecklistMenu.SCROLLBAR_X,
                    this.topPos + ChecklistMenu.KEEP_TRACK_Y, ChecklistMenu.KEEP_TRACK_HEIGHT,
                    ChecklistMenu.SEPARATED_ROWS, this.menu.getKeepContentRows(), this.menu.getKeepScrollRow());
        }
    }

    /** 竖直滚动条：凹槽式轨道 + 原版按钮风格的滑块。 */
    private void drawScrollbar(GuiGraphics graphics, int x, int y, int height, int visibleRows, int contentRows, int scrollRow) {
        int w = ChecklistMenu.SCROLLBAR_WIDTH;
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
        return relX >= ChecklistMenu.STORAGE_X - 1 && relX < ChecklistMenu.BODY_WIDTH - 3
                && relY >= ChecklistMenu.MAIN_TRACK_Y && relY < ChecklistMenu.MAIN_TRACK_Y + ChecklistMenu.MAIN_TRACK_HEIGHT;
    }

    private boolean isOverKeepSection(int relX, int relY) {
        return relX >= ChecklistMenu.STORAGE_X - 1 && relX < ChecklistMenu.BODY_WIDTH - 3
                && relY >= ChecklistMenu.KEEP_TRACK_Y && relY < ChecklistMenu.KEEP_TRACK_Y + ChecklistMenu.KEEP_TRACK_HEIGHT;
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
        NetworkHandler.CHANNEL.sendToServer(new ScrollChecklistPayload(mainDelta, keepDelta));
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
        // 「保留物品」标签：左对齐右侧 3×3 格子的左边缘
        graphics.drawString(this.font, Component.translatable("item.smarter_little_maid.checklist.keep_items"),
                ChecklistMenu.GRID_X, 6, 0xFF373737, false);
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
