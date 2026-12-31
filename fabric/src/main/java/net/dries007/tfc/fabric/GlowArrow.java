/* Adapted from TFC's GlowArrow and IGlow, licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
import net.minecraft.world.item.ArrowItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.portal.TeleportTransition;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

/** An arrow that lights its surroundings and marks what it hits with glowing ink. */
final class GlowArrow extends AbstractArrow
{
    static EntityType<GlowArrow> TYPE;
    private BlockPos light = BlockPos.ZERO;

    static void register()
    {
        var key = ResourceKey.<EntityType<?>>create(Registries.ENTITY_TYPE, LFC.id("glow_arrow"));
        TYPE = Registry.register(BuiltInRegistries.ENTITY_TYPE, key, EntityType.Builder.<GlowArrow>of(GlowArrow::new, MobCategory.MISC).sized(.5f, .5f).clientTrackingRange(4).updateInterval(20).build(key));
        LFC.item("glow_arrow", p -> new ArrowItem(p) {
            @Override public AbstractArrow createArrow(Level level, ItemStack ammo, LivingEntity shooter, ItemStack weapon) { return new GlowArrow(level, shooter, weapon); }
        });
    }
    GlowArrow(EntityType<? extends AbstractArrow> type, Level level) { super(type, level); }
    GlowArrow(Level level, LivingEntity shooter, ItemStack weapon) { super(TYPE, shooter, level, new ItemStack(Items.ARROW), weapon); }

    BlockPos light() { return light; }
    @Override protected ItemStack getPickupItem() { return new ItemStack(Items.ARROW); }
    @Override protected ItemStack getDefaultPickupItem() { return new ItemStack(Items.ARROW); }
    @Override protected void doPostHurtEffects(LivingEntity target)
    {
        super.doPostHurtEffects(target); target.addEffect(new MobEffectInstance(InkEffects.GLOW_INK, 200), getEffectSource());
    }
    @Override protected void addAdditionalSaveData(ValueOutput out)
    {
        super.addAdditionalSaveData(out); out.putInt("lightX", light.getX()); out.putInt("lightY", light.getY()); out.putInt("lightZ", light.getZ());
    }
    @Override protected void readAdditionalSaveData(ValueInput in)
    {
        super.readAdditionalSaveData(in); light = new BlockPos(in.getIntOr("lightX", 0), in.getIntOr("lightY", 0), in.getIntOr("lightZ", 0));
    }
    @Override public void tick()
    {
        super.tick();
        if (level() instanceof ServerLevel server) { if (tickCount % (getDeltaMovement().lengthSqr() < .01 ? 20 : 5) == 0) moveLight(server); }
        else if (!isInGround()) level().addParticle(ParticleTypes.GLOW_SQUID_INK, getX(), getY(), getZ(), 0, 0, 0);
    }
    private void moveLight(ServerLevel level)
    {
        final BlockPos here = blockPosition();
        if (!light.equals(BlockPos.ZERO) && light.distSqr(here) <= 4) return;
        removeLight();
        final BlockState state = level.getBlockState(here); final FluidState fluid = state.getFluidState();
        if (!state.isAir() && (!(state.getBlock() instanceof LiquidBlock) || !fluid.isSource())) return;
        final WoodWater.Content content = WoodWater.of(fluid);
        if (!fluid.isEmpty() && content == WoodWater.Content.EMPTY) return;
        if (level.setBlockAndUpdate(here, LFC.block("light").defaultBlockState().setValue(GlowLight.LEVEL, 10).setValue(WoodWater.FLUID, content))) light = here.immutable();
    }
    private void removeLight()
    {
        if (!(level() instanceof ServerLevel server) || light.equals(BlockPos.ZERO) || !server.hasChunkAt(light)) return;
        final BlockState state = server.getBlockState(light);
        if (state.is(LFC.block("light"))) server.setBlockAndUpdate(light, state.getFluidState().createLegacyBlock());
        light = BlockPos.ZERO;
    }
    @Override public void remove(RemovalReason reason) { removeLight(); super.remove(reason); }
    @Override public Entity teleport(TeleportTransition transition) { removeLight(); return super.teleport(transition); }
}
