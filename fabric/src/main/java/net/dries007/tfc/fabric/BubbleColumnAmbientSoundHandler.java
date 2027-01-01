/*
 * Licensed under the EUPL, Version 1.2.
 * You may obtain a copy of the Licence at:
 * https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12
 */

package net.dries007.tfc.fabric;

import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.resources.sounds.AmbientSoundHandler;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BubbleColumnBlock;
import net.minecraft.world.level.block.state.BlockState;

/** The upstream TFC bubble column entry sound, alongside vanilla's handler. */
public final class BubbleColumnAmbientSoundHandler implements AmbientSoundHandler
{
    private final LocalPlayer player;
    private boolean wasInBubbleColumn;
    private boolean firstTick = true;

    public BubbleColumnAmbientSoundHandler(LocalPlayer player)
    {
        this.player = player;
    }

    @Override
    public void tick()
    {
        Level level = player.level();
        BlockState stateAt = level.getBlockStatesIfLoaded(player.getBoundingBox().inflate(0.0D, -0.4F, 0.0D).deflate(1.0E-6D))
            .filter(BubbleColumnAmbientSoundHandler::isTFCColumn).findFirst().orElse(null);
        if (stateAt != null)
        {
            if (!wasInBubbleColumn && !firstTick && !player.isSpectator())
            {
                if (stateAt.getValue(BubbleColumnBlock.DRAG_DOWN))
                {
                    player.playSound(SoundEvents.BUBBLE_COLUMN_WHIRLPOOL_INSIDE, 1.0F, 1.0F);
                }
                else
                {
                    player.playSound(SoundEvents.BUBBLE_COLUMN_UPWARDS_INSIDE, 1.0F, 1.0F);
                }
            }
            wasInBubbleColumn = true;
        }
        else
        {
            wasInBubbleColumn = false;
        }
        firstTick = false;
    }

    private static boolean isTFCColumn(BlockState state)
    {
        return state.is(LFC.block("freshwater_bubble_column")) || state.is(LFC.block("saltwater_bubble_column"))
            || state.is(LFC.block("spring_water_bubble_column"));
    }
}
