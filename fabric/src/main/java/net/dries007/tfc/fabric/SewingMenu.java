/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;

import java.util.Comparator;
import java.util.List;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerLevelAccess;
import net.minecraft.world.inventory.SimpleContainerData;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** Server-owned 8x4 cloth and 9x5 stitch grid, synced through vanilla menu data. */
final class SewingMenu extends AbstractContainerMenu
{
    static final int DARK=0,LIGHT=1,REMOVE=2,NEEDLE=3,SQUARE_BASE=100,STITCH_BASE=200,PREVIOUS=300,NEXT=301,SHOW_RECIPES=302,PAGE_BACK=303,PAGE_NEXT=304,RECIPE_BASE=400;
    static final int PLAYER_FIRST=6, PLAYER_END=42, PREVIEW_FIRST=42, PAGE_SIZE=16;
    private static final int CLOTH=1,STITCH=33,USED_DARK=78,USED_LIGHT=79,USED_YARN=80,GHOST_CLOTH=81,GHOST_STITCH=113,HAS_GHOST=158,RECIPE_PAGE=159,RECIPE_PAGES=160;
    private static final TagKey<Item> DARK_TAG=TagKey.create(Registries.ITEM,LFC.id("sewing_dark_cloth"));
    private static final TagKey<Item> LIGHT_TAG=TagKey.create(Registries.ITEM,LFC.id("sewing_light_cloth"));
    private static final TagKey<Item> NEEDLE_TAG=TagKey.create(Registries.ITEM,LFC.id("sewing_needles"));
    private static final TagKey<Item> STRING_TAG=TagKey.create(Registries.ITEM,Identifier.fromNamespaceAndPath("c","strings"));
    final SimpleContainerData data=new SimpleContainerData(161);
    private final ContainerLevelAccess access;
    private boolean updating;
    private int selectedRecipe=-1, recipePage;
    final SimpleContainer previews=new SimpleContainer(PAGE_SIZE);
    final SimpleContainer inventory=new SimpleContainer(6) { @Override public void setChanged() { super.setChanged(); if(!updating) slotsChanged(this); } };
    SewingMenu(int id,Inventory player,ContainerLevelAccess access) {
        super(Sewing.menu,id); this.access=access; data.set(0,-1); for(int i=0;i<32;i++) {data.set(CLOTH+i,-1);data.set(GHOST_CLOTH+i,-1);} addDataSlots(data);
        addSlot(new InputSlot(0,8,83)); addSlot(new InputSlot(1,26,83)); addSlot(new InputSlot(2,62,83)); addSlot(new InputSlot(3,80,83));
        addSlot(new Slot(inventory,4,152,83,Slot.Section.RESULT) {
            @Override public boolean mayPlace(ItemStack stack) { return false; }
            @Override public void onTake(Player player,ItemStack stack) { finish(player); super.onTake(player,stack); }
        });
        addSlot(new Slot(inventory,5,-1000,-1000,Slot.Section.CONTAINER) {
            @Override public boolean mayPlace(ItemStack stack) { return false; }
            @Override public boolean mayPickup(Player player) { return false; }
            @Override public boolean isActive() { return false; }
        });
        addStandardInventorySlots(player,8,114);
        for(int i=0;i<PAGE_SIZE;i++) addSlot(new Slot(previews,i,-1000,-1000,Slot.Section.CONTAINER) {
            @Override public boolean mayPlace(ItemStack stack) { return false; }
            @Override public boolean mayPickup(Player player) { return false; }
            @Override public boolean isActive() { return false; }
        });
    }
    private static boolean dark(ItemStack s) { return !s.isEmpty() && s.is(DARK_TAG); }
    private static boolean light(ItemStack s) { return !s.isEmpty() && s.is(LIGHT_TAG); }
    private static boolean yarn(ItemStack s) { return !s.isEmpty() && (s.is(Items.STRING)||s.is(STRING_TAG)); }
    private static boolean needle(ItemStack s) { return !s.isEmpty() && s.is(NEEDLE_TAG); }
    private int count(java.util.function.Predicate<ItemStack> test) { int n=0; for(int i=2;i<=3;i++) if(test.test(inventory.getItem(i))) n+=inventory.getItem(i).getCount(); return n; }
    int availableDark() { return count(SewingMenu::dark)*8-data.get(USED_DARK); }
    int availableLight() { return count(SewingMenu::light)*8-data.get(USED_LIGHT); }
    int availableYarn() { return inventory.getItem(0).getCount()*16-data.get(USED_YARN); }
    boolean locked(ItemStack item) { return dark(item)&&data.get(USED_DARK)>0 || light(item)&&data.get(USED_LIGHT)>0 || (yarn(item)||needle(item))&&data.get(USED_YARN)>0; }
    private final class InputSlot extends Slot {
        private final int index;
        InputSlot(int index,int x,int y) { super(inventory,index,x,y,Slot.Section.CONTAINER); this.index=index; }
        @Override public boolean mayPlace(ItemStack item) { return switch(index) { case 0->yarn(item); case 1->needle(item); default->!yarn(item)&&!needle(item); }; }
        @Override public boolean mayPickup(Player player) { return !locked(getItem()); }
        @Override public int getMaxStackSize() { return index==1?1:8; }
    }
    @Override public boolean stillValid(Player player) { return access.evaluate((level,pos)->level.getBlockState(pos).getBlock() instanceof Sewing && player.distanceToSqr(pos.getX()+.5,pos.getY()+.5,pos.getZ()+.5)<64,true); }
    @Override public void slotsChanged(Container container) { super.slotsChanged(container); refresh(); }
    private SewingRecipe.Input input() { int[] squares=new int[32], stitches=new int[45]; for(int i=0;i<32;i++) squares[i]=data.get(CLOTH+i); for(int i=0;i<45;i++) stitches[i]=data.get(STITCH+i); return new SewingRecipe.Input(squares,stitches); }
    private void set(int slot,ItemStack stack) { updating=true; try { inventory.setItem(slot,stack); } finally { updating=false; } }
    private void refresh() {
        if(updating) return;
        access.execute((level,pos)->{ if(level instanceof ServerLevel server) {
            SewingRecipe.Input input=input(); ItemStack result=server.recipeAccess().getRecipeFor(SewingRecipe.TYPE,input,server).map(h->h.value().assemble(input)).orElse(ItemStack.EMPTY);
            set(4,result);
        }});
    }
    @Override public boolean clickMenuButton(Player player,int button) {
        if(!(player.level() instanceof ServerLevel server) || !stillValid(player) || !getCarried().isEmpty()) return false;
        if(button>=0 && button<=3) data.set(0,button);
        else if(button>=SQUARE_BASE && button<SQUARE_BASE+32) {
            int mode=data.get(0), index=button-SQUARE_BASE, old=data.get(CLOTH+index);
            if(mode!=DARK && mode!=LIGHT && mode!=REMOVE || old==mode || mode==REMOVE && old==-1) return false;
            if(mode==DARK) { if(availableDark()<=0) return false; data.set(USED_DARK,data.get(USED_DARK)+1); }
            if(mode==LIGHT) { if(availableLight()<=0) return false; data.set(USED_LIGHT,data.get(USED_LIGHT)+1); }
            data.set(CLOTH+index,mode==REMOVE ? -1 : mode);
        }
        else if(button>=STITCH_BASE && button<STITCH_BASE+45) {
            int mode=data.get(0), index=button-STITCH_BASE;
            if(mode!=NEEDLE && mode!=REMOVE || !needle(inventory.getItem(1)) || availableYarn()<=0) return false;
            int next=mode==NEEDLE ? 1 : 0; if(data.get(STITCH+index)==next) return false;
            data.set(USED_YARN,data.get(USED_YARN)+1); data.set(STITCH+index,next);
        }
        else if(button==PREVIOUS || button==NEXT) chooseRecipe(server,button==NEXT ? 1 : -1);
        else if(button==SHOW_RECIPES || button==PAGE_BACK || button==PAGE_NEXT) {
            if(button==SHOW_RECIPES) recipePage=0;
            else recipePage+=button==PAGE_NEXT ? 1 : -1;
            updatePage(server);
        }
        else if(button>=RECIPE_BASE && button<RECIPE_BASE+PAGE_SIZE) {
            List<SewingRecipe> recipes=recipes(server); int index=recipePage*PAGE_SIZE+button-RECIPE_BASE;
            if(index<0 || index>=recipes.size()) return false;
            showRecipe(recipes,index);
        }
        else return false;
        refresh(); broadcastChanges(); return true;
    }
    private static List<SewingRecipe> recipes(ServerLevel server) {
        return server.recipeAccess().getRecipes().stream().filter(h->h.value() instanceof SewingRecipe)
            .sorted(Comparator.comparing(h->h.id().identifier().toString())).map(h->(SewingRecipe)h.value()).toList();
    }
    private void showRecipe(List<SewingRecipe> recipes,int index) {
        selectedRecipe=index; SewingRecipe recipe=recipes.get(index);
        for(int i=0;i<32;i++) data.set(GHOST_CLOTH+i,recipe.square(i)); for(int i=0;i<45;i++) data.set(GHOST_STITCH+i,recipe.stitch(i));
        data.set(HAS_GHOST,1); set(5,recipe.result().create());
    }
    private void updatePage(ServerLevel server) {
        List<SewingRecipe> recipes=recipes(server); int pages=(recipes.size()+PAGE_SIZE-1)/PAGE_SIZE;
        recipePage=Math.clamp(recipePage,0,Math.max(0,pages-1));
        data.set(RECIPE_PAGE,recipePage); data.set(RECIPE_PAGES,pages);
        for(int i=0;i<PAGE_SIZE;i++) {int index=recipePage*PAGE_SIZE+i; previews.setItem(i,index<recipes.size() ? recipes.get(index).result().create() : ItemStack.EMPTY);}
    }
    private void chooseRecipe(ServerLevel server,int offset) {
        List<SewingRecipe> recipes=recipes(server); if(recipes.isEmpty()) return;
        int index=selectedRecipe<0 ? (offset>0 ? 0 : recipes.size()-1) : Math.floorMod(selectedRecipe+offset,recipes.size());
        showRecipe(recipes,index);
    }
    int recipePage() { return data.get(RECIPE_PAGE); } int recipePages() { return data.get(RECIPE_PAGES); }
    ItemStack preview(int index) { return previews.getItem(index); }
    int material(int i) { return data.get(CLOTH+i); } int stitch(int i) { return data.get(STITCH+i); }
    int ghostMaterial(int i) { return data.get(HAS_GHOST)==0 ? -1 : data.get(GHOST_CLOTH+i); }
    int ghostStitch(int i) { return data.get(HAS_GHOST)==0 ? 0 : data.get(GHOST_STITCH+i); }
    private void shrink(java.util.function.Predicate<ItemStack> test,int count) { for(int i=2;i<=3 && count>0;i++) {ItemStack stack=inventory.getItem(i); if(test.test(stack)) {int take=Math.min(count,stack.getCount()); stack.shrink(take); count-=take;} } }
    private void finish(Player player) {
        if(!(player.level() instanceof ServerLevel server)) return;
        updating=true;
        try {
            shrink(SewingMenu::dark,(data.get(USED_DARK)+7)/8); shrink(SewingMenu::light,(data.get(USED_LIGHT)+7)/8);
            inventory.getItem(0).shrink((data.get(USED_YARN)+15)/16);
            if(player instanceof ServerPlayer sp) inventory.getItem(1).hurtAndBreak(1,server,sp,ignored->{});
            data.set(USED_DARK,0); data.set(USED_LIGHT,0); data.set(USED_YARN,0); data.set(0,-1);
            for(int i=0;i<32;i++) data.set(CLOTH+i,-1); for(int i=0;i<45;i++) data.set(STITCH+i,0);
        } finally { updating=false; }
        refresh(); broadcastChanges();
    }
    @Override public void removed(Player player) { super.removed(player); updating=true; try { inventory.setItem(4,ItemStack.EMPTY); inventory.setItem(5,ItemStack.EMPTY); clearContainer(player,inventory); } finally { updating=false; } }
    @Override public ItemStack quickMoveStack(Player player,int index) {
        if(index<0 || index>=PLAYER_END || index==5) return ItemStack.EMPTY;
        Slot slot=slots.get(index); if(!slot.hasItem() || !slot.mayPickup(player)) return ItemStack.EMPTY;
        ItemStack stack=slot.getItem(), original=stack.copy();
        if(index<5) { if(!moveItemStackTo(stack,PLAYER_FIRST,PLAYER_END,false)) return ItemStack.EMPTY; }
        else if(!moveItemStackTo(stack,0,4,false)) return ItemStack.EMPTY;
        if(stack.isEmpty()) slot.set(ItemStack.EMPTY); else slot.setChanged(); slot.onTake(player,stack); return original;
    }
}
