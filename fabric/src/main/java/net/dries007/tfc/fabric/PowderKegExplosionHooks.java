/* Licensed under the EUPL, Version 1.2. */
package net.dries007.tfc.fabric;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.IdentityHashMap;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.ExplosionDamageCalculator;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/** Preserves upstream final-stage filtering while leaving vanilla ray traversal intact. */
public final class PowderKegExplosionHooks {
    private static final TagKey<Block> CANNOT_BREAK=TagKey.create(Registries.BLOCK,LFC.id("explosion_proof"));
    private static final TagKey<Block> NATURAL=TagKey.create(Registries.BLOCK,LFC.id("powderkeg_breaking_blocks"));
    private static final ThreadLocal<Deque<IdentityHashMap<Explosion,Boolean>>> ACTIVE=new ThreadLocal<>();
    static void explode(ServerLevel level,Entity igniter,Vec3 where,int strength){
        if(strength<=0)return;
        final boolean natural=PowderKegConfig.onlyNatural();
        Deque<IdentityHashMap<Explosion,Boolean>> stack=ACTIVE.get();
        if(stack==null){stack=new ArrayDeque<>();ACTIVE.set(stack);}
        var frame=new IdentityHashMap<Explosion,Boolean>();stack.push(frame);
        try {
            // TFC always requests DESTROY (no gamerule-controlled drop decay), uses vanilla
            // resistance rays, then filters its shuffled block list immediately before hits.
            var explosion=new net.minecraft.world.level.ServerExplosion(level,null,level.damageSources().explosion((Entity)null,(Entity)null),
                new ExplosionDamageCalculator(),where,strength,false,Explosion.BlockInteraction.DESTROY) {
                @Override public Entity getDirectSourceEntity(){return igniter;}
                @Override public net.minecraft.world.entity.LivingEntity getIndirectSourceEntity(){return igniter instanceof net.minecraft.world.entity.LivingEntity living?living:null;}
            };
            frame.put(explosion,natural);
            int blockCount=explosion.explode();
            var particles=net.minecraft.util.random.WeightedList.of(
                new net.minecraft.core.particles.ExplosionParticleInfo(net.minecraft.core.particles.ParticleTypes.POOF,.5f,1),
                new net.minecraft.core.particles.ExplosionParticleInfo(net.minecraft.core.particles.ParticleTypes.SMOKE,1,1));
            var primary=explosion.isSmall()?net.minecraft.core.particles.ParticleTypes.EXPLOSION:net.minecraft.core.particles.ParticleTypes.EXPLOSION_EMITTER;
            for(var player:level.players()) if(player.distanceToSqr(where)<4096)
                player.connection.send(new net.minecraft.network.protocol.game.ClientboundExplodePacket(where,strength,blockCount,java.util.Optional.of(primary),java.util.Optional.of(net.minecraft.sounds.SoundEvents.GENERIC_EXPLODE),particles));
        } finally {stack.pop();if(stack.isEmpty())ACTIVE.remove();}
    }
    /** Called by the server explosion mixin just before invoking the current block's hit handler. */
    public static boolean allow(Explosion explosion,BlockState state){
        Deque<IdentityHashMap<Explosion,Boolean>> stack=ACTIVE.get();
        if(stack!=null) for(var frame:stack) if(frame.containsKey(explosion)) return frame.get(explosion)?state.is(NATURAL):!state.is(CANNOT_BREAK);
        return true;
    }
    private PowderKegExplosionHooks(){}
}
