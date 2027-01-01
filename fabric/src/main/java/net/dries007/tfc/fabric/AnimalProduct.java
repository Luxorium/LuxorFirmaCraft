/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;

import net.fabricmc.fabric.api.transfer.v1.fluid.FluidConstants;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidVariant;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

/** Server-side offer for one harvest. Milk uses Fabric transfer units, all other products use item stacks. */
public final class AnimalProduct
{
    public enum Kind { WOOL, MILK, EGG, FEATHERS }

    private final Kind kind;
    private final ServerLevel level;
    private final BlockPos pos;
    private final LivingEntity animal;
    private final Player player;
    private final ItemStack tool;
    private ItemStack stack;
    private FluidVariant fluid = FluidVariant.blank();
    private long amount;
    private int uses = 1;

    AnimalProduct(Kind kind, ServerLevel level, LivingEntity animal, Player player, ItemStack tool, ItemStack stack)
    {
        this.kind = kind;
        this.level = level;
        this.pos = animal.blockPosition().immutable();
        this.animal = animal;
        this.player = player;
        this.tool = tool.copy();
        this.stack = stack;
        if (kind == Kind.MILK) setFluid(FluidVariant.of(Liquids.MILK), FluidConstants.BUCKET);
    }

    public Kind kind() { return kind; }
    public ServerLevel level() { return level; }
    public BlockPos pos() { return pos; }
    public LivingEntity animal() { return animal; }
    /** Null for natural or automated harvesting. */
    public Player player() { return player; }
    public ItemStack tool() { return tool.copy(); }
    public ItemStack item() { return stack.copy(); }
    public FluidVariant fluid() { return fluid; }
    public long amount() { return amount; }
    public int uses() { return uses; }

    public void setItem(ItemStack value)
    {
        if (kind == Kind.MILK || !value.isEmpty() && value.getCount() > value.getMaxStackSize())
            throw new IllegalArgumentException("Expected a valid item product");
        stack = value.copy();
    }

    public void setFluid(FluidVariant value, long droplets)
    {
        if (kind != Kind.MILK || value.isBlank() || droplets <= 0) throw new IllegalArgumentException("Expected a positive fluid product");
        fluid = value;
        amount = droplets;
    }

    public void setUses(int value)
    {
        if (value < 0) throw new IllegalArgumentException("Expected non-negative harvest uses");
        uses = value;
    }

    int applyUses(int previous) { return (int) Math.min(Integer.MAX_VALUE, (long) previous + uses); }
    boolean accepted() { return TFCEvents.ANIMAL_PRODUCT.invoker().allow(this); }
}
