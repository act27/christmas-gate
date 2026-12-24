package dev.tidegate.mr

import android.app.Activity
import kotlinx.coroutines.delay
import android.content.ContextWrapper
import android.app.Application
import com.pico.spatial.ui.platform.LocalStageUpperLimbRenderModelManager
import com.pico.spatial.ui.platform.ability.UpperLimbRenderMode
import android.content.Context
import android.media.MediaPlayer
import android.util.Log
import android.view.Choreographer
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.pico.spatial.core.ecs.*
import com.pico.spatial.core.ecs.resource.*
import com.pico.spatial.core.math.*
import com.pico.spatial.tracking.hmd.HMDTrackingProvider
import com.pico.spatial.ui.foundation.content.SpatialView
import com.pico.spatial.ui.foundation.dsl.*
import com.pico.spatial.ui.platform.stub.SpatialLaunchActivity
import kotlin.math.*

private const val TAG = "Tidegate"
class TideActivity : SpatialLaunchActivity()
class TideApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        launch(::tideApp)
    }
}
private fun tideApp(scope:SpatialAppScope) = with(scope) {
    DefaultStage { TideScene() }
}

private tailrec fun Context.host():Activity = when(this){
    is Activity -> this
    is ContextWrapper -> baseContext.host()
    else -> error("Stage activity missing")
}

@Composable private fun TideScene() {
    val owner = LocalLifecycleOwner.current
    val context = LocalContext.current.host()
    val upper = LocalStageUpperLimbRenderModelManager.current
    val scene = remember(owner,context) { Gate(context){
        val result=upper.setUpperLimbRenderMode(UpperLimbRenderMode.Hidden)
        Log.i(TAG,"glove mode: ${result.javaClass.simpleName}")
    } }
    SpatialView(initial={ content,_ ->
        content.addEntity(scene.stage)
        scene.attach()
    })
    DisposableEffect(owner,scene) {
        val observer = LifecycleEventObserver { _,event ->
            when(event) {
                Lifecycle.Event.ON_RESUME -> scene.resume()
                Lifecycle.Event.ON_PAUSE -> scene.pause()
                else -> Unit
            }
        }
        owner.lifecycle.addObserver(observer)
        onDispose { owner.lifecycle.removeObserver(observer); scene.close() }
    }
}

internal val Entity.pose get() = requireNotNull(components[TransformComponent::class.java])

internal fun rotationY(a:Float)=Quat(0f,sin(a/2),0f,cos(a/2))
internal fun rotationX(a:Float)=Quat(sin(a/2),0f,0f,cos(a/2))
internal fun rotationZ(a:Float)=Quat(0f,0f,sin(a/2),cos(a/2))
internal fun Entity.model(name:String):Entity = Entity.load("asset://$name.glb").also{ addChild(it) }
internal fun Entity.meshNode():Entity? {
    if(components[ModelComponent::class.java]!=null) return this
    return getChildren().firstNotNullOfOrNull { it.meshNode() }
}

private class Gate(private val context:Activity, private val hideArms:()->Unit) : Choreographer.FrameCallback {
    val stage = Entity()
    private val origin = Entity()
    private val village = Entity()
    private val opening = Entity()
    private val hmd = HMDTrackingProvider()
    private val frames = Choreographer.getInstance()
    private val shapes = mutableListOf<BlendShapeControllerComponent>()
    private lateinit var star: Entity
    private lateinit var halo: Entity
    private lateinit var pageant:Pageant
    private lateinit var snowfall:Snowfall
    private lateinit var presents:Parcels
    private lateinit var tracking:WinterTracking
    private var music:MediaPlayer?=null
    private lateinit var workshop: Workshop
    private val releaseHints=ReleaseHints()
    private var finished=false
    private val probe=if(BuildConfig.SAMPLE_TIME>=0f) java.io.File(context.filesDir,"sample") else null
    private var sample=BuildConfig.SAMPLE_TIME
    private var probeCommand=""
    private var probeIn=0f
    private var speed=0f
    private var simulateOcclusion=false
    private lateinit var base:Vector3
    private lateinit var facing:Quat
    private var wide = -1f
    private var live = false
    private var active = false
    private var closed = false
    private var placed = false
    private var reading = false
    private var last = 0L
    private var elapsed = 0f
    private var first = 0L
    private var stableFrom = 0L
    private var previous: Vector3? = null

    suspend fun attach() {
        if (closed || live) return
        origin.enabled = false
        stage.addChild(origin)
        village.components.set(PortalWorldComponent())
        origin.addChild(village)
        delay(16)
        if(closed)return
        village.model("village")
        delay(16)
        if(closed)return
        origin.addChild(opening)
        for(asset in listOf("cut","rim","light")){
            val node = requireNotNull(opening.model(asset).meshNode())
            val model = requireNotNull(node.components[ModelComponent::class.java])
            if(asset=="cut"){
                model.materials[0]=PortalMaterial()
                node.components.set(portalFor(village))
            }
            if(node.components[BlendShapeControllerComponent::class.java]==null)
                node.components.set(BlendShapeControllerComponent())
            val shape=requireNotNull(node.components[BlendShapeControllerComponent::class.java])
            shapes.add(shape)
            Log.i(TAG,"$asset morph = "+shape.getBlendShapeWeights())
        }
        star = origin.model("polaris")
        halo = origin.model("halo")
        // Asset loading must stay on the scene thread. Let Android handle focus
        // and lifecycle events between groups instead of blocking the first frame.
        delay(16)
        if (closed) return
        tracking=WinterTracking(stage,context,hideArms)
        delay(16)
        if(closed)return
        presents=Parcels(stage,origin)
        presents.loadGifts()
        delay(16)
        if (closed) return
        pageant=Pageant(village,presents)
        pageant.loadCast()
        if (closed) return
        snowfall=Snowfall(stage,origin,village)
        delay(16)
        if(closed)return
        workshop=Workshop(stage,presents,context){ context.finishAndRemoveTask() }
        workshop.load()
        if(closed)return
        if(probe==null){
            music=MediaPlayer.create(context,R.raw.noel)?.apply { isLooping=true }
        }
        live = true
        start()
    }
    fun resume() { active=true; start() }
    private fun start() {
        if (!active || !live || closed) return
        tracking.resume()
        workshop.resume()
        if (!reading) {
            Log.i(TAG,"stage pose provider: ${hmd.start()}")
            reading=true
        }
        if(placed){
            if(!finished)pageant.resume()
            music?.start()
        }
        frames.removeFrameCallback(this)
        frames.postFrameCallback(this)
    }
    private fun stopProvider() {
        if (reading) { hmd.stop(); reading=false }
        previous=null
        first=0L
        stableFrom=0L
    }
    fun pause() {
        if(live){tracking.pause();workshop.pause()}
        if(live&&placed)pageant.pause()
        if(music?.isPlaying==true)music?.pause()
        active=false
        frames.removeFrameCallback(this)
        stopProvider()
        last=0L
    }
    fun close() {
        if (closed) return
        pause()
        if (::tracking.isInitialized) tracking.close()
        if (::presents.isInitialized) presents.close()
        if (placed) pageant.close()
        if (::snowfall.isInitialized) snowfall.close()
        if (::workshop.isInitialized) workshop.close()
        music?.release()
        music=null
        closed=true
    }

    private fun place(now:Long) {
        if (first==0L) first=now
        val pose=hmd.latestData?.hmdPose
        val p=pose?.position
        val q=pose?.rotation
        if (p!=null && q!=null && p.isFinite() && q.isFinite() && q.length() in 0.98f..1.02f) {
            val look=q.rotateVector(Vector3(0f,0f,-1f))
            val prev=previous
            if (prev==null || Vector3.distance(prev,p)>0.075f) stableFrom=now
            previous=p
            if (now-first>=350 && now-stableFrom>=140 && abs(p.y)>0.10f &&
                look.x*look.x+look.z*look.z>0.10f) {
                val yaw=rotationY(atan2(-look.x,-look.z))
                put(p+yaw.rotateVector(Vector3(0f,-.13f,-1.65f)),yaw,"tracked")
                return
            }
        } else previous=null
        if (now-first>2400) put(Vector3(0f,1.32f,-1.65f),Quat.identity(),"stage fallback")
    }
    private fun put(point:Vector3, heading:Quat, source:String) {
        // One calibration only. The app never supplies a view matrix or reprojects a texture.
        base=stage.convertPositionFrom(point,null)
        facing=stage.convertRotationFrom(heading,null)
        origin.pose.position=base
        snowfall.baseY=base.y
        origin.pose.quaternion=facing
        if(sample<210f)show(if(probe!=null)sample else 0f)
        placed=true
        origin.enabled=true
        pageant.animate()
        music?.start()
        Log.i(TAG,"placed once ($source), interaction tracking active")
    }
    private fun show(t:Float){
        presents.begin(t)
        pageant.show(t)
        snowfall.show(t)
        val open=ramp(t,4f,7f)*ramp(t,207f,204f)
        val morph=ramp(t,66f,80f)*ramp(t,204f,200f)
        opening.pose.scaleVector=Vector3(max(.001f,open))
        if(morph!=wide){
            shapes.forEach { it.setBlendShapeWeight(0,morph) }
            wide=morph
        }
        val point=Vector3(0f,(.58f+.35f*morph)*open,.075f)
        val size=ramp(t,0f,2f)*ramp(t,209f,207f)*(1f+.046f*sin(3f*t))
        star.pose.position=point
        halo.pose.position=point
        star.pose.scaleVector=Vector3(max(.001f,size))
        halo.pose.scaleVector=Vector3(max(.001f,size))
        star.pose.quaternion=rotationY((1f-open)*t*2f)
    }
    // .probe only. Simulate a different viewpoint for the content; the system room stays fixed.
    private fun sampleView(command:String){
        if(command==probeCommand)return
        val args=command.split(" ").map{it.toFloat()}
        val time=args[0]
        require(time in 0f..210f)
        val pitch=(args.getOrNull(1)?:0f)*.017453293f
        val yaw=(args.getOrNull(2)?:0f)*.017453293f
        val offset=Vector3(args.getOrNull(3)?:0f,0f,args.getOrNull(4)?:0f)
        val eye=Vector3(0f,.13f,1.65f)
        val inv=rotationX(-pitch)*rotationY(-yaw)
        origin.pose.quaternion=facing*inv
        origin.pose.position=base+facing.rotateVector(eye-inv.rotateVector(eye+offset))
        sample=time
        speed=args.getOrNull(5)?:0f
        simulateOcclusion=args.getOrNull(6)==1f
        probeCommand=command
        Log.i(TAG,"sample $command")
    }
    override fun doFrame(frameTimeNanos:Long) {
        if (!active || !live || closed) return
        frames.postFrameCallback(this)
        if (!placed) { place(frameTimeNanos/1000000); return }
        val dt=if(last==0L) 0f else ((frameTimeNanos-last)*1e-9f).coerceIn(0f,0.1f)
        last=frameTimeNanos
        elapsed=(elapsed+dt).coerceAtMost(135f)
        if(probe!=null){
            probeIn-=dt
            if(probeIn<=0f){
                probeIn=.15f
                if(probe.exists())runCatching{sampleView(requireNotNull(probe).readText().trim())}
            }
        }
        // The original music loops independently. Never seek the show when the song wraps.
        val cue=if(probe==null) ShowClock.cue(elapsed) else sample
        if(probe!=null)sample=(sample+dt*speed).coerceIn(0f,210f)
        val input=tracking.read(dt,hmd,probe!=null && simulateOcclusion)
        if(!finished && cue>=210f){
            finished=true
            pageant.pause()
            opening.enabled=false
            star.enabled=false
            halo.enabled=false
            village.enabled=false
            presents.begin(210f)
            workshop.arrive(input,base,facing)
            Log.i(TAG,"workshop ready at $elapsed")
        }
        if(!finished)show(cue) else snowfall.afterShow(dt)
        val powder=snowfall.powder
        val playingInSnow=powder.step(dt,input,presents,workshop)
        val reserved=if(finished)workshop.step(dt,input,powder) else false
        presents.step(dt,input,reserved || playingInSnow)
        val prompt=releaseHints.update(presents.boxHeldFor,workshop.eggHeldFor)
        presents.guide(dt,finished,prompt)
        if(finished)workshop.guide(prompt)
    }
}
