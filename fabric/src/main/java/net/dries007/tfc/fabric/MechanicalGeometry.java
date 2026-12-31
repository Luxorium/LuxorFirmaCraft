/* Licensed under the EUPL, Version 1.2. Cuboid vertices and UVs adapted from TFC RenderHelpers. */
package net.dries007.tfc.fabric;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
final class MechanicalGeometry {
 static void cuboid(PoseStack.Pose pose, VertexConsumer buffer, int light, float x, float y, float z, float X, float Y, float Z, boolean shade) {
  quads(pose,buffer,light,getXVertices(x,y,z,X,Y,Z), Z-z,Y-y,1,0,0,shade);
  quads(pose,buffer,light,getYVertices(x,y,z,X,Y,Z), Z-z,X-x,0,1,0,shade);
  quads(pose,buffer,light,getZVertices(x,y,z,X,Y,Z), X-x,Y-y,0,0,1,shade);
 }
 static void vertex(PoseStack.Pose pose,VertexConsumer b,int light,float x,float y,float z,float u,float v,float nx,float ny,float nz,float shade) {
  b.addVertex(pose,x,y,z).setColor(shade,shade,shade,1f).setUv(u,v).setOverlay(net.minecraft.client.renderer.texture.OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose,nx,ny,nz);
 }
 static void quads(PoseStack.Pose pose,VertexConsumer b,int light,float[][] vertices,float us,float vs,float nx,float ny,float nz,boolean shade) {
  for (float[] v:vertices) { float a=shade?(ny*v[5]<0?.5f:ny*v[5]>0?1f:nx!=0?.6f:.8f):1f; vertex(pose,b,light,v[0],v[1],v[2],v[3]*us,v[4]*vs,v[5]*nx,v[5]*ny,v[5]*nz,a); }
 }
    public static float[][] getXVertices(float minX, float minY, float minZ, float maxX, float maxY, float maxZ)
    {
        return new float[][] {
            {minX, minY, minZ, 0, 1, 1}, // +X
            {minX, minY, maxZ, 1, 1, 1},
            {minX, maxY, maxZ, 1, 0, 1},
            {minX, maxY, minZ, 0, 0, 1},

            {maxX, minY, maxZ, 1, 0, -1}, // -X
            {maxX, minY, minZ, 0, 0, -1},
            {maxX, maxY, minZ, 0, 1, -1},
            {maxX, maxY, maxZ, 1, 1, -1}
        };
    }
    public static float[][] getYVertices(float minX, float minY, float minZ, float maxX, float maxY, float maxZ)
    {
        return new float[][] {
            {minX, maxY, minZ, 0, 1, 1}, // +Y
            {minX, maxY, maxZ, 1, 1, 1},
            {maxX, maxY, maxZ, 1, 0, 1},
            {maxX, maxY, minZ, 0, 0, 1},

            {minX, minY, maxZ, 1, 0, -1}, // -Y
            {minX, minY, minZ, 0, 0, -1},
            {maxX, minY, minZ, 0, 1, -1},
            {maxX, minY, maxZ, 1, 1, -1}
        };
    }
    public static float[][] getZVertices(float minX, float minY, float minZ, float maxX, float maxY, float maxZ)
    {
        return new float[][] {
            {maxX, minY, minZ, 0, 1, 1}, // +Z
            {minX, minY, minZ, 1, 1, 1},
            {minX, maxY, minZ, 1, 0, 1},
            {maxX, maxY, minZ, 0, 0, 1},

            {minX, minY, maxZ, 1, 0, -1}, // -Z
            {maxX, minY, maxZ, 0, 0, -1},
            {maxX, maxY, maxZ, 0, 1, -1},
            {minX, maxY, maxZ, 1, 1, -1}
        };
    }
}
