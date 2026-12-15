package sunthin.smarter_little_maid.data;

import com.github.tartaricacid.touhoulittlemaid.api.entity.data.TaskDataKey;
import com.github.tartaricacid.touhoulittlemaid.entity.data.TaskDataRegister;
import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;
import com.mojang.serialization.Codec;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import sunthin.smarter_little_maid.Smarter_little_maid;

import javax.annotation.Nullable;
import java.util.UUID;

/**
 * 女仆唯一标识（UUID）。
 * <p>
 * 通过前置的 TaskData 机制注册，随女仆 NBT 持久化；魂符装/放、胶片复活都会保留，
 * 因此这个标识跨「装进魂符 / 从魂符放出 / 死亡复活」保持稳定。
 */
public final class MaidUuid {
    private static final ResourceLocation KEY = ResourceLocation.fromNamespaceAndPath(Smarter_little_maid.MODID, "maid_uuid");
    // 存成可读字符串，同时保证 Codec 编码结果是 CompoundTag（TaskDataKey 要求）
    private static final Codec<UUID> CODEC = Codec.STRING.xmap(UUID::fromString, UUID::toString).fieldOf("uuid").codec();

    private static TaskDataKey<UUID> DATA_KEY;

    private MaidUuid() {
    }

    public static void register(TaskDataRegister register) {
        DATA_KEY = register.register(KEY, CODEC);
    }

    public static UUID getOrCreate(EntityMaid maid) {
        return maid.getOrCreateData(DATA_KEY, UUID.randomUUID());
    }

    @Nullable
    public static UUID get(EntityMaid maid) {
        return maid.getData(DATA_KEY);
    }

    /**
     * 从「女仆完整 NBT」（例如魂符 / 胶片 MAID_INFO 里存的那份）里读取标识。
     */
    @Nullable
    public static UUID readFromNbt(CompoundTag maidTag) {
        if (DATA_KEY == null) {
            return null;
        }
        CompoundTag taskData = maidTag.getCompound("MaidTaskDataMaps");
        CompoundTag uuidTag = taskData.getCompound(KEY.toString());
        if (uuidTag.isEmpty()) {
            return null;
        }
        return DATA_KEY.readSaveData(uuidTag);
    }
}
