package sunthin.smarter_little_maid.client;

import com.github.tartaricacid.touhoulittlemaid.init.InitItems;
import com.github.tartaricacid.touhoulittlemaid.item.AbstractStoreMaidItem;
import net.minecraft.ChatFormatting;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.entity.player.ItemTooltipEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import sunthin.smarter_little_maid.Smarter_little_maid;
import sunthin.smarter_little_maid.data.MaidUuid;

import java.util.UUID;

/**
 * 当魂符装着女仆时，在物品 tooltip 里显示女仆的唯一标识 UUID。
 */
@Mod.EventBusSubscriber(modid = Smarter_little_maid.MODID, value = Dist.CLIENT)
public final class SmartSlabTooltip {

    private SmartSlabTooltip() {
    }

    @SubscribeEvent
    public static void onItemTooltip(ItemTooltipEvent event) {
        ItemStack stack = event.getItemStack();
        if (stack.getItem() != InitItems.SMART_SLAB_HAS_MAID.get()) {
            return;
        }
        UUID uuid = readMaidUuid(stack);
        if (uuid != null) {
            event.getToolTip().add(Component.translatable("tooltip.smarter_little_maid.maid_uuid")
                    .append(": ")
                    .append(Component.literal(uuid.toString()))
                    .withStyle(ChatFormatting.GRAY));
        }
    }

    private static UUID readMaidUuid(ItemStack stack) {
        CompoundTag maidInfo = AbstractStoreMaidItem.getMaidData(stack);
        if (maidInfo == null || maidInfo.isEmpty()) {
            return null;
        }
        return MaidUuid.readFromNbt(maidInfo);
    }
}
