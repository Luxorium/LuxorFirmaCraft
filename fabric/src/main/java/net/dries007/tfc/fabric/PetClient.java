/* Adapted from TFC pet renderers, licensed under EUPL 1.2. */
package net.dries007.tfc.fabric;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.core.registries.BuiltInClientRegistries;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.model.animal.feline.AdultCatModel;
import net.minecraft.client.model.animal.feline.AdultFelineModel;
import net.minecraft.client.model.animal.wolf.AdultWolfModel;
import net.minecraft.client.model.geom.builders.CubeDeformation;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.MobRenderer;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.state.CatRenderState;
import net.minecraft.client.renderer.entity.state.WolfRenderState;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.entity.animal.feline.CatVariant;

final class PetClient
{
    static void register()
    {
        EntityRendererProvider<PetAnimal> dog=Dog::new,cat=Cat::new;
        Registry.register(BuiltInClientRegistries.ENTITY_RENDERER,LFC.id("dog"),dog);
        Registry.register(BuiltInClientRegistries.ENTITY_RENDERER,LFC.id("cat"),cat);
        PetAnimal.CLIENT_OPEN=animal->Minecraft.getInstance().gui.setScreen(new Commands(animal));
    }
    private static final class Commands extends Screen
    {
        private final PetAnimal animal;
        private int titleY;
        Commands(PetAnimal animal){super(Component.translatable("tfc.screen.pet_command"));this.animal=animal;}
        @Override protected void init()
        {
            final int rows = PetAnimal.Command.values().length - (animal.getHealth() < 5 ? 1 : 0);
            int y = (height - rows * 24) / 2 + 14;
            titleY = y - 26;
            for(PetAnimal.Command command:PetAnimal.Command.values())
            {
                if(command==PetAnimal.Command.SIT && animal.getHealth()<5)continue;
                addRenderableWidget(Button.builder(Component.translatable("tfc.enum.command."+command.name().toLowerCase(java.util.Locale.ROOT)),button->{
                    ClientPlayNetworking.send(new PetCommand(animal.getId(),command.ordinal()));onClose();
                }).tooltip(Component.translatable("tfc.enum.command."+command.name().toLowerCase(java.util.Locale.ROOT)+".tooltip")).bounds(width/2-100,y,200,20).build());y+=24;
            }
        }
        @Override public void extractRenderState(net.minecraft.client.gui.GuiGraphicsExtractor gui)
        { gui.centeredText(font,title,width/2,titleY,0xffffffff); super.extractRenderState(gui); }
        @Override public boolean isPauseScreen(){return false;}
    }
    private static final class DogState extends WolfRenderState { boolean sleeping; }
    private static final class CatState extends CatRenderState { boolean sleeping; }
    private static final class Dog extends MobRenderer<PetAnimal,DogState,AdultWolfModel>
    {
        Dog(EntityRendererProvider.Context context)
        {
            super(context,new AdultWolfModel(LayerDefinition.create(AdultWolfModel.createBodyLayer(CubeDeformation.NONE),64,32).bakeRoot()),.5f);
            addLayer(new RenderLayer<DogState,AdultWolfModel>(this){
                @Override public void submit(PoseStack pose,SubmitNodeCollector collector,int light,DogState state,float y,float x)
                {if(state.collarColor!=null && !state.isInvisible)renderColoredCutoutModel(getParentModel(),Identifier.withDefaultNamespace("textures/entity/wolf/wolf_collar.png"),pose,collector,light,state,net.minecraft.util.CommonColors.TEXTURE_TINT_COLORS.pick(state.collarColor),1);}
            });
        }
        @Override public DogState createRenderState(){return new DogState();}
        @Override public void extractRenderState(PetAnimal animal,DogState state,float partial)
        {
            super.extractRenderState(animal,state,partial);state.sleeping=animal.sleeping();state.isSitting=animal.sitting()||state.sleeping;state.collarColor=animal.ownerId()!=null?animal.collar():null;
            state.tailAngle=animal.sleeping()?0:(float)Math.PI/5;state.headRollAngle=animal.headRoll(partial);state.wetShade=1;
        }
        @Override public Identifier getTextureLocation(DogState state){return Identifier.withDefaultNamespace("textures/entity/wolf/wolf_tame.png");}
        @Override protected void scale(DogState state,PoseStack pose){if(state.isBaby)pose.scale(1f/1.8f,1f/1.8f,1f/1.8f);}
        @Override protected void setupRotations(DogState state,PoseStack pose,float bodyRot,float scale)
        {super.setupRotations(state,pose,bodyRot,scale);if(state.sleeping){pose.translate(.2f,.1f,0);pose.rotateDegrees(Axis.ZP,90);}}
    }
    private static final class Cat extends MobRenderer<PetAnimal,CatState,AdultCatModel>
    {
        private static final Identifier FALLBACK=Identifier.withDefaultNamespace("textures/entity/cat/cat_black.png");
        Cat(EntityRendererProvider.Context context)
        {
            super(context,new AdultCatModel(LayerDefinition.create(AdultFelineModel.createBodyMesh(CubeDeformation.NONE),64,32).bakeRoot()),.4f);
            addLayer(new RenderLayer<CatState,AdultCatModel>(this){
                private final AdultCatModel collar=new AdultCatModel(LayerDefinition.create(AdultFelineModel.createBodyMesh(AdultCatModel.COLLAR_DEFORMATION),64,32).bakeRoot());
                @Override public void submit(PoseStack pose,SubmitNodeCollector collector,int light,CatState state,float y,float x)
                {if(state.collarColor!=null && !state.isInvisible)renderColoredCutoutModel(collar,Identifier.withDefaultNamespace("textures/entity/cat/cat_collar.png"),pose,collector,light,state,net.minecraft.util.CommonColors.TEXTURE_TINT_COLORS.pick(state.collarColor),1);}
            });
        }
        @Override public CatState createRenderState(){return new CatState();}
        @Override public void extractRenderState(PetAnimal animal,CatState state,float partial)
        {
            super.extractRenderState(animal,state,partial);state.sleeping=animal.sleeping();state.isSitting=animal.sitting();state.lieDownAmount=state.sleeping?1:0;state.collarColor=animal.ownerId()!=null?animal.collar():null;
            Identifier id=Identifier.tryParse(animal.variant());
            state.texture=id==null?FALLBACK:animal.level().registryAccess().lookupOrThrow(Registries.CAT_VARIANT)
                .get(ResourceKey.<CatVariant>create(Registries.CAT_VARIANT,id)).map(holder->holder.value().adultAssetInfo().texturePath()).orElse(FALLBACK);
        }
        @Override public Identifier getTextureLocation(CatState state){return state.texture;}
        @Override protected void setupRotations(CatState state,PoseStack pose,float bodyRot,float scale)
        {super.setupRotations(state,pose,bodyRot,scale);if(state.sleeping){pose.translate(.4f,.15f,.15f);pose.rotateDegrees(Axis.ZP,90);}}
        @Override protected void scale(CatState state,PoseStack pose){float scale=.8f*(state.isBaby?1f/1.8f:1f);pose.scale(scale,scale,scale);}
    }
    private PetClient() {}
}
