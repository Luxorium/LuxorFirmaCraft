"""Adapt the upstream bison geometry and walk/run keyframes to render states."""
from pathlib import Path
import sys


def generate(source, output):
    original = (Path(source) / 'net/dries007/tfc/client/model/entity/BisonModel.java').read_text()
    start = original.index('    public static LayerDefinition createBodyLayer()')
    end = original.index('    private final ModelPart bison;', start)
    geometry_and_animations = original[start:end]
    path = Path(output) / 'net/dries007/tfc/fabric/BisonModel.java'
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(original[:original.index('package ')] + '''package net.dries007.tfc.fabric;

import net.minecraft.client.animation.AnimationChannel;
import net.minecraft.client.animation.AnimationDefinition;
import net.minecraft.client.animation.Keyframe;
import net.minecraft.client.animation.KeyframeAnimation;
import net.minecraft.client.animation.KeyframeAnimations;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeDeformation;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.geom.builders.PartDefinition;

final class BisonModel extends EntityModel<BisonClient.State>
{
''' + geometry_and_animations + '''
    private final ModelPart head;
    private final KeyframeAnimation walk, run;

    BisonModel(ModelPart root)
    {
        super(root);
        head = root.getChild("whole_body").getChild("body").getChild("head");
        walk = BISON_WALK.bake(root);
        run = BISON_RUN.bake(root);
    }

    @Override
    public void setupAnim(BisonClient.State state)
    {
        super.setupAnim(state);
        (state.running ? run : walk).applyWalk(state.walkAnimationPos, state.walkAnimationSpeed, 1f, state.running ? 2.5f : 5f);
        if (state.telegraph > 0) head.xRot = -state.telegraph * ((float) Math.PI / 180f);
        else
        {
            head.xRot = state.xRot * ((float) Math.PI / 180f);
            head.yRot = state.yRot * ((float) Math.PI / 180f);
        }
    }
}
''')


if __name__ == '__main__':
    generate(*sys.argv[1:])
