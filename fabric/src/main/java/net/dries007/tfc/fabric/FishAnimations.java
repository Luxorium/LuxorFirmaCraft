/* Licensed under the EUPL, Version 1.2. https://joinup.ec.europa.eu/collection/eupl/eupl-text-eupl-12 */
package net.dries007.tfc.fabric;
import java.util.LinkedHashMap;
import net.minecraft.client.animation.AnimationDefinition;
import net.minecraft.client.animation.KeyframeAnimation;
import net.minecraft.client.model.geom.ModelPart;
/** Older animation data may name absent optional bones; 26.4 requires filtering them before baking. */
final class FishAnimations
{
    static KeyframeAnimation bake(AnimationDefinition source,ModelPart root)
    {
        var lookup=root.createPartLookup();
        var channels=new LinkedHashMap<String,java.util.List<net.minecraft.client.animation.AnimationChannel>>();
        source.boneAnimations().forEach((name,value)->{if(lookup.apply(name)!=null) channels.put(name,value);});
        return new AnimationDefinition(source.lengthInSeconds(),source.looping(),channels).bake(root);
    }
    private FishAnimations(){}
}
