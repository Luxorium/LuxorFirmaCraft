/* Licensed under the EUPL, Version 1.2. https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12 */
package net.dries007.tfc.fabric;

import net.dries007.tfc.fabric.config.TFCConfig;
import java.util.HashMap;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import net.fabricmc.fabric.api.transfer.v1.context.ContainerItemContext;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidConstants;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidStorage;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidVariant;
import net.fabricmc.fabric.api.transfer.v1.item.ItemVariant;
import net.fabricmc.fabric.api.transfer.v1.item.base.SingleStackStorage;
import net.fabricmc.fabric.api.transfer.v1.storage.base.CombinedStorage;
import net.fabricmc.fabric.api.transfer.v1.storage.Storage;
import net.fabricmc.fabric.api.transfer.v1.storage.base.SingleSlotStorage;
import net.fabricmc.fabric.api.transfer.v1.storage.StoragePreconditions;
import net.fabricmc.fabric.api.transfer.v1.transaction.TransactionContext;
import net.fabricmc.fabric.api.transfer.v1.transaction.base.SnapshotParticipant;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderGetter;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponentGetter;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.inventory.SimpleContainerData;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.TypedEntityData;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

final class CrucibleData extends BlockEntity
{
    static final int INPUTS=9, OUTPUT=9, SLOTS=10;
    static int capacity() { return TFCConfig.SERVER.crucibleCapacity.get(); }
    private static final long PER_MB=FluidConstants.BUCKET/1000;
    static final List<String> METAL_NAMES=Metals.names().stream().sorted().toList();
    static final DataComponentType<CompoundTag> CONTENTS=DataComponentType.<CompoundTag>builder().persistent(CompoundTag.CODEC)
        .networkSynchronized(ByteBufCodecs.fromCodecWithRegistriesTrusted(CompoundTag.CODEC)).build();
    final SimpleContainer inventory=new SimpleContainer(SLOTS) { @Override public void setChanged() { super.setChanged(); CrucibleData.this.setChanged(); } };
    final SimpleContainerData meters=new SimpleContainerData(4);
    MetalAlloy alloy=new MetalAlloy();
    private MetalAlloy clientAlloy = new MetalAlloy();
    MetalAlloy clientAlloy() { return clientAlloy; }
    CompoundTag menuView(net.minecraft.core.HolderGetter.Provider registries)
    {
        var tag = new CompoundTag(); tag.putBoolean("crucible_menu_view", true);
        MetalAlloy.CODEC.encodeStart(registries.createSerializationContext(net.minecraft.nbt.NbtOps.INSTANCE), alloy)
            .result().ifPresent(value -> tag.put("visual_alloy", value));
        return tag;
    }
    private final Tank tank=new Tank();
    private List<CompoundTag> unresolved=List.of();
    private CompoundTag unresolvedAlloy, pendingItem;
    private float temperature, target;
    private int stability, pourCooldown, fastPourSlot, fastPourTicks;
    private long lastTick=-1;
    private String shownMetal="unknown";

    /** What players see inside. They are told when it changes. */
    private Object shown;
    private void show(ServerLevel level)
    {
        final Object now = List.of(alloy.amount(), shownMetal);
        if (now.equals(shown)) return;
        shown = now;
        level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
    }
    @Override public net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket getUpdatePacket() { return net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket.create(this); }
    @Override public CompoundTag getUpdateTag(net.minecraft.core.HolderGetter.Provider registries)
    {
        final CompoundTag tag=saveCustomOnly(registries);
        tag.putString("shown_metal",shownMetal);
        return tag;
    }
    String shownMetal() { return shownMetal; }

    static void registerComponent() { Registry.register(BuiltInRegistries.DATA_COMPONENT_TYPE,LFC.id("crucible"),CONTENTS); }
    CrucibleData(BlockPos pos, BlockState state) { super(Crucible.type,pos,state); }
    float temperature() { return temperature; }
    /** Pours from this slot quickly for a short while. Sent while shift is held over a mold. */
    void pourFaster(int slot) { if(slot>=0 && slot<INPUTS) { fastPourSlot=slot; fastPourTicks=20; } }
    void coolInstantly() { temperature=0; target=0; setChanged(); }
    boolean ready() { return unresolved.isEmpty() && unresolvedAlloy==null && pendingItem==null; }
    boolean reserved(int slot) { return FirepitInventory.reserved(unresolved,slot); }
    void heatFromForge(float heat)
    {
        if (!Float.isFinite(heat) || heat<0 || heat<temperature) return;
        temperature=heat; stability=5;
    }
    static void tick(Level world, BlockPos pos, BlockState state, CrucibleData data)
    {
        if (!(world instanceof ServerLevel level)) return;
        if (data.pendingItem!=null) data.importItem(level);
        long now=CalendarSystem.playerTicks(level);
        if (data.lastTick>=0 && now>data.lastTick+1)
        {
            final float elapsed=(float)(now-data.lastTick-1);
            // Upstream first cools the target, then moves the current device
            // temperature toward that new target by the configured rate.
            data.target=HeatCapability.adjustTempTowards(data.target,0f,elapsed);
            data.temperature=HeatCapability.adjustTempTowards(data.temperature,data.target,elapsed);
        }
        data.lastTick=now;
        data.temperature=HeatCapability.adjustTempTowards(data.temperature,data.target);
        if (data.stability>0) data.stability--;
        if (data.target>0 && data.stability==0) data.target=HeatCapability.adjustTempTowards(data.target,0f);
        if (data.ready())
        {
            // Every mold pours at once, and the last one to pour sets the delay.
            final boolean pour=data.pourCooldown<=0;
            for(int slot=0;slot<INPUTS;slot++)
            {
                data.heatSlot(level,slot,now);
                if(!pour || !data.drainMold(level,slot)) continue;
                final boolean fast=data.fastPourTicks>=0 && data.fastPourSlot==slot;
                if(fast) data.fastPourTicks--;
                data.pourCooldown=fast ? TFCConfig.SERVER.crucibleFastPouringRate.get() : TFCConfig.SERVER.cruciblePouringRate.get();
            }
            if(data.pourCooldown>0) data.pourCooldown--;
            data.fillMold(level);
        }
        data.meters.set(0,(int)data.temperature); data.meters.set(1, data.alloy.amount() & 0xffff);
        data.meters.set(3, data.alloy.amount() >>> 16);
        data.meters.set(2,data.alloy.amount()==0 ? 0 : 1+METAL_NAMES.indexOf(data.alloy.result(level)));
        data.setChanged();
        if(level.getGameTime()%4==0)
        {
            data.shownMetal=data.alloy.amount()==0 ? "unknown" : data.alloy.result(level);
            data.show(level);
        }
    }
    private void heatSlot(ServerLevel level,int slot,long now)
    {
        final ItemStack input=inventory.getItem(slot);
        if(input.isEmpty() || input.getCount()!=1) return;
        if (Casting.canFire(input))
        {
            final ItemStack heated = Casting.heatInDevice(level, input, temperature, 2 + temperature * 0.0025f);
            if (heated != input) inventory.setItem(slot, heated);
            return;
        }
        final HeatComponent old=input.get(HeatComponent.TYPE);
        final Casting.Charge charge=input.get(Casting.METAL);
        final Metals.Heat definition=Metals.heat(input);
        if(old==null && charge==null && definition==null) return;
        float cap=old!=null ? old.capacity(input) : charge!=null ? charge.capacity(level,Casting.isVessel(input)) : definition.capacity();
        if(!Float.isFinite(cap) || cap<=0) return;
        float previous=old!=null ? old.temperature(input,now) : charge!=null ? charge.temperature(level,level.getGameTime(),Casting.isVessel(input)) : 0;
        float current=HeatCapability.addTemp(previous,cap,temperature,2+temperature*0.0025f);
        input.set(HeatComponent.TYPE,new HeatComponent(old==null ? cap : old.heatCapacity(),current,now));
        final var ri=new FirepitHeatingRecipe.Input(input);
        final FirepitHeatingRecipe recipe=level.recipeAccess().getRecipeFor(FirepitHeatingRecipe.TYPE,ri,level).map(holder->holder.value()).orElse(null);
        if(recipe==null || current<recipe.temperature()) return;
        final var output=recipe.output();
        ItemStack result=recipe.assemble(ri);
        if(!output.item().isEmpty() && result.isEmpty()) return;
        if(!output.fluid().isEmpty())
        {
            Identifier fluidId=Identifier.tryParse(output.fluid());
            if(fluidId==null) return;
            String metal=MetalAlloy.fluidKey(fluidId);
            int amount=output.amount();
            if(recipe.useDurability() && input.isDamageableItem() && input.getMaxDamage()>0)
                amount=(int)(amount*(1f-(float)input.getDamageValue()/input.getMaxDamage()));
            if(amount<0 || !Metals.exists(metal)) return;
            // Metal that does not fit is lost.
            alloy.fill(metal,amount,capacity());
        }
        result = output.roll(result, 1, level.getRandom());
        if (!result.isEmpty())
        {
            if (output.copyFood()) result = Survival.copyAge(level, input, result);
            result = Survival.applyTrait(level, result, LFC.id("burnt_to_a_crisp"));
            HeatComponent.setTemperature(result, level, current);
        }
        inventory.setItem(slot,result);
    }
    private boolean drainMold(ServerLevel level,int slot)
    {
        ItemStack input=inventory.getItem(slot);
        boolean vessel=Casting.isVessel(input);
        if (input.getCount()!=1 || !(input.getItem() instanceof MoldItem) && !vessel
            || !(vessel ? VesselItem.migrate(input,level) : MoldItem.migrate(input,level))) return false;
        Casting.Charge charge=input.get(Casting.METAL);
        if(charge==null || !charge.molten(level,level.getGameTime(),vessel) || alloy.amount()>=capacity()) return false;
        String metal=charge.metal(level);
        if(!Metals.exists(metal) || alloy.fill(metal,1,capacity())!=1) return false;
        MetalAlloy remainder=charge.alloy(); remainder.drain(1);
        float heat=charge.temperature(level,level.getGameTime(),vessel);
        if(remainder.amount()==0) { input.remove(Casting.METAL); Casting.storePotteryHeat(input,level,heat); }
        else input.set(Casting.METAL,Casting.Charge.at(level, remainder,heat,level.getGameTime(),Casting.solidCapacity(input)));
        inventory.setChanged(); return true;
    }
    boolean isMolten()
    {
        if (level == null || alloy.amount() == 0) return false;
        final Identifier id = MetalAlloy.fluidId(alloy.result(level));
        final var heat = id == null ? null : net.dries007.tfc.fabric.util.data.FluidHeat.get(id);
        return heat == null || temperature > heat.meltTemperature();
    }

    private void fillMold(ServerLevel level)
    {
        final ItemStack output = inventory.getItem(OUTPUT);
        if (output.getCount() != 1 || !isMolten()) return;
        final String metal = alloy.result(level);
        final ItemStack filled;
        if (output.getItem() instanceof MoldItem || Casting.isVessel(output))
        {
            filled = Casting.fill(output, metal, 1, temperature, level);
            if (filled.isEmpty()) return;
        }
        else
        {
            final Identifier id = MetalAlloy.fluidId(metal);
            final ItemStack[] slots = {output};
            if (id == null || !validOutput(output) ||
                !FirepitFluidOutput.fill(slots, new boolean[1], id.toString(), 1, temperature, level)) return;
            filled = slots[0];
        }
        alloy.drain(1);
        inventory.setItem(OUTPUT, filled);
    }
    static MetalAlloy decodeAlloy(CompoundTag raw)
    {
        if (!raw.contains("amount") || !raw.contains("content")) return null;
        int amount=raw.getIntOr("amount",0); CompoundTag contents=raw.getCompoundOrEmpty("content"); Map<String,Double> map=new HashMap<>();
        for(String key:contents.keySet())
        {
            Identifier fluidId=key.indexOf(':')>=0 ? Identifier.tryParse(key) : null;
            String name=fluidId==null ? key : MetalAlloy.fluidKey(fluidId);
            if(!Metals.exists(name)) return null;
            map.put(name,contents.getDoubleOr(key,0));
        }
        try { return new MetalAlloy(amount,map); } catch(IllegalArgumentException e) { return null; }
    }
    private CompoundTag alloyTag()
    {
        CompoundTag tag=new CompoundTag(), content=new CompoundTag();
        tag.putInt("amount",alloy.amount());
        alloy.content().forEach((name,units) -> { Identifier id=MetalAlloy.fluidId(name); if(id!=null)content.putDouble(id.toString(),units); });
        tag.put("content",content);
        return tag;
    }
    private void importItem(ServerLevel level)
    {
        CompoundTag raw=pendingItem;
        if (!raw.contains("items") || !raw.contains("fluid")) return;
        var ops=level.registryAccess().createSerializationContext(NbtOps.INSTANCE);
        var items=ItemStack.OPTIONAL_CODEC.listOf(SLOTS,SLOTS).parse(ops,raw.get("items")).result();
        MetalAlloy decoded=decodeAlloy(raw.getCompoundOrEmpty("fluid"));
        if(items.isEmpty() || decoded==null) return;
        for(int i=0;i<SLOTS;i++) inventory.setItem(i,items.get().get(i));
        alloy=decoded; pendingItem=null; setChanged();
    }
    @Override protected void applyImplicitComponents(DataComponentGetter components)
    {
        super.applyImplicitComponents(components);
        CompoundTag data=components.get(CONTENTS); if(data!=null) pendingItem=data.copy();
        HeatComponent heat=components.get(HeatComponent.TYPE); if(heat!=null) temperature=Math.max(0,heat.lastTemperature());
    }
    @Override protected void collectImplicitComponents(DataComponentMap.Builder builder)
    {
        super.collectImplicitComponents(builder);
        if(level==null) return;
        CompoundTag content;
        if(pendingItem!=null) content=pendingItem.copy();
        else
        {
            content=new CompoundTag();
            content.put("items",ItemStack.OPTIONAL_CODEC.listOf(SLOTS,SLOTS).encodeStart(level.registryAccess().createSerializationContext(NbtOps.INSTANCE),List.copyOf(inventory.getItems())).getOrThrow());
            content.put("fluid",unresolvedAlloy!=null ? unresolvedAlloy.copy() : alloyTag());
        }
        builder.set(CONTENTS,content);
        builder.set(HeatComponent.TYPE,new HeatComponent(2f+(alloy.amount()==0 ? 0f : Metals.specificHeat(alloy.result(level))*alloy.amount()),temperature,level instanceof ServerLevel server ? CalendarSystem.playerTicks(server) : level.getGameTime()));
    }
    ItemStack crucibleItem(ServerLevel server)
    {
        ItemStack item=new ItemStack(Crucible.block.asItem());
        item.applyComponents(collectComponents());
        CompoundTag saved=saveWithoutMetadata(server.registryAccess()); saved.putString("id","tfc:crucible");
        item.set(DataComponents.BLOCK_ENTITY_DATA,TypedEntityData.of(Crucible.type,saved));
        return item;
    }
    @Override protected void saveAdditional(ValueOutput out)
    {
        super.saveAdditional(out);
        ContainerHelper.saveAllItems(out,inventory.getItems()); FirepitInventory.save(out,unresolved);
        out.store("alloy",CompoundTag.CODEC,unresolvedAlloy!=null ? unresolvedAlloy : alloyTag());
        if(pendingItem!=null) out.store("pending_crucible",CompoundTag.CODEC,pendingItem);
        out.putFloat("temperature",temperature); out.putFloat("targetTemperature",target); out.putInt("targetTemperatureStabilityTicks",stability); out.putLong("lastUpdateTick",lastTick);
    }
    @Override protected void loadAdditional(ValueInput in)
    {
        super.loadAdditional(in);
        if (in.getBooleanOr("crucible_menu_view", false))
        {
            clientAlloy = in.read("visual_alloy", PotteryLegacyComponents.RAW_TAG).flatMap(tag ->
                MetalAlloy.CODEC.parse(in.lookup().createSerializationContext(net.minecraft.nbt.NbtOps.INSTANCE), tag).result()).orElseGet(MetalAlloy::new);
            return;
        }
        inventory.clearContent(); unresolved=FirepitInventory.load(in.child("inventory").orElse(in),inventory.getItems());
        CompoundTag raw=in.read("alloy",CompoundTag.CODEC).orElseGet(() -> in.child("inventory").flatMap(i->i.read("alloy",CompoundTag.CODEC)).orElse(null));
        alloy=new MetalAlloy(); unresolvedAlloy=null;
        if(raw!=null) { MetalAlloy decoded=decodeAlloy(raw); if(decoded==null) unresolvedAlloy=raw.copy(); else alloy=decoded; }
        pendingItem=in.read("pending_crucible",CompoundTag.CODEC).orElse(null);
        temperature=Math.max(0,in.getFloatOr("temperature",0)); target=Math.max(0,in.getFloatOr("targetTemperature",0));
        stability=Math.clamp(in.getIntOr("targetTemperatureStabilityTicks",0),0,5); lastTick=in.getLongOr("lastUpdateTick",-1);
        shownMetal=in.getStringOr("shown_metal","unknown");
    }
    static boolean validInput(ItemStack stack)
    {
        return !stack.isEmpty() && (stack.getItem() instanceof MoldItem || Casting.isVessel(stack) || stack.has(HeatComponent.TYPE) || Metals.heat(stack)!=null);
    }
    static boolean validOutput(ItemStack stack)
    {
        if (!validInput(stack)) return false;
        if (stack.getItem() instanceof MoldItem || Casting.isVessel(stack)) return true;
        return ContainerItemContext.withConstant(stack.copyWithCount(1)).find(FluidStorage.ITEM) != null;
    }

    Storage<ItemVariant> itemStorage(Direction side)
    {
        if (side != null && !TFCConfig.SERVER.crucibleEnableAutomation.get()) return null;
        boolean fromTop=side==null || side==Direction.UP;
        boolean fromSide=side==null || side.getAxis().isHorizontal();
        List<SingleStackStorage> slots=new ArrayList<>();
        for(int index=0;index<SLOTS;index++)
        {
            final int slot=index;
            slots.add(new SingleStackStorage() {
                @Override protected ItemStack getStack() { return inventory.getItem(slot); }
                @Override protected void setStack(ItemStack value) { inventory.setItem(slot,value); }
                @Override protected int getCapacity(ItemVariant variant) { return 1; }
                @Override protected boolean canInsert(ItemVariant variant)
                {
                    if(!ready() || reserved(slot)) return false;
                    ItemStack stack=variant.toStack();
                    return slot<INPUTS ? fromTop && validInput(stack) : fromSide && validOutput(stack);
                }
                @Override protected boolean canExtract(ItemVariant variant)
                { return ready() && !reserved(slot) && (side==null || slot==OUTPUT && fromSide); }
            });
        }
        return new CombinedStorage<>(slots);
    }

    Storage<FluidVariant> storage(Direction side)
    {
        if (side != null && !TFCConfig.SERVER.crucibleEnableAutomation.get()) return null;
        boolean insert=side==null || side==Direction.UP;
        boolean extract=side==null || side.getAxis().isHorizontal();
        return new SingleSlotStorage<>() {
            @Override public long insert(FluidVariant v,long max,TransactionContext tx) { return insert ? tank.insert(v,max,tx) : 0; }
            @Override public long extract(FluidVariant v,long max,TransactionContext tx) { return extract ? tank.extract(v,max,tx) : 0; }
            @Override public boolean isResourceBlank() { return tank.isResourceBlank(); }
            @Override public FluidVariant getResource() { return tank.getResource(); }
            @Override public long getAmount() { return tank.getAmount(); }
            @Override public long getCapacity() { return tank.getCapacity(); }
        };
    }
    private final class Tank extends SnapshotParticipant<MetalAlloy> implements SingleSlotStorage<FluidVariant>
    {
        @Override protected MetalAlloy createSnapshot() { return alloy.copy(); }
        @Override protected void readSnapshot(MetalAlloy snapshot) { alloy=snapshot; }
        @Override protected void onFinalCommit() { setChanged(); if(level!=null) level.updateNeighbourForOutputSignal(worldPosition,getBlockState().getBlock()); }
        @Override public long insert(FluidVariant v,long max,TransactionContext tx)
        {
            StoragePreconditions.notBlankNotNegative(v,max);
            if(!ready() || !v.getComponentsPatch().isEmpty() || max<PER_MB) return 0;
            Identifier id=BuiltInRegistries.FLUID.getKey(v.getFluid());
            String name=MetalAlloy.fluidKey(id); if(!Metals.exists(name)) return 0;
            int amount=(int)Math.min(capacity()-alloy.amount(),max/PER_MB); if(amount<=0) return 0;
            updateSnapshots(tx); return (long)alloy.fill(name,amount,capacity())*PER_MB;
        }
        @Override public long extract(FluidVariant v,long max,TransactionContext tx)
        {
            StoragePreconditions.notBlankNotNegative(v,max);
            if (!ready() || max < PER_MB || !isMolten() || !v.equals(getResource())) return 0;
            int amount=(int)Math.min(alloy.amount(),max/PER_MB); if(amount<=0) return 0;
            updateSnapshots(tx); return (long)alloy.drain(amount)*PER_MB;
        }
        @Override public boolean isResourceBlank() { return getResource().isBlank(); }
        @Override public FluidVariant getResource()
        {
            if(!ready() || level==null || alloy.amount()==0) return FluidVariant.blank();
            Identifier id=MetalAlloy.fluidId(alloy.result(level));
            var fluid=id==null ? Fluids.EMPTY : BuiltInRegistries.FLUID.getOptional(id).orElse(Fluids.EMPTY);
            return fluid==Fluids.EMPTY ? FluidVariant.blank() : FluidVariant.of(fluid);
        }
        @Override public long getAmount() { return (long)alloy.amount()*PER_MB; }
        @Override public long getCapacity() { return (long) Math.max(capacity(), alloy.amount()) * PER_MB; }
    }
}
