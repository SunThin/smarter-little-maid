package sunthin.smarter_little_maid.ai.cook;

import net.minecraft.resources.ResourceLocation;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** 烹饪能力注册表：capabilityId → ICookCapability。兼容模块在启动时注册。 */
public final class CookCapabilityRegistry {

    private static final Map<ResourceLocation, ICookCapability> CAPS = new LinkedHashMap<>();

    private CookCapabilityRegistry() {
    }

    public static void register(ICookCapability capability) {
        CAPS.put(capability.getId(), capability);
    }

    public static ICookCapability get(ResourceLocation id) {
        return CAPS.get(id);
    }

    public static List<ICookCapability> all() {
        return new ArrayList<>(CAPS.values());
    }
}
