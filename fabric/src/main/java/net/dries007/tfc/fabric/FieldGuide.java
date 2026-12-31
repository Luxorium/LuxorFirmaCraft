/*
 * Licensed under the EUPL, Version 1.2.
 * You may obtain a copy of the Licence at:
 * https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12
 */

package net.dries007.tfc.fabric;

import com.mojang.serialization.Codec;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentTarget;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.util.Prediction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

public final class FieldGuide extends Item
{
    static Runnable open;

    public static void register()
    {
        final Item book = LFC.item("field_guide", FieldGuide::new);
        final AttachmentType<Boolean> issued = AttachmentRegistry.create(LFC.id("guide_issued"), builder -> builder.persistent(Codec.BOOL).copyOnDeath());
        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> {
            final AttachmentTarget data = (AttachmentTarget) handler.player;
            if (!data.getAttachedOrElse(issued, false))
            {
                if (handler.player.getInventory().countItem(book) == 0)
                    handler.player.getInventory().placeItemBackInInventory(new ItemStack(book), Prediction.SERVER_ONLY);
                data.setAttached(issued, true);
            }
        });
    }

    private FieldGuide(Properties properties)
    {
        super(properties.stacksTo(1).overrideDescription("tfc.tab.field_guide"));
    }

    @Override
    public InteractionResult use(Level level, Player player, InteractionHand hand)
    {
        if (level.isClientSide() && open != null)
        {
            open.run();
        }
        return InteractionResult.SUCCESS;
    }
}
