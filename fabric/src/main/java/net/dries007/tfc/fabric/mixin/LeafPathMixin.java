/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric.mixin;

import java.util.Set;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.pathfinder.NodeEvaluator;
import net.minecraft.world.level.pathfinder.PathType;
import net.minecraft.world.level.pathfinder.PathfindingContext;
import net.minecraft.world.level.pathfinder.WalkNodeEvaluator;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

/** TFC's own land animals walk through leaves, which are not solid. */
@Mixin(WalkNodeEvaluator.class)
public abstract class LeafPathMixin extends NodeEvaluator
{
    @Unique private static final Set<String> TFC$VANILLA_PATHS = Set.of("fox", "panda", "ocelot", "frog");

    @ModifyReturnValue(method = "getPathType(Lnet/minecraft/world/level/pathfinder/PathfindingContext;III)Lnet/minecraft/world/level/pathfinder/PathType;", at = @At("RETURN"))
    private PathType tfc$throughLeaves(PathType type, PathfindingContext context, int x, int y, int z)
    {
        if (type != PathType.LEAVES || mob == null) return type;
        final var id = BuiltInRegistries.ENTITY_TYPE.getKey(mob.getType());
        return id.getNamespace().equals("tfc") && !TFC$VANILLA_PATHS.contains(id.getPath()) ? PathType.OPEN : type;
    }
}
