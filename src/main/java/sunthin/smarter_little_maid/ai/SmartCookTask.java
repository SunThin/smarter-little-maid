package sunthin.smarter_little_maid.ai;

import com.github.tartaricacid.touhoulittlemaid.api.task.IMaidTask;
import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;
import com.google.common.collect.Lists;
import com.mojang.datafixers.util.Pair;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.entity.ai.behavior.BehaviorControl;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.jetbrains.annotations.Nullable;
import sunthin.smarter_little_maid.Smarter_little_maid;
import sunthin.smarter_little_maid.ai.SmartCookSitTask;
import sunthin.smarter_little_maid.compat.CompatMods;
import sunthin.smarter_little_maid.config.AiConfigData;
import sunthin.smarter_little_maid.config.AiConfigRegistry;

import java.util.List;

/**
 * 更聪明的大厨：开启「女仆大厨」后出现的工作模式，配合森罗物语：厨房模组制作更复杂的菜品。
 * 具体做菜行为后续实现，目前仅作为工作模式占位（图标用森罗物语：厨房的炒锅）。
 */
public class SmartCookTask implements IMaidTask {

    private static final ResourceLocation UID =
            ResourceLocation.fromNamespaceAndPath(Smarter_little_maid.MODID, "smart_cook");

    @Override
    public ResourceLocation getUid() {
        return UID;
    }

    @Override
    public ItemStack getIcon() {
        // 单向兼容：运行时按注册名查森罗物语：厨房的炒锅，避免硬依赖该模组
        Item item = BuiltInRegistries.ITEM.get(
                ResourceLocation.fromNamespaceAndPath("kaleidoscope_cookery", "pot"));
        if (item == null || item == Items.AIR) {
            return new ItemStack(Items.COMPASS); // 该模组未装时的兜底（正常不会走到）
        }
        return new ItemStack(item);
    }

    @Override
    @Nullable
    public SoundEvent getAmbientSound(EntityMaid maid) {
        return null;
    }

    @Override
    public List<Pair<Integer, BehaviorControl<? super EntityMaid>>> createBrainTasks(EntityMaid maid) {
        // 常态坐到记录的坐垫上；优先级 5（与厨师/仓管坐垫一致）
        return Lists.newArrayList(Pair.of(5, new SmartCookSitTask(0.6f)));
    }

    @Override
    public boolean enableLookAndRandomWalk(EntityMaid maid) {
        return false; // 工作时别游走
    }

    @Override
    public boolean isHidden(EntityMaid maid) {
        if (!CompatMods.kaleidoscopeCookery) {
            return true; // 没装森罗物语：厨房，隐藏
        }
        AiConfigData config = AiConfigRegistry.resolve(maid);
        return config == null || !config.maidCook;
    }
}
