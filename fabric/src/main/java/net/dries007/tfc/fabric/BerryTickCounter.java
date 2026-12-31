/* Licensed under the EUPL, Version 1.2. https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12 */
package net.dries007.tfc.fabric;

import java.util.HashSet;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

/** The shared upstream tick-counter block entity; registrations add their supported blocks. */
public final class BerryTickCounter extends BlockEntity
{
    private static final Set<Block> SUPPORTED = new HashSet<>();
    private static BlockEntityType<BerryTickCounter> type;
    private long tick = Integer.MIN_VALUE;

    static void register()
    {
        type = Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, LFC.id("tick_counter"),
            new BlockEntityType<>(BerryTickCounter::new, SUPPORTED));
    }
    public static void support(Block block) { SUPPORTED.add(block); }
    public BerryTickCounter(BlockPos pos, BlockState state) { super(type, pos, state); }
    public long lastTick() { return tick; }
    public void reset(ServerLevel level) { tick = CalendarSystem.playerTicks(level); setChanged(); }
    @Override protected void loadAdditional(ValueInput in) { super.loadAdditional(in); tick = in.getLongOr("tick", Integer.MIN_VALUE); }
    @Override protected void saveAdditional(ValueOutput out) { super.saveAdditional(out); out.putLong("tick", tick); }
}
