package com.jondreich.createpneumatics.client;

import com.jondreich.createpneumatics.entity.PneumaticPackageEntity;
import com.simibubi.create.AllPartialModels;
import com.simibubi.create.content.logistics.box.PackageItem;
import com.simibubi.create.content.logistics.box.PackageRenderer;
import com.mojang.blaze3d.vertex.PoseStack;
import dev.engine_room.flywheel.lib.model.baked.PartialModel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

/** Renders the package box scaled down so it fits inside the 8px glass tube bore. */
public class PneumaticPackageRenderer extends EntityRenderer<PneumaticPackageEntity> {
    private static final float SCALE = 0.5f;

    public PneumaticPackageRenderer(EntityRendererProvider.Context context) {
        super(context);
        this.shadowRadius = 0f;
    }

    @Override
    public void render(PneumaticPackageEntity entity, float yaw, float partialTick, PoseStack ms,
                       MultiBufferSource buffer, int light) {
        ItemStack box = entity.getBox();
        if (box.isEmpty() || !PackageItem.isPackage(box)) return;
        PartialModel model = AllPartialModels.PACKAGES.get(BuiltInRegistries.ITEM.getKey(box.getItem()));
        if (model == null) return;

        ms.pushPose();
        float height = PackageItem.getHeight(box) * SCALE;
        ms.translate(0, -height / 2f, 0);
        ms.scale(SCALE, SCALE, SCALE);
        PackageRenderer.renderBox(entity, 0, ms, buffer, light, model);
        ms.popPose();
        super.render(entity, yaw, partialTick, ms, buffer, light);
    }

    @Override
    public ResourceLocation getTextureLocation(PneumaticPackageEntity entity) {
        return null;
    }
}
