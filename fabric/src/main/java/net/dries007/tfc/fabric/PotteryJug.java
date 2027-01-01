/*
 * Licensed under the EUPL, Version 1.2.
 * You may obtain a copy of the Licence at:
 * https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12
 */

package net.dries007.tfc.fabric;

import java.util.List;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidConstants;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidStorage;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidVariant;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponentPatch;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.TagKey;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemUseAnimation;
import net.minecraft.world.item.ItemUtils;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.ItemLore;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;

import net.dries007.tfc.fabric.util.data.Drinkable;

final class PotteryJug extends Item
{
    private static final String WATER = "tfc:jug_water";
    private static final String FLUID = "tfc:jug_fluid";
    private static final String DROPLETS = "tfc:jug_droplets";
    private static final long PER_MB = FluidConstants.BUCKET / 1000;
    static final long CAPACITY = FluidConstants.BUCKET / 10;
    private static final TagKey<Fluid> USABLE = TagKey.create(Registries.FLUID, LFC.id("usable_in_jug"));
    private static final DataComponentType<CompoundTag> LEGACY_FLUID = DataComponentType.<CompoundTag>builder()
        .persistent(CompoundTag.CODEC).networkSynchronized(ByteBufCodecs.fromCodecWithRegistriesTrusted(CompoundTag.CODEC)).build();

    record Content(FluidVariant variant, long amount, boolean blocked) {}
    private static final Content EMPTY = new Content(FluidVariant.blank(), 0, false);
    private static final Content INVALID = new Content(FluidVariant.blank(), 0, true);

    static void registerComponent()
    {
        Registry.register(BuiltInRegistries.DATA_COMPONENT_TYPE, LFC.id("fluid"), LEGACY_FLUID);
        JugConfig.register();
        JugSounds.register();
    }

    static void registerStorage()
    {
        FluidStorage.ITEM.registerForItems((stack, context) -> new JugFluidStorage(context, stack.getItem()), LFC.item("ceramic/jug"));
    }

    PotteryJug(Properties properties)
    {
        super(properties);
    }

    static Content content(ItemStack stack)
    {
        if (stack.isEmpty()) return EMPTY;
        final CompoundTag legacy = stack.get(LEGACY_FLUID);
        final CustomData custom = stack.get(DataComponents.CUSTOM_DATA);
        final CompoundTag data = custom == null ? new CompoundTag() : custom.copyTag();
        if (legacy != null && (legacy.contains("id") || legacy.contains("amount") || legacy.contains("components")))
        {
            final Identifier id = Identifier.tryParse(legacy.getStringOr("id", ""));
            final int mb = legacy.getIntOr("amount", 0);
            if (id == null || mb <= 0) return INVALID;
            final Fluid fluid = BuiltInRegistries.FLUID.getOptional(id).orElse(Fluids.EMPTY);
            if (fluid == Fluids.EMPTY) return INVALID;
            DataComponentPatch components = DataComponentPatch.EMPTY;
            if (legacy.contains("components"))
            {
                final Tag raw = legacy.get("components");
                components = DataComponentPatch.CODEC.parse(NbtOps.INSTANCE, raw).result().orElse(null);
                if (components == null) return INVALID;
            }
            final long amount = data.contains(DROPLETS) ? data.getLongOr(DROPLETS, -1) : (long) mb * PER_MB;
            if (amount <= 0 || (data.contains(DROPLETS) && millibuckets(amount) != mb)) return INVALID;
            return new Content(FluidVariant.of(fluid, components), amount, false);
        }
        if (data.contains(FLUID))
        {
            final String name = data.getStringOr(FLUID, "");
            final Identifier id = name.isEmpty() ? null : Identifier.tryParse(name);
            if (id == null) return INVALID;
            final Fluid fluid = BuiltInRegistries.FLUID.getOptional(id).orElse(Fluids.EMPTY);
            return fluid == Fluids.EMPTY ? INVALID : new Content(FluidVariant.of(fluid), CAPACITY, false);
        }
        final int water = data.getIntOr(WATER, 0);
        if (water > 0) return new Content(FluidVariant.of(Fluids.WATER), (long) water * PER_MB, false);
        return EMPTY;
    }

    static long capacity() { return (long) JugConfig.get().jugCapacity() * PER_MB; }

    static boolean canContain(FluidVariant resource)
    {
        return !resource.isBlank() && resource.getFluid().builtInRegistryHolder().is(USABLE);
    }

    static Component fluidName(Fluid fluid)
    {
        if (Identifier.withDefaultNamespace("milk").equals(BuiltInRegistries.FLUID.getKey(fluid)))
            return Component.translatable("item.minecraft.milk_bucket");
        return Component.translatable(fluid.defaultFluidState().createLegacyBlock().getBlock().getDescriptionId());
    }

    static int millibuckets(long amount)
    {
        final long rounded = amount / PER_MB + (amount % PER_MB == 0 ? 0 : 1);
        return (int) Math.min(Integer.MAX_VALUE, rounded);
    }

    private static ItemLore fluidLore(Fluid fluid, long amount, int capacity)
    {
        return new ItemLore(List.of(Component.translatable("tfc.tooltip.fluid_units_and_capacity_of", millibuckets(amount), capacity, fluidName(fluid))));
    }

    static boolean setContent(ItemStack stack, FluidVariant resource, long amount)
    {
        return setContent(stack, resource, amount, JugConfig.get().jugCapacity(), LFC.id("ceramic/jug"), LFC.id("ceramic/jug_filled"), true);
    }

    static boolean setContent(ItemStack stack, FluidVariant resource, long amount, int capacity,
        Identifier emptyModel, Identifier filledModel, boolean updateLore)
    {
        if (amount < 0 || (amount > 0 && resource.isBlank())) return false;
        final CompoundTag old = stack.get(LEGACY_FLUID);
        final CompoundTag legacy = old == null ? new CompoundTag() : old.copy();
        legacy.remove("id");
        legacy.remove("amount");
        legacy.remove("components");
        if (amount > 0)
        {
            legacy.putString("id", BuiltInRegistries.FLUID.getKey(resource.getFluid()).toString());
            legacy.putInt("amount", millibuckets(amount));
            if (!resource.getComponentsPatch().isEmpty())
            {
                final Tag components = DataComponentPatch.CODEC.encodeStart(NbtOps.INSTANCE, resource.getComponentsPatch()).result().orElse(null);
                if (components == null) return false;
                legacy.put("components", components);
            }
        }
        final Content previous = content(stack);
        if (legacy.isEmpty()) stack.remove(LEGACY_FLUID);
        else stack.set(LEGACY_FLUID, legacy);
        CustomData.update(DataComponents.CUSTOM_DATA, stack, tag -> {
            tag.remove(WATER);
            tag.remove(FLUID);
            if (amount > 0) tag.putLong(DROPLETS, amount);
            else tag.remove(DROPLETS);
        });
        stack.set(DataComponents.ITEM_MODEL, amount > 0 ? filledModel : emptyModel);
        final ItemLore lore = stack.getOrDefault(DataComponents.LORE, ItemLore.EMPTY);
        if (updateLore && (lore.lines().isEmpty() || (!previous.variant().isBlank() && lore.equals(fluidLore(previous.variant().getFluid(), previous.amount(), capacity)))))
            stack.set(DataComponents.LORE, amount == 0 ? ItemLore.EMPTY : fluidLore(resource.getFluid(), amount, capacity));
        return true;
    }

    @Override
    public Component getName(ItemStack stack)
    {
        final Content contained = content(stack);
        return !contained.variant().isBlank() ? Component.translatable("item.tfc.ceramic.jug.filled", fluidName(contained.variant().getFluid())) : super.getName(stack);
    }

    @Override
    public InteractionResult use(Level level, Player player, InteractionHand hand)
    {
        final ItemStack stack = player.getItemInHand(hand);
        final Content contained = content(stack);
        if (contained.blocked()) return InteractionResult.FAIL;
        final BlockHitResult hit = getPlayerPOVHitResult(level, player, ClipContext.Fluid.SOURCE_ONLY);
        if (hit.getType() == HitResult.Type.BLOCK && level instanceof net.minecraft.server.level.ServerLevel server
            && JugWorldTransfer.transfer(server, player, hand, hit)) return InteractionResult.SUCCESS;
        if (contained.variant().isBlank())
        {
            level.playSound(player, player.blockPosition(), JugSounds.BLOW, SoundSource.PLAYERS, 1f, 0.8f + (float) player.getLookAngle().y() / 2f);
            return InteractionResult.SUCCESS;
        }
        if (stack.getCount() != 1) return InteractionResult.FAIL;

        if (player.isShiftKeyDown())
        {
            if (!level.isClientSide())
            {
                setContent(stack, FluidVariant.blank(), 0);
                level.playSound(null, player.blockPosition(), SoundEvents.BUCKET_EMPTY, SoundSource.PLAYERS, 0.5f, 1.2f);
            }
            return InteractionResult.CONSUME;
        }
        final Drinkable drinkable = Drinkable.get(contained.variant().getFluid());
        if (drinkable == null) return InteractionResult.PASS;
        if (Survival.thirst(player) >= 100f && !drinkable.mayDrinkWhenFull() || contained.amount() < PER_MB) return InteractionResult.FAIL;
        return ItemUtils.startUsingInstantly(level, player, hand);
    }

    @Override
    public ItemUseAnimation getUseAnimation(ItemStack stack)
    {
        return ItemUseAnimation.DRINK;
    }

    @Override
    public int getUseDuration(ItemStack stack, LivingEntity entity)
    {
        return 32;
    }

    @Override
    public ItemStack finishUsingItem(ItemStack stack, Level level, LivingEntity entity)
    {
        final Content contained = content(stack);
        if (!(level instanceof net.minecraft.server.level.ServerLevel) || stack.getCount() != 1 || contained.blocked() || contained.variant().isBlank()) return stack;
        // NeoForge fluid amounts are whole millibuckets. Keep any Fabric-only
        // fractional remainder instead of silently discarding it on a drink.
        final long wholeMb = Math.min(Integer.MAX_VALUE, contained.amount() / PER_MB);
        if (wholeMb <= 0 || !setContent(stack, contained.variant(), contained.amount() - wholeMb * PER_MB)) return stack;
        final Drinkable drinkable = Drinkable.get(contained.variant().getFluid());
        if (entity instanceof Player player && drinkable != null) drinkable.onDrink(player, (int) wholeMb);
        if (entity.getRandom().nextFloat() < JugConfig.get().jugBreak())
        {
            stack.shrink(1);
            level.playSound(null, entity.blockPosition(), JugSounds.CERAMIC_BREAK, SoundSource.PLAYERS, 1f, 1f);
        }
        return stack;
    }
}
