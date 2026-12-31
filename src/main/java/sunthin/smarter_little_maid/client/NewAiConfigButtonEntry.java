package sunthin.smarter_little_maid.client;

import me.shedaniel.clothconfig2.gui.entries.TooltipListEntry;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.narration.NarratableEntry;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Optional;

/**
 * 一个「字段名 + 按钮」的配置行，点击按钮立即执行动作（无状态、不参与保存）。
 * 可选 tooltip（悬浮提示）。
 */
public class NewAiConfigButtonEntry extends TooltipListEntry<Boolean> {

    private final Button button;
    private final List<AbstractWidget> widgets;

    public NewAiConfigButtonEntry(Component fieldName, Component buttonText, Runnable onPress) {
        this(fieldName, buttonText, null, onPress);
    }

    public NewAiConfigButtonEntry(Component fieldName, Component buttonText, @Nullable Component tooltip, Runnable onPress) {
        super(fieldName, () -> tooltip != null ? Optional.of(new Component[]{tooltip}) : Optional.empty(), false);
        this.button = Button.builder(buttonText, widget -> onPress.run())
                .bounds(0, 0, 150, 20)
                .build();
        this.widgets = List.of(button);
    }

    @Override
    public boolean isEdited() {
        return false;
    }

    @Override
    public Boolean getValue() {
        return false;
    }

    @Override
    public Optional<Boolean> getDefaultValue() {
        return Optional.empty();
    }

    @Override
    public void render(GuiGraphics graphics, int index, int y, int x, int entryWidth, int entryHeight,
                       int mouseX, int mouseY, boolean isHovered, float delta) {
        super.render(graphics, index, y, x, entryWidth, entryHeight, mouseX, mouseY, isHovered, delta);
        Component displayedFieldName = getDisplayedFieldName();
        graphics.drawString(Minecraft.getInstance().font, displayedFieldName.getVisualOrderText(), x, y + 6, getPreferredTextColor());
        this.button.active = isEditable();
        this.button.setX(x + entryWidth - 150);
        this.button.setY(y);
        this.button.setWidth(150);
        this.button.render(graphics, mouseX, mouseY, delta);
    }

    @Override
    public List<? extends GuiEventListener> children() {
        return widgets;
    }

    @Override
    public List<? extends NarratableEntry> narratables() {
        return widgets;
    }
}
