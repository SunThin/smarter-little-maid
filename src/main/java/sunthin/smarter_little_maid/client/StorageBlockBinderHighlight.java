package sunthin.smarter_little_maid.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.Shapes;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import sunthin.smarter_little_maid.Smarter_little_maid;
import sunthin.smarter_little_maid.item.StorageBlockBinderItem;

import java.util.List;

/**
 * 拿着存储方块绑定器时，把记录的方块坐标渲染成边框：绿色 = 存入，红色 = 取出。
 */
@EventBusSubscriber(modid = Smarter_little_maid.MODID, value = Dist.CLIENT)
public final class StorageBlockBinderHighlight {

    private StorageBlockBinderHighlight() {
    }

    @SubscribeEvent
    public static void onRenderLevelStage(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        Player player = mc.player;
        if (player == null || mc.level == null) {
            return;
        }
        ItemStack held = player.getMainHandItem();
        if (!(held.getItem() instanceof StorageBlockBinderItem)) {
            return;
        }
        ResourceKey<Level> dim = mc.level.dimension();
        List<BlockPos> stores = StorageBlockBinderItem.readStorePositions(held, dim);
        BlockPos retrieve = StorageBlockBinderItem.readRetrievePos(held, dim);
        BlockPos sit = StorageBlockBinderItem.readSitPos(held, dim);
        if (stores.isEmpty() && retrieve == null && sit == null) {
            return;
        }

        Camera camera = event.getCamera();
        Vec3 cam = camera.getPosition();
        PoseStack poseStack = event.getPoseStack();
        MultiBufferSource.BufferSource buffer = mc.renderBuffers().bufferSource();
        VertexConsumer consumer = buffer.getBuffer(RenderType.lines());

        for (BlockPos store : stores) {
            LevelRenderer.renderVoxelShape(poseStack, consumer, Shapes.block(),
                    store.getX() - cam.x, store.getY() - cam.y, store.getZ() - cam.z,
                    0.0f, 1.0f, 0.0f, 0.4f, false);
        }
        if (retrieve != null) {
            LevelRenderer.renderVoxelShape(poseStack, consumer, Shapes.block(),
                    retrieve.getX() - cam.x, retrieve.getY() - cam.y, retrieve.getZ() - cam.z,
                    1.0f, 0.0f, 0.0f, 0.4f, false);
        }
        if (sit != null) {
            LevelRenderer.renderVoxelShape(poseStack, consumer, Shapes.block(),
                    sit.getX() - cam.x, sit.getY() - cam.y, sit.getZ() - cam.z,
                    0.0f, 0.0f, 1.0f, 0.4f, false);
        }
        buffer.endBatch(RenderType.lines());
    }
}
