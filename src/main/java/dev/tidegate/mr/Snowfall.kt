package dev.tidegate.mr

import android.util.Log
import com.pico.spatial.core.ecs.*
import com.pico.spatial.core.ecs.resource.*
import com.pico.spatial.core.math.Vector3 as V
import java.nio.ByteOrder
import kotlin.math.sin

/** Transparent flakes test opaque geometry but never occlude the next
 * flake with the depth of an empty atlas corner. */
internal fun Entity.snowMaterial():ModelComponent {
    val model=requireNotNull(meshNode()?.components?.get(ModelComponent::class.java))
    when(val material=model.materials[0]){
        is UnlitMaterial -> {
            material.setBlendingMode(BlendingMode.TRANSPARENT)
            material.setDepthTest(true)
            material.setDepthWrite(false)
            material.setCullingMode(MaterialCullingMode.NONE)
            if(BuildConfig.SAMPLE_TIME>=0f)Log.i("Snow","unlit depthWrite=${material.getDepthWrite()} depthTest=${material.getDepthTest()}")
        }
        is PhysicallyBasedMaterial -> {
            material.setBlendingMode(BlendingMode.TRANSPARENT)
            material.setDepthTest(true)
            material.setDepthWrite(false)
            material.setCullingMode(MaterialCullingMode.NONE)
        }
        else -> Log.w("Tidegate","unexpected snow material ${material.javaClass.simpleName}")
    }
    return model
}

internal class Snowfall(private val stage:Entity,room:Entity,village:Entity) {
    // Outside the window solid terrain clips the snow. Only the real room
    // needs per-particle settling on the user's calibrated floor.
    private class Village(parent:Entity,fast:Boolean){
        private val tiles=List(3){i->
            parent.model("villageFlakes").apply{
                enabled=false
                snowMaterial()
                if((i+if(fast)1 else 0)%2==1)pose.quaternion=rotationY(.035f)
            }
        }
        private val speed=if(fast)1.04f else .74f
        private val phase=if(fast)2.8f else 0f
        fun update(t:Float){
            val x=.155f*sin(.87f*t+phase)+.058f*sin(2.3f*t+phase)
            val z=.083f*sin(.9f*t+phase)
            val travel=t*speed+if(phase>0)0f else .65f
            for(i in tiles.indices){
                val node=tiles[i]
                val distance=(travel+18f-i*6f)%18f
                val visible=t>=0f && travel-distance>=-.01f && distance<12f
                if(visible)node.pose.position=V(x,5.9f-distance,z)
                if(node.selfEnabled!=visible)node.enabled=visible
            }
        }
    }
    private val layers=listOf(Village(village,false),Village(village,true))
    val powder=PowderSurface(room)
    private val node=room.model("roomFlakes").apply{enabled=false}
    private val flakes=RoomSnow()
    private val writer=RawMeshBufferWriter{bytes->
        bytes.order(ByteOrder.nativeOrder()).asFloatBuffer().put(flakes.vertices)
        true
    }
    private val mesh:MeshResource
    init {
        val count=flakes.count*6
        val desc=RawMeshDescriptorBuilder().use{b->
            b.streamLayout(RawMeshStreamLayout(0,0,RoomSnow.STRIDE*4))
                .streamAttribute(RawMeshStreamAttribute(MeshVertexAttribute.POSITION,MeshVertexAttributeType.FLOAT3,false,0,0))
                .streamAttribute(RawMeshStreamAttribute(MeshVertexAttribute.COLOR,MeshVertexAttributeType.FLOAT4,false,12,0))
                .streamAttribute(RawMeshStreamAttribute(MeshVertexAttribute.UV0,MeshVertexAttributeType.FLOAT2,false,28,0))
                .vertexCount(flakes.count*4).indexCount(count).indexType(MeshIndexSizeType.UNSIGNED_SHORT)
                .isDynamic(true).boundingBox(BoundingBox(V(0f,0f,1.65f),V(5f,5f,5f)))
                .addSubMesh(0,count,0,"snow",PrimitiveType.TRIANGLES).build()
        }
        mesh=desc.use { RawMesh.create(it).use{raw->
            check(raw.populateVertexBuffer(0,writer))
            check(raw.populateIndicesBuffer { bytes->
                val ids=bytes.order(ByteOrder.nativeOrder()).asShortBuffer()
                repeat(flakes.count){
                    val i=it*4
                    ids.put(i.toShort()).put((i+1).toShort()).put((i+2).toShort())
                    ids.put(i.toShort()).put((i+2).toShort()).put((i+3).toShort())
                }
                true
            })
            MeshResource.createWithRawMesh(raw,"Room snow")
        } }
        node.snowMaterial().mesh=mesh
    }
    var baseY=0f
    private var active=false
    private var clock=52.0
    private fun roomSnow(seconds:Double){
        // The Spatial Stage origin is the floor set during boundary setup.
        // Convert on every frame so a runtime recenter is reflected here too.
        val floor=stage.convertPositionFrom(V.ZERO,null).y-baseY
        if(!floor.isFinite() || floor>=RoomSnow.ABOVE)return
        powder.deposit(seconds,floor)
        flakes.update(seconds,floor,powder.pack)
        if(mesh.updateRawMeshVertexBuffer(0,writer) && !active){
            node.enabled=true;active=true
            Log.i("Tidegate","room snow active at tracked floor")
        }
    }
    fun show(time:Float){
        if(time<158f && !active)return
        for(layer in layers)layer.update(time-158f)
        if(time>=158f)roomSnow((time-158f).toDouble())
        else {node.enabled=false;powder.hide();active=false}
    }
    fun afterShow(dt:Float){
        clock+=dt
        roomSnow(clock)
    }
    fun close(){powder.close();node.removeFromParent();mesh.close()}
}
