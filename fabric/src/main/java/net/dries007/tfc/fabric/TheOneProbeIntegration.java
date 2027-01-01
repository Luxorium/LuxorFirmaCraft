/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;

import mcjty.theoneprobe.api.IProbeHitData;
import mcjty.theoneprobe.api.IProbeHitEntityData;
import mcjty.theoneprobe.api.IProbeInfo;
import mcjty.theoneprobe.api.IProbeInfoEntityProvider;
import mcjty.theoneprobe.api.IProbeInfoProvider;
import mcjty.theoneprobe.api.ITheOneProbe;
import mcjty.theoneprobe.api.ProbeMode;
import mcjty.theoneprobe.api.TheOneProbePlugin;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

/** TheOneProbeIntegration with Fabric's optional plugin entry point in place of IMC. */
public final class TheOneProbeIntegration implements TheOneProbePlugin
{
    @Override
    public void register(ITheOneProbe registry)
    {
        InspectionTips.blocks((name, tooltip, block) -> registry.registerProvider(new BlockProvider(LFC.id(name), tooltip, block)));
        AnimalInspection.register((name, tooltip, entity) -> registry.registerEntityProvider(new EntityProvider(LFC.id(name).toString(), tooltip, entity)));
    }

    private record BlockProvider(Identifier getID, InspectionTips.BlockTip tooltip, Class<? extends Block> blockClass) implements IProbeInfoProvider
    {
        @Override
        public void addProbeInfo(ProbeMode probeMode, IProbeInfo info, Player player, Level level, BlockState state, IProbeHitData data)
        {
            if (blockClass.isInstance(state.getBlock()) && data.getPos() != null)
            {
                tooltip.display(level, state, data.getPos(), level.getBlockEntity(data.getPos()), player, info::text);
            }
        }
    }

    private record EntityProvider(String getID, InspectionTips.EntityTip tooltip, Class<? extends Entity> entityClass) implements IProbeInfoEntityProvider
    {
        @Override
        public void addProbeEntityInfo(ProbeMode probeMode, IProbeInfo info, Player player, Level level, Entity entity, IProbeHitEntityData data)
        {
            if (entityClass.isInstance(entity))
            {
                tooltip.display(level, entity, player, info::text);
            }
        }
    }
}
