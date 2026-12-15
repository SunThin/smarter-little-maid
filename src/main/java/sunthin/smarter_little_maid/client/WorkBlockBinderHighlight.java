package sunthin.smarter_little_maid.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.Shapes;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import sunthin.smarter_little_maid.Smarter_little_maid;
import sunthin.smarter_little_maid.item.WorkBlockBinderItem;

import java.util.List;

/**
 * 拿着工作方块绑定器时，把记录的坐标渲染成边框：绿色 = 工作方块，红色 = 存储方块，蓝色 = 坐垫。
 */
@EventBusSubscriber(modid = Smarter_little_maid.MODID, value = Dist.CLIENT)
public final class WorkBlockBinderHighlight {

    private WorkBlockBinderHighlight() {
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
        if (!(held.getItem() instanceof WorkBlockBinderItem)) {
            return;
        }
        List<BlockPos> works = WorkBlockBinderItem.readWorkPositions(held);
        List<BlockPos> stores = WorkBlockBinderItem.readStorePositions(held);
        BlockPos sit = WorkBlockBinderItem.readSitPos(held);
        if (works.isEmpty() && stores.isEmpty() && sit == null) {
            return;
        }

        Camera camera = event.getCamera();
        Vec3 cam = camera.getPosition();
        PoseStack poseStack = event.getPoseStack();
        MultiBufferSource.BufferSource buffer = mc.renderBuffers().bufferSource();
        VertexConsumer consumer = buffer.getBuffer(RenderType.lines());

        for (BlockPos work : works) {
            LevelRenderer.renderVoxelShape(poseStack, consumer, Shapes.block(),
                    work.getX() - cam.x, work.getY() - cam.y, work.getZ() - cam.z,
                    0.0f, 1.0f, 0.0f, 0.4f, false);
        }
        for (BlockPos store : stores) {
            LevelRenderer.renderVoxelShape(poseStack, consumer, Shapes.block(),
                    store.getX() - cam.x, store.getY() - cam.y, store.getZ() - cam.z,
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
