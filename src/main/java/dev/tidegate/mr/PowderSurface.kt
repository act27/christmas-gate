package dev.tidegate.mr

import android.util.Log
import com.pico.spatial.core.ecs.*
import com.pico.spatial.core.ecs.resource.*
import com.pico.spatial.core.math.Vector3 as V
import dev.tidegate.mr.Snowpack.Companion.N
import dev.tidegate.mr.Snowpack.Companion.axis
import java.nio.ByteOrder
import kotlin.math.*

/** Floor in local space underneath the viewer when the snow starts.
 * Keep one reusable mesh. Do not submit unchanged heights every frame. */
internal class PowderSurface(private val room:Entity) {
    val pack=Snowpack()
    private val node=room.model("powder").apply{enabled=false}
    private val balls=List(2){room.model("handful").apply{enabled=false}}
    private val vertices=FloatArray(N*N*7)
    private val writer=RawMeshBufferWriter {bytes->
        bytes.order(ByteOrder.nativeOrder()).asFloatBuffer().put(vertices)
        true
    }
    private val mesh:MeshResource
    private var untilDraw=0f
    private var base=Float.NaN
    private var active=false
    private var report=0f
    init {
        val size=(N-1)*(N-1)*6
        val desc=RawMeshDescriptorBuilder().use{b->
            b.streamLayout(RawMeshStreamLayout(0,0,28))
                .streamAttribute(RawMeshStreamAttribute(MeshVertexAttribute.POSITION,MeshVertexAttributeType.FLOAT3,false,0,0))
                .streamAttribute(RawMeshStreamAttribute(MeshVertexAttribute.COLOR,MeshVertexAttributeType.FLOAT4,false,12,0))
                .vertexCount(N*N).indexCount(size).indexType(MeshIndexSizeType.UNSIGNED_SHORT)
                .isDynamic(true).boundingBox(BoundingBox(V(0f,.07f,0f),V(5.4f,.18f,5.4f)))
                .addSubMesh(0,size,0,"drifts",PrimitiveType.TRIANGLES).build()
        }
        for(i in pack.h.indices){
            vertices[i*7]=axis[i%N]
            vertices[i*7+2]=axis[i/N]
        }
        mesh=desc.use { RawMesh.create(it).use{raw->
            check(raw.populateVertexBuffer(0,writer))
            check(raw.populateIndicesBuffer{bytes->
                val ids=bytes.order(ByteOrder.nativeOrder()).asShortBuffer()
                for(z in 0 until N-1)for(x in 0 until N-1){
                    val i=z*N+x
                    ids.put(i.toShort()).put((i+N).toShort()).put((i+1).toShort())
                    ids.put((i+1).toShort()).put((i+N).toShort()).put((i+N+1).toShort())
                }
                true
            })
            MeshResource.createWithRawMesh(raw,"Settled snow")
        } }
        node.snowMaterial().mesh=mesh
    }
    fun deposit(seconds:Double,floor:Float){
        if(floor!=base){base=floor;node.pose.position=V(0f,floor,1.65f)}
        val age=seconds.toFloat()-(RoomSnow.ABOVE-floor)/1.1f
        if(age<=0f)return
        active=true
        pack.snowfall(age)
    }
    fun hide(){
        active=false
        node.enabled=false
        for(ball in balls)ball.enabled=false
    }
    private fun draw(){
        val h=pack.h
        for(i in h.indices){
            val a=h[if(i%N==0)i else i-1]
            val b=h[if(i%N==N-1)i else i+1]
            val c=h[if(i<N)i else i-N]
            val d=h[if(i>=h.size-N)i else i+N]
            val sx=(a-b)/(.048f)
            val sz=(c-d)/(.048f)
            val shadow=((a+b+c+d)*.25f-h[i]).coerceIn(0f,.018f)*11f
            val light=(.82f-.62f*sx+.31f*sz)/sqrt(1+sx*sx+sz*sz)
            val glint=if(pack.grain[i]>.966f).30f else .105f*pack.grain[i]
            val f=(light+glint-shadow).coerceIn(.05f,1f)
            val k=i*7
            vertices[k+1]=h[i]+.0005f
            vertices[k+3]=.12f+.88f*f
            vertices[k+4]=.32f+.68f*f
            vertices[k+5]=.71f+.29f*f
            vertices[k+6]=pack.border[i]*(.52f*ramp(h[i],.0003f,.011f)+.34f*ramp(h[i],.008f,.035f))
        }
        if(mesh.updateRawMeshVertexBuffer(0,writer)){
            pack.dirty=false
            if(!node.selfEnabled)node.enabled=true
        }
    }
    fun step(dt:Float,input:Inputs?,gifts:Parcels,workshop:Workshop):Boolean {
        if(!active)return false
        val inv=room.pose.quaternion.conjugate()
        val center=room.pose.position
        report-=dt
        var captured=false
        for(i in balls.indices){
            val grip=input?.grips?.get(i)
            val s=pack.scoops[i]
            if(grip==null || gifts.busy(i) || workshop.busy(i)){
                pack.missing(i,dt)
            }else{
                val palm=grip.upness>if(s.palm && s.mass>0f).16f else .50f
                val point=when{
                    s.palm && s.mass>0f && palm->grip.cup
                    grip.pinch.held->grip.point
                    palm->grip.cup
                    else->grip.tip
                }
                val p=inv.rotateVector(point-center)
                pack.hand(i,dt,p.x,p.y-base,p.z-1.65f,grip.pinch.held,grip.pinch.pressed,palm)
            }
            if(s.occupied)captured=true
        }
        pack.advance(dt)
        for(i in balls.indices){
            val ball=balls[i]
            val s=pack.scoops[i]
            if(s.mass>0f){
                val r=s.radius
                ball.pose.position=V(s.x,base+s.y+(if(s.palm && !s.falling)r*.62f+.012f else 0f),s.z+1.65f)
                ball.pose.scaleVector=V(r)
                ball.pose.quaternion=rotationY(s.x*3f+s.z*2f)
                if(!ball.selfEnabled)ball.enabled=true
            }else if(ball.selfEnabled)ball.enabled=false
        }
        untilDraw-=dt
        if(pack.dirty && untilDraw<=0f){
            draw()
            untilDraw=.032f
        }
        if(BuildConfig.SAMPLE_TIME>=0f && report<=0f){
            val s=pack.scoops[1]
            Log.i("Powder","center=${pack.height(0f,0f)} max=${pack.h.max()} right=${s.mass} palm=${s.palm} fall=${s.falling} contact=${s.contact}")
            report=.25f
        }
        return captured
    }
    fun occupied(i:Int)=active && pack.scoops[i].occupied
    fun close(){
        node.removeFromParent()
        mesh.close()
    }
}
