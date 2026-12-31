/* Licensed under the EUPL, Version 1.2. https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12 */
package net.dries007.tfc.fabric;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.core.registries.BuiltInClientRegistries;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.MobRenderer;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.AnimationState;
import net.minecraft.world.level.block.Block;
final class WildPredatorsClient
{
    private static final TagKey<Block> CRAWL=TagKey.create(Registries.BLOCK,LFC.id("bear_crawls_on"));
    static void register()
    {
        for(String name:WildPredators.NAMES)
            Registry.register(BuiltInClientRegistries.ENTITY_RENDERER,LFC.id(name),(EntityRendererProvider<WildPredators>)ctx->new BearRenderer(ctx,name));
        for(String name:new String[]{"wolf","hyena","direwolf","crocodile"})
            Registry.register(BuiltInClientRegistries.ENTITY_RENDERER,LFC.id(name),(EntityRendererProvider<WildPredators>)ctx->new BearRenderer(ctx,name));
    }
    static final class State extends LivingEntityRenderState
    {final AnimationState sleeping=new AnimationState(),attacking=new AnimationState();boolean water,crawling,aggressive,male;}
    static final class BearRenderer extends MobRenderer<WildPredators,State,EntityModel<State>>
    {
        final String name;
        BearRenderer(EntityRendererProvider.Context ctx,String name){super(ctx,model(name),name.endsWith("_bear")||name.equals("direwolf")?.9f:name.equals("wolf")||name.equals("hyena")?.5f:.8f);this.name=name;}
        private static EntityModel<State> model(String name)
        {
            return switch(name){
                case "wolf"->new WildModelWolf(WildModelWolf.createBodyLayer().bakeRoot());
                case "hyena"->new WildModelHyena(WildModelHyena.createBodyLayer().bakeRoot());
                case "direwolf"->new WildModelDirewolf(WildModelDirewolf.createBodyLayer().bakeRoot());
                case "crocodile"->new WildModelCrocodile(WildModelCrocodile.createBodyLayer().bakeRoot());
                case "polar_bear"->new WildModelPolarBear(WildModelPolarBear.createBodyLayer().bakeRoot());
                case "grizzly_bear"->new WildModelGrizzlyBear(WildModelGrizzlyBear.createBodyLayer().bakeRoot());
                case "black_bear"->new WildModelBlackBear(WildModelBlackBear.createBodyLayer().bakeRoot());
                case "cougar", "panther"->new WildModelCougar(WildModelCougar.createBodyLayer().bakeRoot());
                case "lion"->new WildModelLion(WildModelLion.createBodyLayer().bakeRoot());
                case "sabertooth"->new WildModelSabertooth(WildModelSabertooth.createBodyLayer().bakeRoot());
                default->new WildModelTiger(WildModelTiger.createBodyLayer().bakeRoot());};
        }
        @Override public State createRenderState(){return new State();}
        @Override public void extractRenderState(WildPredators bear,State state,float partial)
        {super.extractRenderState(bear,state,partial);state.water=bear.isInWater();state.crawling=bear.level().getBlockState(bear.getOnPos()).is(CRAWL);state.aggressive=bear.isAggressive();state.male=bear.male();state.sleeping.copyFrom(bear.sleepingAnimation);state.attacking.copyFrom(bear.attackingAnimation);}
        @Override protected void scale(State state,PoseStack pose)
        {float factor=(name.equals("grizzly_bear")||name.equals("wolf")||name.equals("hyena")?1.1f:name.equals("black_bear")?.9f:1f)*(state.isBaby?.7f:1f);pose.scale(factor,factor,factor);super.scale(state,pose);}
        @Override public Identifier getTextureLocation(State state){return LFC.id("textures/entity/animal/"+name+".png");}
    }
    private WildPredatorsClient(){}
}
