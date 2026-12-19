package com.jondreich.createpneumatics.item;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;

import java.util.List;

/**
 * The visible capsule that carries items through pressurized brass tubes. Crafted from brass;
 * terminals and funnels spawn it while a payload is in transit.
 */
public class PneumaticCarrierItem extends Item {
    public PneumaticCarrierItem(Properties properties) {
        super(properties);
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.translatable("item.create_pneumatics.pneumatic_carrier.tooltip")
                .withStyle(ChatFormatting.GRAY));
    }
}
