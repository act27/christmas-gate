package dev.tidegate.mr

import android.app.Activity
import android.util.Log
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.math.Vector3 as V
import com.pico.spatial.core.math.Quat
import com.pico.spatial.tracking.hand.*
import com.pico.spatial.tracking.eye.*
import com.pico.spatial.tracking.hmd.HMDTrackingProvider
import kotlin.math.*

private const val EYE="com.picovr.permission.EYE_TRACKING"
private const val HAND="com.picovr.permission.HAND_TRACKING"
internal val AHEAD=V(0f,0f,-1f)
internal class Grip(val point:V,val q:Quat,val pinch:Pinch,val tip:V,val cup:V,val upness:Float)
internal class Sight(val start:V,val dir:V)
internal class Inputs(val head:V,val forward:V,val sight:Sight?,val grips:Array<Grip?>)

internal class WinterTracking(private val stage:Entity,private val host:Activity,private val hideArms:()->Unit){
    private val gloves=FestiveGloves(stage)
    private val hands=HandTrackingProvider()
    private val eyes=EyeTrackingProvider()
    private val filters=Array(2){HandMotion()}
    private var handOn=false
    private var eyeOn=false
    private var asked=false
    private var lastHand:HandTrackingData?=null
    private var lastEye:EyeTrackingData?=null
    private var gazeAge=1f
    private var checkIn=0f
    private var frames=0
    private var samples=0
    private var withHands=0
    private var since=0L
    private var diagnostic=0f
    private var head:V?=null
    private var forward=AHEAD
    private fun permitted(p:String)=host.checkSelfPermission(p)==0
    fun resume(){
        val missing=listOf(EYE,HAND).filterNot(::permitted)
        if(!asked && missing.isNotEmpty()){
            asked=true
            host.requestPermissions(missing.toTypedArray(),61)
        }
        start()
    }
    private fun start(){
        if(!handOn && permitted(HAND)){
            val status=hands.start()
            handOn=true
            Log.i("Tidegate","hand provider $status")
            hideArms()
        }
        if(!eyeOn && permitted(EYE)){
            Log.i("Tidegate","eye provider ${eyes.start()}")
            eyeOn=true
        }
    }
    fun pause(){
        if(handOn)hands.stop()
        if(eyeOn)eyes.stop()
        handOn=false
        eyeOn=false
        lastHand=null;lastEye=null
        gazeAge=1f;since=0L;frames=0;samples=0;withHands=0
        filters.forEach{it.clear()}
        gloves.update(null,null)
    }
    fun close()=gloves.close()

    fun read(dt:Float,hmd:HMDTrackingProvider,occluded:Boolean):Inputs?{
        if((!eyeOn||!handOn)&&checkIn<=0f){start();checkIn=.6f}
        checkIn-=dt
        val h=hmd.latestData?.hmdPose
        val live=h!=null && h.position.isFinite() && h.rotation.length() in .98f..1.02f && h.position.y>.10f
        val root=stage.convertPositionFrom(V.ZERO,null)
        val turn=stage.convertRotationFrom(Quat.identity(),null)
        if(live){
            head=root+turn.rotateVector(h.position)
            forward=(turn*h.rotation).rotateVector(AHEAD)
        }
        val center=head?:return null
        val e=if(eyeOn)eyes.latestData else null
        gazeAge=if(e!==lastEye)0f else gazeAge+dt
        lastEye=e
        val ray=e?.eyePose?.takeIf {live && gazeAge<.09f && it.rotation.length() in .98f..1.02f }?.let{
            Sight(root+turn.rotateVector(it.position),(turn*it.rotation).rotateVector(AHEAD).normalize())
        }?.takeIf{V.distance(it.start,center)<.25f && V.dot(it.dir,forward)>.52f}
        val data=if(handOn && live && !occluded)hands.latestData else null
        // The SDK publishes an immutable HandTrackingData object per update. Do not
        // count multiple Choreographer reads of that reference as new measurements.
        val fresh=data!==lastHand
        lastHand=data
        fun readHand(i:Int,pose:HandPose?,strength:Float?):Array<V>? {
            val raw=if(fresh && pose!=null && pose.handJoints.size==26)
                Array(26){pose[HandJoint.Index.entries[it]].position} else null
            return filters[i].update(dt,fresh,raw,strength?:-1f)
        }
        val l=readHand(0,data?.left,data?.leftPinch?.pinchValue)
        val r=readHand(1,data?.right,data?.rightPinch?.pinchValue)
        gloves.update(l,r)
        fun grip(i:Int,j:Array<V>?):Grip? {
            if(!filters[i].valid || j==null)return null
            val q=palm(j)?:return null
            val rotation=turn*q
            val up=rotation.rotateVector(V(0f,0f,if(i==1)1f else -1f)).y
            val cup=(j[1]+j[7]+j[12]+j[17]+j[22])*.2f
            return Grip(root+turn.rotateVector((j[10]+j[5])*.5f),rotation,filters[i].pinch,
                root+turn.rotateVector(j[10]),root+turn.rotateVector(cup),up)
        }
        if(BuildConfig.SAMPLE_TIME>=0f){
            val now=System.nanoTime()
            if(since==0L)since=now
            frames++
            if(data!=null && fresh)samples++
            if(r!=null||l!=null)withHands++
            diagnostic-=dt
            if(diagnostic<0f){
                diagnostic=.5f
                val j=r?:l
                Log.i("Unbox","view ${center.xyz()} gaze=${ray?.dir?.xyz()} gap=${if(j==null) -1 else (1000*V.distance(j[5],j[10])).toInt()}mm")
            }
            if(now-since>=2_000_000_000L){
                Log.i("Unbox","intervalMs=${(now-since)/1000000} draws=$frames handPackets=$samples visibleFrames=$withHands")
                since=now;frames=0;samples=0;withHands=0
            }
        }
        return Inputs(center,forward,ray,arrayOf(grip(0,l),grip(1,r)))
    }
}
internal fun V.xyz()="${(x*1000).roundToInt()},${(y*1000).roundToInt()},${(z*1000).roundToInt()}"
