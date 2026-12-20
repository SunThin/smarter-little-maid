package sunthin.smarter_little_maid.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import sunthin.smarter_little_maid.item.WarehouseBookItem;
import sunthin.smarter_little_maid.item.KitchenBookItem;
import sunthin.smarter_little_maid.network.BinderModePayload;

/**
 * 绑定器的「选择绑定类型」界面：蹲下右键弹出，三个按钮选中后发网络包并关闭。
 */
public class BinderModeScreen extends Screen {

    public enum Type { STORAGE, WORK }

    private final Type type;

    public BinderModeScreen(Type type) {
        super(Component.translatable("item.smarter_little_maid.binder.select_title"));
        this.type = type;
    }

    @Override
    protected void init() {
        super.init();
        int cx = this.width / 2;
        int cy = this.height / 2 - 20;

        String[] modes;
        String[] keys;
        if (type == Type.STORAGE) {
            modes = new String[]{WarehouseBookItem.MODE_STORE, WarehouseBookItem.MODE_RETRIEVE};
            keys = new String[]{"item.smarter_little_maid.binder.mode_store", "item.smarter_little_maid.binder.mode_retrieve"};
        } else {
            modes = new String[]{KitchenBookItem.MODE_WORK, KitchenBookItem.MODE_STORE};
            keys = new String[]{"item.smarter_little_maid.binder.mode_work", "item.smarter_little_maid.binder.mode_work_store"};
        }

        for (int i = 0; i < modes.length; i++) {
            final String mode = modes[i];
            String key = keys[i];
            this.addRenderableWidget(Button.builder(
                            Component.translatable(key),
                            b -> {
                                Minecraft mc = Minecraft.getInstance();
                                if (mc.player != null) {
                                    ItemStack held = mc.player.getMainHandItem();
                                    if (held.getItem() instanceof KitchenBookItem) {
                                        KitchenBookItem.writeMode(held, mode);
                                    } else if (held.getItem() instanceof WarehouseBookItem) {
                                        WarehouseBookItem.writeMode(held, mode);
                                    }
                                }
                                if (mc.getConnection() != null) {
                                    mc.getConnection().send(new BinderModePayload(mode));
                                }
                                mc.setScreen(null);
                            })
                    .bounds(cx - 60, cy + i * 25, 120, 20)
                    .build());
        }
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.render(graphics, mouseX, mouseY, partialTick);
        graphics.drawCenteredString(this.font, this.title, this.width / 2, this.height / 2 - 40, 0xFFFFFF);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
