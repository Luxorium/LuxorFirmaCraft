/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;

import java.util.function.Consumer;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.stats.Stats;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.SlotAccess;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ClickAction;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.FishingRodItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.gameevent.GameEvent;

final class FishingRod extends FishingRodItem
{
    private final float strength;
    FishingRod(Properties properties,String metal) { super(properties); strength=1f+speed(metal)/12f; }
    private static float speed(String metal) { return switch(metal) {
        case "copper" -> 5.25f; case "bronze" -> 7.3f; case "bismuth_bronze" -> 6.65f;
        case "black_bronze" -> 6f; case "wrought_iron" -> 8f; case "steel" -> 9.5f;
        case "black_steel" -> 11f; case "blue_steel", "red_steel" -> 12f;
        default -> throw new IllegalArgumentException("Unknown fishing rod metal " + metal);
    }; }
    @Override public InteractionResult use(Level level,Player player,InteractionHand hand)
    {
        ItemStack rod=player.getItemInHand(hand);
        if (player.fishing!=null)
        {
            int damage=player.fishing.retrieve(rod);
            if (damage>0) rod.hurtAndBreak(damage,player,hand);
            level.playSound(null,player.getX(),player.getY(),player.getZ(),SoundEvents.FISHING_BOBBER_RETRIEVE,SoundSource.NEUTRAL,1f,.4f/(level.getRandom().nextFloat()*.4f+.8f));
            player.gameEvent(GameEvent.ITEM_INTERACT_FINISH);
        }
        else
        {
            level.playSound(null,player.getX(),player.getY(),player.getZ(),SoundEvents.FISHING_BOBBER_THROW,SoundSource.NEUTRAL,.5f,.4f/(level.getRandom().nextFloat()*.4f+.8f));
            if (level instanceof ServerLevel server)
            {
                ItemStack bait=FishingBait.get(rod);
                if (bait.isEmpty()) player.sendOverlayMessage(Component.translatable("tfc.fishing.no_bait"));
                else server.addFreshEntity(new PortFishingHook(player,server,strength,bait));
            }
            player.awardStat(Stats.ITEM_USED.get(this)); player.gameEvent(GameEvent.ITEM_INTERACT_START);
        }
        return InteractionResult.SUCCESS;
    }
    @Override public void appendHoverText(ItemStack stack,TooltipContext context,TooltipDisplay display,Consumer<Component> tooltip,TooltipFlag flag)
    {
        ItemStack bait=FishingBait.get(stack);
        if (!bait.isEmpty()) tooltip.accept(Component.translatable("tfc.tooltip.fishing.bait").append(bait.getHoverName()));
    }
    @Override public boolean overrideOtherStackedOnMe(ItemStack rod,ItemStack carried,Slot slot,ClickAction action,Player player,SlotAccess carriedSlot)
    {
        int type=FishingBait.type(carried);
        if (type==0 || player.isCreative() || action!=ClickAction.SECONDARY || !slot.allowModification(player)) return false;
        if (type==1 && !rod.is(FishingBait.HOLDS_SMALL) || type==2 && !rod.is(FishingBait.HOLDS_LARGE)) return false;
        FishingBait.set(rod,carried.split(1)); return true;
    }
}
