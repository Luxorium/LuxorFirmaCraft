/* Licensed under the EUPL, Version 1.2. https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12 */
package net.dries007.tfc.fabric;

import net.dries007.tfc.fabric.config.TFCConfig;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.client.rendering.v1.ClientTooltipComponentCallback;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipComponent;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemContainerContents;

final class VesselTooltipClient implements ClientTooltipComponent
{
    private static final Identifier TEXTURE=LFC.id("textures/gui/device_image_tooltip.png");
    private static final Component UNSUPPORTED=Component.translatableWithFallback("tfc.tooltip.unsupported_contents","Unsupported contents");
    private final List<ItemStack> items;
    private final int columns,rows;
    private final boolean hidden,unknown;
    private final List<Component> lines = new ArrayList<>();
    static void register()
    { ClientTooltipComponentCallback.EVENT.register(tooltip -> tooltip instanceof VesselTooltip data ? new VesselTooltipClient(data) : null); }
    private VesselTooltipClient(VesselTooltip data)
    {
        columns=data.columns();rows=data.rows();ItemStack stack=data.stack();
        final Minecraft mc=Minecraft.getInstance();
        long now=mc.player==null ? 0 : CalendarSystem.snapshot(mc.player).map(CalendarSystem.Snapshot::playerTicks)
            .orElse(mc.level==null?0:mc.level.getGameTime());
        HeatComponent heat=stack.get(HeatComponent.TYPE);
        boolean notInventory=data.small() && (stack.has(Casting.METAL) || heat!=null && heat.temperature(stack,now)>0);
        boolean bad=false;List<ItemStack> found=new ArrayList<>();
        final ItemContainerContents nativeContents=stack.get(DataComponents.CONTAINER);
        final var legacySmall=stack.get(PotteryLegacyComponents.VESSEL);
        final var legacyLarge=stack.get(PotteryLegacyComponents.CONTENTS);
        final boolean hasNative=nativeContents!=null && nativeContents.size()>0;
        final CompoundTag crucible=stack.get(CrucibleData.CONTENTS);
        if(crucible!=null)
        {
            var decoded=mc.level==null ? java.util.Optional.<List<ItemStack>>empty()
                : ItemStack.OPTIONAL_CODEC.listOf().parse(mc.level.registryAccess().createSerializationContext(NbtOps.INSTANCE),crucible.getListOrEmpty("items")).result();
            if(decoded.isEmpty())bad=true;else found.addAll(decoded.get().subList(0,Math.min(columns*rows,decoded.get().size())));
        }
        else if(data.small() && legacySmall!=null)
        {
            if(mc.level==null || hasNative)bad=true;
            else
            {
                var decoded=PotteryLegacyComponents.Vessel.CODEC.parse(mc.level.registryAccess().createSerializationContext(NbtOps.INSTANCE),legacySmall).result();
                if(decoded.isEmpty())bad=true;
                else { notInventory|=decoded.get().fluid().amount()>0;found.addAll(decoded.get().items()); }
            }
        }
        else if(!data.small() && legacyLarge!=null)
        {
            if(mc.level==null || hasNative)bad=true;
            else
            {
                var decoded=PotteryLegacyComponents.decodeContents(legacyLarge,mc.level.registryAccess());
                if(decoded.isEmpty())bad=true;else found.addAll(decoded.get().items());
            }
        }
        else if(nativeContents!=null)found.addAll(nativeContents.itemCopies().toList());
        if(found.size()>columns*rows)bad=true;
        while(found.size()<columns*rows)found.add(ItemStack.EMPTY);
        boolean empty=found.stream().allMatch(ItemStack::isEmpty);
        hidden=notInventory || (!bad && empty); unknown=bad;items=List.copyOf(found.subList(0,columns*rows));
        if (!hidden && unknown) lines.add(UNSUPPORTED);
        else if (!hidden && !TFCConfig.CLIENT.displayItemContentsAsImages.get())
            for (var item : items)
                if (!item.isEmpty()) lines.add(Component.literal(item.getCount() + " × ").append(item.getHoverName()));
    }
    @Override public int getHeight(Font font) { return hidden ? 0 : lines.isEmpty() ? rows * 18 + 6 : lines.size() * font.lineHeight; }
    @Override public int getWidth(Font font) { return hidden ? 0 : lines.isEmpty() ? columns * 18 + 2 : lines.stream().mapToInt(font::width).max().orElse(0); }
    @Override public void extractText(GuiGraphicsExtractor g, Font font, int x, int y)
    {
        for (var line : lines)
        {
            g.text(font, line, x, y, 0xffaaaaaa, false);
            y += font.lineHeight;
        }
    }
    @Override public void extractImage(Font font,int x,int y,int width,int height,GuiGraphicsExtractor graphics)
    {
        if (hidden || !lines.isEmpty()) return;
        graphics.fill(x,y+2,x+columns*18+2,y+rows*18+4,0xffc6c6c6);
        for(int i=0;i<items.size();i++)
        {
            int sx=x+(i%columns)*18+1,sy=y+(i/columns)*18+3;
            graphics.blit(GuiPipeline.TEXTURED,TEXTURE,sx,sy,0,0,18,18,128,128);
            ItemStack stack=items.get(i);if(!stack.isEmpty()){graphics.item(stack,sx+1,sy+1,i);graphics.itemDecorations(font,stack,sx+1,sy+1);}
        }
    }
}
