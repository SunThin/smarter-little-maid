package sunthin.smarter_little_maid.client;

import me.shedaniel.clothconfig2.gui.entries.DropdownBoxEntry;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;

import java.util.Optional;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * 带「清除」按钮的下拉框：把 Cloth Config 自带的 reset 按钮换成「清除」，
 * 点击后清空选择（并把显示置空）。
 */
public class ClearableDropdownBoxEntry extends DropdownBoxEntry<String> {

    @SuppressWarnings("deprecation")
    public ClearableDropdownBoxEntry(
            Component fieldName,
            String value,
            Supplier<Optional<Component[]>> tooltipSupplier,
            boolean requiresRestart,
            Supplier<String> defaultValue,
            Consumer<String> saveConsumer,
            Iterable<String> selections,
            Component clearButtonText,
            Runnable clearAction) {
        super(
                fieldName,
                Component.empty(),
                tooltipSupplier,
                requiresRestart,
                defaultValue,
                saveConsumer,
                selections,
                new DefaultSelectionTopCellElement<>(value, s -> s, Component::literal),
                new DefaultSelectionCellCreator<>(Component::literal)
        );
        this.resetButton = Button.builder(clearButtonText, widget -> {
            clearAction.run();
            this.selectionElement.getTopRenderer().setValue("");
        }).bounds(0, 0, Minecraft.getInstance().font.width(clearButtonText) + 6, 20).build();
    }
}
