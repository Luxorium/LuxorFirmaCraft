/* Licensed under the EUPL, Version 1.2. https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12 */
package net.dries007.tfc.fabric;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.LIT;
final class ForgeMolten extends Block
{
    static final IntegerProperty LAYERS = IntegerProperty.create("layers", 1, 4);
    ForgeMolten(Properties p) { super(p.requiresCorrectToolForDrops().strength(-1f, 3600000f).noOcclusion().lightLevel(s -> s.getValue(LIT) ? 15 : 0)); registerDefaultState(defaultBlockState().setValue(LAYERS, 1).setValue(LIT, false)); }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) { b.add(LAYERS, LIT); }
    @Override protected VoxelShape getShape(BlockState s, BlockGetter level, BlockPos pos, CollisionContext ctx) { return box(0, 0, 0, 16, 4 * s.getValue(LAYERS), 16); }
    @Override public void stepOn(Level level, BlockPos pos, BlockState state, Entity entity)
    {
        if (state.getValue(LIT) && entity instanceof LivingEntity && level instanceof ServerLevel server)
            entity.hurtServer(server, entity.damageSources().hotFloor(), 1f);
        super.stepOn(level, pos, state, entity);
    }
    @Override public void animateTick(BlockState state, Level level, BlockPos pos, RandomSource random)
    {
        if (!state.getValue(LIT) || !level.isEmptyBlock(pos.above())) return;
        final double x = pos.getX() + .5, y = pos.getY() + 1.1, z = pos.getZ() + .5;
        level.addParticle(ParticleTypes.CAMPFIRE_COSY_SMOKE, x, y, z, (random.nextDouble() - random.nextDouble()) * .1, .2, (random.nextDouble() - random.nextDouble()) * .1);
        if (random.nextInt(10) == 0) level.addParticle(ParticleTypes.LAVA, x, y, z, 0, .5, 0);
    }
}
