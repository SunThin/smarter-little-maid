package sunthin.smarter_little_maid.ai;

import com.github.tartaricacid.touhoulittlemaid.ai.agent.tool.ITool;
import com.github.tartaricacid.touhoulittlemaid.ai.manager.entity.LLMCallback;
import com.github.tartaricacid.touhoulittlemaid.ai.service.function.schema.parameter.ObjectParameter;
import com.github.tartaricacid.touhoulittlemaid.ai.service.function.schema.parameter.Parameter;
import com.github.tartaricacid.touhoulittlemaid.ai.service.function.schema.parameter.StringParameter;
import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.items.ItemHandlerHelper;

import java.util.Locale;
import java.util.Optional;

/**
 * 装备物品：把女仆背包里的物品切换到主手或副手。
 */
public class EquipItemTool implements ITool<EquipItemTool.Result> {

    public static final String TOOL_ID = "equip_item";

    private static final String TOOL_DESC = """
            Equip an item from the maid's inventory to her main hand or off hand.
            item: the English item id, e.g. "iron_sword", "shield", "bread".
            hand: (optional) "main" or "off". Leave empty for main hand.
            """.trim();

    private static final Codec<Result> CODEC = RecordCodecBuilder.create(instance ->
            instance.group(
                            Codec.STRING.fieldOf("item").forGetter(Result::item),
                            Codec.STRING.optionalFieldOf("hand").forGetter(r -> Optional.ofNullable(r.hand()))
                    )
                    .apply(instance, (item, hand) -> new Result(item, hand.orElse(null))));

    @Override
    public String id() {
        return TOOL_ID;
    }

    @Override
    public String summary(EntityMaid maid) {
        return TOOL_DESC;
    }

    @Override
    public Parameter parameters(ObjectParameter root, EntityMaid maid) {
        StringParameter item = StringParameter.create();
        item.setDescription("English item id");
        root.addProperties("item", item);

        StringParameter hand = StringParameter.create();
        hand.setDescription("\"main\" or \"off\" hand. Leave empty for main hand.");
        root.addProperties("hand", hand, false);
        return root;
    }

    @Override
    public Codec<Result> codec() {
        return CODEC;
    }

    @Override
    public LLMCallback onCall(String toolId, Result result, LLMCallback callback) {
        EntityMaid maid = callback.getMaid();
        InteractionHand hand = resolveHand(result.hand());
        ItemStack extracted = extractItem(maid, result.item());
        if (extracted.isEmpty()) {
            return callback.addToolResult("Item not found in maid's inventory: " + result.item(), toolId);
        }
        // 旧手持物品放回背包（放不下就丢到地上）
        ItemStack oldHand = maid.getItemInHand(hand);
        maid.setItemInHand(hand, extracted);
        if (!oldHand.isEmpty()) {
            ItemStack leftover = ItemHandlerHelper.insertItemStacked(maid.getAvailableBackpackInv(), oldHand, false);
            if (!leftover.isEmpty()) {
                maid.spawnAtLocation(leftover);
            }
        }
        String handName = hand == InteractionHand.MAIN_HAND ? "main hand" : "off hand";
        return callback.addToolResult("Equipped " + extracted.getDisplayName().getString() + " in " + handName, toolId);
    }

    private static InteractionHand resolveHand(String hand) {
        if (hand != null && hand.toLowerCase(Locale.ROOT).contains("off")) {
            return InteractionHand.OFF_HAND;
        }
        return InteractionHand.MAIN_HAND;
    }

    private static ItemStack extractItem(EntityMaid maid, String item) {
        String itemName = item == null ? "" : item.toLowerCase(Locale.ROOT);
        IItemHandler inv = maid.getAvailableBackpackInv();
        for (int slot = 0; slot < inv.getSlots(); slot++) {
            ItemStack stack = inv.getStackInSlot(slot);
            if (stack.isEmpty()) {
                continue;
            }
            String registryName = BuiltInRegistries.ITEM.getKey(stack.getItem()).toString().toLowerCase(Locale.ROOT);
            String displayName = stack.getDisplayName().getString().toLowerCase(Locale.ROOT);
            if (!registryName.contains(itemName) && !displayName.contains(itemName)) {
                continue;
            }
            ItemStack extracted = inv.extractItem(slot, stack.getCount(), false);
            if (!extracted.isEmpty()) {
                return extracted;
            }
        }
        return ItemStack.EMPTY;
    }

    @Override
    public String invocationSummary(Result result) {
        if (result.hand() != null && !result.hand().isBlank()) {
            return "equip " + result.item() + " in " + result.hand();
        }
        return "equip " + result.item();
    }

    public record Result(String item, String hand) {
    }
}
