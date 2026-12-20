package sunthin.smarter_little_maid.ai;

import com.github.tartaricacid.touhoulittlemaid.api.task.IMaidTask;
import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;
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
import sunthin.smarter_little_maid.compat.CompatMods;
import sunthin.smarter_little_maid.config.AiConfigData;
import sunthin.smarter_little_maid.config.AiConfigRegistry;

import java.util.Collections;
import java.util.List;

/**
 * 更聪明的测量：开启「女仆测量」后出现的工作模式，配合测量学模组进行测绘作业。
 * 具体测绘行为后续实现，目前仅作为工作模式占位（图标用测量学的全站仪）。
 */
public class SmartSurveyingTask implements IMaidTask {

    private static final ResourceLocation UID =
            ResourceLocation.fromNamespaceAndPath(Smarter_little_maid.MODID, "smart_surveying");

    @Override
    public ResourceLocation getUid() {
        return UID;
    }

    @Override
    public ItemStack getIcon() {
        // 单向兼容：运行时按注册名查测量学的全站仪，避免硬依赖测量学模组
        Item item = BuiltInRegistries.ITEM.get(
                ResourceLocation.fromNamespaceAndPath("surveying", "total_station"));
        if (item == null || item == Items.AIR) {
            return new ItemStack(Items.COMPASS); // 测量学未装时的兜底（正常不会走到）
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
        return Collections.emptyList(); // 测绘行为后续实现，目前占位
    }

    @Override
    public boolean isHidden(EntityMaid maid) {
        if (!CompatMods.surveying) {
            return true; // 没装测量学，隐藏
        }
        AiConfigData config = AiConfigRegistry.resolve(maid);
        return config == null || !config.maidMeasure;
    }
}
