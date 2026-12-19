package com.jondreich.createpneumatics.pneumatic;

import net.minecraft.world.item.ItemStack;

/**
 * Implemented by block entities that can accept a carrier delivered by a {@link PneumaticTransport.Journey}
 * (pneumatic terminal, insert-mode pneumatic funnel). Returning {@code false} means the payload was rejected
 * and the transport will drop it at the destination block.
 */
public interface CarrierReceiver {
    boolean receiveCarrier(ItemStack payload);
}
