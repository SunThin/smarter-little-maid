package sunthin.smarter_little_maid.ai;

import com.github.tartaricacid.touhoulittlemaid.api.task.IMaidTask;
import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;
import com.mojang.datafixers.util.Pair;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.entity.ai.behavior.BehaviorControl;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.jetbrains.annotations.Nullable;
import sunthin.smarter_little_maid.Smarter_little_maid;

import java.util.Collections;
import java.util.List;

/**
 * 攻击命令专用任务：攻击工具执行期间切到它，禁用「慌乱逃跑 AI」和随机走动，
 * 实际的寻路 + 近战由 {@link AttackTargetTasks} 自己驱动，不依赖前置 TaskAttack。
 */
public final class AttackCommandTask implements IMaidTask {

    public static final AttackCommandTask INSTANCE = new AttackCommandTask();
    private static final ResourceLocation UID =
            ResourceLocation.fromNamespaceAndPath(Smarter_little_maid.MODID, "attack_command");

    private AttackCommandTask() {
    }

    @Override
    public ResourceLocation getUid() {
        return UID;
    }

    @Override
    public ItemStack getIcon() {
        return Items.IRON_SWORD.getDefaultInstance();
    }

    @Override
    @Nullable
    public SoundEvent getAmbientSound(EntityMaid maid) {
        return null;
    }

    @Override
    public List<Pair<Integer, BehaviorControl<? super EntityMaid>>> createBrainTasks(EntityMaid maid) {
        return Collections.emptyList();
    }

    @Override
    public boolean enablePanic(EntityMaid maid) {
        return false;
    }

    @Override
    public boolean enableLookAndRandomWalk(EntityMaid maid) {
        return false;
    }

    @Override
    public boolean isHidden(EntityMaid maid) {
        return true;
    }
}
