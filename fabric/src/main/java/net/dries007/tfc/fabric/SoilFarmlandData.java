/* Licensed under the EUPL, Version 1.2. https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12 */
package net.dries007.tfc.fabric;

import net.fabricmc.fabric.api.object.builder.v1.block.entity.FabricBlockEntityTypeBuilder;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderGetter;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

public final class SoilFarmlandData extends BlockEntity
{
    public enum Nutrient { NITROGEN, PHOSPHORUS, POTASSIUM }
    static BlockEntityType<SoilFarmlandData> type;
    private float nitrogen, phosphorus, potassium, water;
    private long tick = Integer.MIN_VALUE, waterTick, soilCalendarTick = -1;
    private int hydration;

    static void register(Block[] blocks)
    {
        type = Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, LFC.id("farmland"),
            FabricBlockEntityTypeBuilder.create(SoilFarmlandData::new, blocks).build());
    }

    SoilFarmlandData(BlockPos pos, BlockState state) { super(type, pos, state); }

    public float nutrient(Nutrient nutrient)
    {
        return switch (nutrient) { case NITROGEN -> nitrogen; case PHOSPHORUS -> phosphorus; case POTASSIUM -> potassium; };
    }

    public void setNutrient(Nutrient nutrient, float value)
    {
        setNutrientQuietly(nutrient, value);
        sync();
    }

    private void setNutrientQuietly(Nutrient nutrient, float value)
    {
        value = Float.isFinite(value) ? Math.clamp(value, 0, 1) : 0;
        switch (nutrient) { case NITROGEN -> nitrogen = value; case PHOSPHORUS -> phosphorus = value; case POTASSIUM -> potassium = value; }
    }

    public float consumeNutrient(Nutrient nutrient, float amount)
    {
        if (!Float.isFinite(amount)) return 0;
        final float consumed = Math.min(nutrient(nutrient), Math.max(0, amount));
        if (consumed > 0) setNutrient(nutrient, nutrient(nutrient) - consumed);
        return consumed;
    }

    void fertilize(float n, float p, float k, float multiplier)
    {
        setNutrientQuietly(Nutrient.NITROGEN, nitrogen + n * multiplier);
        setNutrientQuietly(Nutrient.PHOSPHORUS, phosphorus + p * multiplier);
        setNutrientQuietly(Nutrient.POTASSIUM, potassium + k * multiplier);
        sync();
    }

    public float additionalWater() { return water; }
    public int hydration() { return hydration; }

    public void addWater(float amount)
    {
        if (!Float.isFinite(amount)) return;
        water = Math.clamp(water + amount, 0f, 15f);
        sync();
    }

    private void sync()
    {
        setChanged();
        if (level instanceof ServerLevel server) server.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
    }

    static void tick(Level level, BlockPos pos, BlockState state, SoilFarmlandData data)
    {
        if (!(level instanceof ServerLevel server) || Math.floorMod(server.getGameTime() + pos.asLong(), 200) != 0) return;
        final long calendar = CalendarSystem.now(server).ticks();
        final long delta = data.soilCalendarTick < 0 ? 0 : Math.max(0, calendar - data.soilCalendarTick);
        final float nextWater = Math.min(15f, data.water + delta * 0.001f);
        final int nextHydration = SoilFarmland.hydration(server, pos);
        data.soilCalendarTick = calendar;
        data.tick = CalendarSystem.playerTicks(server);
        data.waterTick = data.tick;
        if (nextWater != data.water || nextHydration != data.hydration)
        {
            data.water = nextWater;
            data.hydration = nextHydration;
            data.sync();
        }
        else data.setChanged();
    }

    @Override protected void loadAdditional(ValueInput input)
    {
        super.loadAdditional(input);
        setNutrientQuietly(Nutrient.NITROGEN, input.getFloatOr("n", 0));
        setNutrientQuietly(Nutrient.PHOSPHORUS, input.getFloatOr("p", 0));
        setNutrientQuietly(Nutrient.POTASSIUM, input.getFloatOr("k", 0));
        final float legacyWater = input.getFloatOr("water", 0);
        water = Float.isFinite(legacyWater) ? Math.clamp(legacyWater, 0f, 15f) : 0;
        tick = input.getLongOr("tick", Integer.MIN_VALUE);
        waterTick = input.getLongOr("waterTick", 0);
        soilCalendarTick = input.getLongOr("soilCalendarTick", -1);
        hydration = Math.clamp(input.getIntOr("hydration", 0), 0, 100);
    }

    @Override protected void saveAdditional(ValueOutput output)
    {
        super.saveAdditional(output);
        output.putFloat("n", nitrogen); output.putFloat("p", phosphorus); output.putFloat("k", potassium);
        output.putFloat("water", water); output.putLong("tick", tick); output.putLong("waterTick", waterTick);
        output.putLong("soilCalendarTick", soilCalendarTick); output.putInt("hydration", hydration);
    }

    @Override public ClientboundBlockEntityDataPacket getUpdatePacket() { return ClientboundBlockEntityDataPacket.create(this); }
    @Override public CompoundTag getUpdateTag(HolderGetter.Provider registries) { return saveCustomOnly(registries); }
}
