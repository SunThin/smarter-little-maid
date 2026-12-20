package sunthin.smarter_little_maid.ai;

import com.github.tartaricacid.touhoulittlemaid.api.task.IMaidTask;
import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;
import com.google.common.collect.Lists;
import com.mojang.datafixers.util.Pair;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.entity.ai.behavior.BehaviorControl;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;
import sunthin.smarter_little_maid.Smarter_little_maid;
import sunthin.smarter_little_maid.config.AiConfigData;
import sunthin.smarter_little_maid.config.AiConfigRegistry;
import sunthin.smarter_little_maid.item.ModItems;

import java.util.List;

/**
 * 更聪明的仓管：开启「女仆仓管」后出现在工作模式里，配合仓库簿和点货单管理仓库。
 * 具体仓管行为后续实现，目前仅作为工作模式占位（无实际 AI）。
 */
public class SmartWarehouseTask implements IMaidTask {

    private static final ResourceLocation UID =
            ResourceLocation.fromNamespaceAndPath(Smarter_little_maid.MODID, "smart_warehouse");

    @Override
    public ResourceLocation getUid() {
        return UID;
    }

    @Override
    public ItemStack getIcon() {
        return ModItems.WAREHOUSE_BOOK.get().getDefaultInstance();
    }

    @Override
    @Nullable
    public SoundEvent getAmbientSound(EntityMaid maid) {
        return null;
    }

    @Override
    public List<Pair<Integer, BehaviorControl<? super EntityMaid>>> createBrainTasks(EntityMaid maid) {
        // 常态坐到记录的坐垫上；优先级 5（低于吃饭/要饭任务，与钓鱼找座一致）
        return Lists.newArrayList(Pair.of(5, new SmartWarehouseSitTask(0.6f)));
    }

    @Override
    public boolean enableLookAndRandomWalk(EntityMaid maid) {
        return false; // 工作时别游走
    }

    @Override
    public boolean isHidden(EntityMaid maid) {
        AiConfigData config = AiConfigRegistry.resolve(maid);
        return config == null || !config.warehouseManagement;
    }
}
