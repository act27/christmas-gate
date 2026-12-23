package dev.tidegate.mr

import dev.tidegate.mr.Sand.Companion.LIMIT
import dev.tidegate.mr.Sand.Companion.DZ
import dev.tidegate.mr.Sand.Companion.DX
import dev.tidegate.mr.Sand.Companion.Z
import dev.tidegate.mr.Sand.Companion.X
import dev.tidegate.mr.Sand.Companion.NZ
import dev.tidegate.mr.Sand.Companion.NX
import android.util.Log
import com.pico.spatial.core.ecs.*
import com.pico.spatial.core.ecs.resource.*
import com.pico.spatial.core.math.Vector3 as V
import java.nio.ByteOrder
import kotlin.math.*

/** The loaded bed supplies the unlit vertex-colour material and a fallback
 * surface. Keep one dynamic buffer for the tray, even with both hands active. */
internal class SandMesh(node: Entity, private val sand:Sand) {
    private val grains=LIMIT+2*45
    private val count=(NX-1)*(NZ-1)*6+grains*24
    private val vertices=FloatArray((NX*NZ+grains*6)*7)
    private var mesh:MeshResource?=null
    private val writer=RawMeshBufferWriter { bytes ->
        bytes.order(ByteOrder.nativeOrder()).asFloatBuffer().put(vertices)
        true
    }
    private fun fill(){
        val h=sand.h
        for(i in h.indices){
            val x=i%NX
            val z=i/NX
            val a=(h[if(x>0)i-1 else i]-h[if(x<NX-1)i+1 else i])/(2*DX)
            val b=(h[if(z>0)i-NX else i]-h[if(z<NZ-1)i+NX else i])/(2*DZ)
            val light=(.80f-.55f*a+.40f*b)/sqrt(1+a*a+b*b)
            val f=sand.grit[i]*(1+(h[i]-.076f)*10).coerceIn(.49f,1.2f)*(.23f+max(0f,light))
            point(i,x*DX-X,h[i],z*DZ-Z,f)
        }
        var n=0
        for(i in 0 until sand.count){
            val p=sand.air[i]
            val r=.0013f+i%4*.00035f
            grain(n++,p.x,p.y,p.z,r,r*(1+abs(p.vy)*.52f))
        }
        for(hand in sand.hands)if(hand.load>0f){
            val r=min(.026f,cbrt(hand.load*DX*DZ)*.72f)
            grain(n++,hand.x,hand.y,hand.z,r,r*.82f)
            repeat(44){i->
                val y=(i-21.5f)/22f
                val w=r*sqrt(1-y*y)*(.90f+.18f*y)
                grain(n++,hand.x+w*cos(i*2.4f),hand.y+r*.63f*y,hand.z+w*sin(i*2.4f),r*.26f,r*.19f)
            }
        }
        vertices.fill(0f,(NX*NZ+n*6)*7)
    }
    private fun grain(index:Int,x:Float,y:Float,z:Float,r:Float,v:Float){
        val i=NX*NZ+index*6
        val f=.82f+index%5*.085f
        point(i,x-r,y,z,f*.92f);point(i+1,x,y,z-r,f*.74f)
        point(i+2,x+r,y,z,f);point(i+3,x,y,z+r,f)
        point(i+4,x,y+v,z,f*1.27f);point(i+5,x,y-v,z,f*.60f)
    }
    private fun point(i:Int,x:Float,y:Float,z:Float,f:Float){
        val k=i*7
        vertices[k]=x;vertices[k+1]=y;vertices[k+2]=z
        vertices[k+3]=min(1f,1.02f*f);vertices[k+4]=.644f*f;vertices[k+5]=.264f*f;vertices[k+6]=1f
    }
    private fun build():MeshResource {
        fill()
        val desc=RawMeshDescriptorBuilder().use { b ->
            b.streamLayout(RawMeshStreamLayout(0,0,28))
                .streamAttribute(RawMeshStreamAttribute(MeshVertexAttribute.POSITION,MeshVertexAttributeType.FLOAT3,false,0,0))
                .streamAttribute(RawMeshStreamAttribute(MeshVertexAttribute.COLOR,MeshVertexAttributeType.FLOAT4,false,12,0))
                .vertexCount(vertices.size/7).indexCount(count).indexType(MeshIndexSizeType.UNSIGNED_SHORT)
                .isDynamic(true).boundingBox(BoundingBox(V(0f,.27f,0f),V(.23f,.31f,.16f)))
                .addSubMesh(0,count,0,"grains",PrimitiveType.TRIANGLES).build()
        }
        return desc.use { RawMesh.create(it).use { raw ->
            check(raw.populateVertexBuffer(0,writer))
            check(raw.populateIndicesBuffer { bytes ->
                val ids=bytes.order(ByteOrder.nativeOrder()).asShortBuffer()
                for(z in 0 until NZ-1) for(x in 0 until NX-1){
                    val i=z*NX+x
                    ids.put(i.toShort()).put((i+NX).toShort()).put((i+1).toShort())
                    ids.put((i+1).toShort()).put((i+NX).toShort()).put((i+NX+1).toShort())
                }
                repeat(grains){g->
                    val i=NX*NZ+g*6
                    repeat(4){j->
                        val a=(i+j).toShort();val b=(i+(j+1)%4).toShort()
                        ids.put(b).put(a).put((i+4).toShort())
                        ids.put(a).put(b).put((i+5).toShort())
                    }
                }
                true
            })
            MeshResource.createWithRawMesh(raw,"Snowbell sand")
        } }
    }
    init {
        try {
            val model=requireNotNull(node.meshNode()?.components?.get(ModelComponent::class.java))
            val resource=build()
            model.mesh=resource
            mesh=resource
            Log.i("Tidegate","sand dynamic="+resource.isDynamic())
        }catch(e:Exception){Log.w("Tidegate","sand surface unavailable",e)}
    }
    fun refresh(){
        sand.changed=false
        val current=mesh?:return
        fill()
        if(!current.updateRawMeshVertexBuffer(0,writer))Log.w("Tidegate","sand buffer rejected")
    }
    fun close(){mesh?.close()}
}
