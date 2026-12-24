package dev.tidegate.mr

import android.util.Log
import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.math.Quat
import com.pico.spatial.core.math.Vector3 as V
import kotlinx.coroutines.delay
import kotlin.math.*

internal const val TABLE_WIDTH=1.60f
private const val WIDEN=TABLE_WIDTH/1.16f

/** One world-locked Snowbell table. Local coordinates are metres from the tabletop. */
internal class Workshop(stage:Entity,private val gifts:Parcels,context:Context,private val exit:()->Unit){
    private enum class Hit { CRANK, EGG, STAR, HEART, MOON, AGAIN, LEAVE, STAY, CONFIRM }
    private val root=Entity().apply { enabled=false;stage.addChild(this) }
    private val tray=V(.272f,0f,.085f)
    private val sand=Sand()
    private val touching=BooleanArray(2)
    private var diagnostic=0f
    private lateinit var surface:SandMesh
    private lateinit var posts:Entity
    private lateinit var crank:Entity
    private lateinit var knob:Entity
    private lateinit var hatch:Entity
    private lateinit var egg:Entity
    private lateinit var top:Entity
    private lateinit var spray:Entity
    private lateinit var halo:Entity
    private lateinit var pins:List<Entity>
    private lateinit var signs:List<Entity>
    private lateinit var choices:List<Entity>
    private val hopper=Hopper()
    private lateinit var balls:List<Entity>
    private val effects=SoundPool.Builder().setMaxStreams(3).setAudioAttributes(
        AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_GAME)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()
    ).build()
    private val ratchet=effects.load(context,R.raw.ratchet,1)
    private val pop=effects.load(context,R.raw.capsule_pop,1)
    private fun sound(id:Int){
        val stream=effects.play(id,1f,1f,1,0,1f)
        trace("sound ${if(id==ratchet)"crank" else "pop"} stream=$stream")
    }
    private val hub=V(-.178f,.16f,.036f)
    private val machine=V(-.296f,0f,-.114f)
    private val outlet=V(-.296f,.082f,.021f)
    private val landing=V(-.09f,.046f,.155f)
    private val tree=V(.013f,0f,-.162f)
    private val crown=tree+V(0f,.39f,0f)
    private val buried=mutableListOf(V(.15f,.082f,.13f),V(.28f,.082f,.025f),V(.397f,.082f,.136f))
    private val hooks=listOf(V(-.05f,.159f,-.072f),V(.082f,.128f,-.068f),V(.014f,.235f,-.073f))
    private val buttons=listOf(V(.342f,.614f,-.205f),V(-.12f,.614f,-.205f),V(.12f,.614f,-.205f))
    private val charms=listOf(Hit.STAR,Hit.HEART,Hit.MOON)
    private val hung=BooleanArray(3)
    private var origin=V.ZERO
    private var yaw=Quat.identity()
    private var inv=Quat.identity()
    private var age=0f
    private var delivery=-1f
    private var machineSet=false
    private var focus:Hit?=null
    private var dwell=0f
    private var owner=-1
    private var held:Hit?=null
    private var lost=0f
    private var heldAge=0f
    private var pick=V.ZERO
    private var spraying=-1
    private var sprayAge=0f
    private var flying=-1
    private var flight=0f
    private var start=V.ZERO
    private var confirmTime=0f
    private var hint=-1
    private var ended=false
    private val complete get()=hung.all{it}
    private fun model(id:String,p:V=V.ZERO)=root.model(id).apply{pose.position=p}
    private fun trace(s:String){if(BuildConfig.SAMPLE_TIME>=0f)Log.i("Workshop",s)}

    suspend fun load(){
        model("bench").pose.scaleVector=V(WIDEN,1f,1f)
        model("runner").pose.scaleVector=V(WIDEN,1f,1f)
        posts=model("posts",V(0f,-.05f,0f))
        model("dispenser",machine); model("globe",machine)
        delay(16)
        balls=hopper.balls.indices.map { i ->
            if(i==7)delay(16)
            model("hopper${(i+if(i<7)0 else 3)%7}")
        }
        drawBalls()
        crank=model("crank",hub)
        knob=model("mint")
        hatch=model("shutter",outlet)
        egg=model("capsule").apply{enabled=false}
        delay(16)
        model("fir",tree)
        top=model("treetop",crown).apply{enabled=false}
        model("sandBox",tray)
        surface=SandMesh(model("sandBed",tray),sand)
        pins=List(3){ model("charm$it",buried[it]).apply{pose.quaternion=rotationX(-.71f)} }
        halo=model("aura").apply{enabled=false}
        spray=model("sandSpray").apply{enabled=false}
        delay(16)
        choices=listOf("leave","stay","confirm").mapIndexed{i,id->model(id,buttons[i]).apply{enabled=i==0}}
        signs=listOf("playHint","eggHint","treeHint","againHint","releaseEgg","openHint").map{
            model(it,V(-.055f,.614f,-.205f)).apply{enabled=false}
        }
    }
    fun arrive(input:Inputs?,base:V,facing:Quat){
        val dir=input?.forward
        yaw=if(dir!=null && hypot(dir.x,dir.z)>.3f)rotationY(atan2(-dir.x,-dir.z)) else facing
        inv=yaw.conjugate()
        val head=input?.head?:base+facing.rotateVector(V(0f,.13f,1.65f))
        val y=max(gifts.floor+.32f,head.y-.358f)
        origin=V(head.x,y,head.z)+yaw.rotateVector(V(0f,0f,-.746f))
        root.pose.quaternion=yaw
        posts.pose.scaleVector=V(WIDEN,y-gifts.floor-.05f,1f)
        root.pose.position=origin
        root.enabled=true
        trace("placed ${origin.xyz()} floor=${gifts.floor}")
    }
    private fun local(p:V)=inv.rotateVector(p-origin)
    private fun item(id:Hit)=if(id==Hit.EGG)egg else pins[charms.indexOf(id)]
    private fun target(id:Hit):V=when(id){
        Hit.CRANK->knob.pose.position
        Hit.EGG->landing
        Hit.AGAIN->crown
        Hit.LEAVE,Hit.STAY,Hit.CONFIRM->buttons[id.ordinal-Hit.LEAVE.ordinal]
        else->buried[charms.indexOf(id)]
    }
    private fun choose(input:Inputs):Hit?{
        val ray=input.sight?:return null
        val p=local(ray.start)
        val d=inv.rotateVector(ray.dir)
        if(d.z<-.1f){
            val t=(buttons[0].z-p.z)/d.z
            val hit=p+d*t
            for(i in choices.indices)if(choices[i].selfEnabled && t>0f &&
                abs(hit.x-buttons[i].x)<(if(i==0).083f else .108f) && abs(hit.y-buttons[i].y)<.044f)
                return Hit.entries[Hit.LEAVE.ordinal+i]
        }
        if(confirmTime>0f)return null
        var score=1f
        var result:Hit?=null
        fun tryTarget(id:Hit,r:Float){
            val delta=target(id)-p
            val z=V.dot(delta,d)
            if(z<.1f || z>1.9f)return
            val e=(delta-d*z).length()/(r+if(focus==id).012f else 0f)
            if(e<score){score=e;result=id}
        }
        if(delivery<0f)tryTarget(Hit.CRANK,.078f)
        if(delivery>=.94f)tryTarget(Hit.EGG,.067f)
        for(i in charms.indices)if(!hung[i] && flying<0)tryTarget(charms[i],.063f)
        if(complete)tryTarget(Hit.AGAIN,.067f)
        return result
    }
    private fun confirm(on:Boolean){
        confirmTime=if(on)7f else 0f
        choices.forEachIndexed{i,o->o.enabled=if(on)i!=0 else i==0}
        focus=null;dwell=0f
    }
    private fun press(hit:Hit,i:Int){
        trace("press $hit")
        when(hit){
            Hit.LEAVE->confirm(true)
            Hit.STAY->confirm(false)
            Hit.CONFIRM->{ ended=true;exit() }
            Hit.AGAIN->{
                hung.fill(false)
                pins.forEachIndexed{j,o->o.pose.position=buried[j];o.pose.quaternion=rotationX(-.71f)}
                top.enabled=false
            }
            Hit.CRANK->{ delivery=0f; sound(ratchet) }
            else->{
                held=hit;owner=i;lost=0f;heldAge=0f
                pick=target(hit)
                if(hit!=Hit.EGG){spraying=charms.indexOf(hit);sprayAge=0f}
            }
        }
        focus=null;dwell=0f
    }
    private fun grip(dt:Float,input:Inputs?,hit:Hit){
        val hand=input?.grips?.get(owner)
        val obj=item(hit)
        if(hand!=null && hand.pinch.released){
            trace("release $hit")
            if(hit==Hit.EGG){
                gifts.openCapsule(origin+yaw.rotateVector(obj.pose.position),input)
                egg.enabled=false;delivery=-1f
            }else{
                flying=charms.indexOf(hit);flight=0f;start=obj.pose.position
            }
        }else if(hand!=null && (hand.pinch.held || hand.pinch.resumeHold())){
            heldAge+=dt;lost=0f
            obj.pose.position=V.lerp(pick,local(hand.point)+V(0f,-.025f,-.025f),ramp(heldAge,0f,.17f))
            obj.pose.quaternion=rotationY(.32f*sin(heldAge*4f))
            return
        }else{
            lost+=dt
            if(lost<=.23f)return
            // Lost tracking never dispenses a prize, hangs a charm or confirms exit.
            obj.pose.position=pick
            obj.pose.quaternion=rotationX(if(hit==Hit.EGG)0f else -.71f)
            trace("cancel $hit")
        }
        owner=-1;held=null
    }
    private fun drawBalls(){
        for(i in balls.indices){
            val b=hopper.balls[i]
            balls[i].pose.position=machine+V(b.x*.001f,.323f+b.y*.001f,b.z*.001f)
            balls[i].pose.quaternion=rotationZ(b.roll)*rotationX(b.pitch)*rotationY(.36f*cos(i.toFloat()))
        }
    }
    private fun animate(dt:Float){
        val before=delivery
        var impulse=0f
        if(!machineSet || delivery in 0f..<1f){
            machineSet=true
            if(delivery>=0)delivery+=dt
            val pull=ramp(delivery,0f,.36f)*ramp(delivery,.71f,.37f)
            if(before>=0f){
                if(before==0f)impulse=.74f
                if(before<.14f && delivery>=.14f)impulse+=.39f
                if(before<=.28f && delivery>.28f){sound(pop);impulse+=.64f}
            }
            val angle=.22f+1.88f*pull
            crank.pose.quaternion=rotationX(angle)
            knob.pose.position=hub+V(0f,.128f*cos(angle),.128f*sin(angle))
            knob.pose.quaternion=rotationZ(-.72f*pull)
            val open=ramp(delivery,.09f,.29f)*ramp(delivery,.91f,.57f)
            hatch.pose.scaleVector=V(max(.001f,1f-open))
            hatch.pose.quaternion=rotationZ(open*2.2f)
            if(delivery>.28f && held!=Hit.EGG){
                val u=ramp(delivery,.28f,.94f)
                egg.pose.position=V.lerp(outlet,landing,u)+V(0f,.092f*sin(u*3.14f),.052f*sin(u*3.14f))
                egg.pose.quaternion=rotationX(u*6.28f)
                egg.enabled=true
            }
        }
        if(hopper.advance(dt,impulse)){
            drawBalls()
            if(BuildConfig.SAMPLE_TIME>=0f && (impulse>0f || hopper.resting))
                trace("hopper impulse=$impulse resting=${hopper.resting} y=${hopper.balls[0].y}")
        }
        if(spraying>=0){
            sprayAge+=dt
            val u=ramp(sprayAge,0f,.52f)
            spray.pose.position=buried[spraying]+V(0f,.08f*sin(u*3.14f)-.06f*u,0f)
            spray.pose.scaleVector=V(.25f+u*1.3f,1f,.25f+u*1.3f)
            spray.enabled=u<1f
            if(u>=1f)spraying=-1
        }
        if(flying>=0){
            flight+=dt
            val u=ramp(flight,0f,.56f)
            val pin=pins[flying]
            pin.pose.position=V.lerp(start,hooks[flying],u)+V(0f,.135f*sin(u*3.14159f),0f)
            pin.pose.quaternion=rotationY((1f-u)*6.28f)
            if(u>=1f){
                hung[flying]=true;flying=-1
                if(complete){top.enabled=true;trace("tree lit")}
            }
        }
        if(complete)top.pose.quaternion=rotationY(.43f*sin(2.5f*age))
    }
    private fun dig(dt:Float,input:Inputs?,next:Hit?,powder:PowderSurface):Boolean {
        var reserved=false
        diagnostic-=dt
        for(i in touching.indices){
            val hand=input?.grips?.get(i)
            if(hand==null || powder.occupied(i) || gifts.busy(i) || owner==i || confirmTime>0f){
                sand.missing(i,dt)
                touching[i]=false
                continue
            }
            val pinch=hand.pinch
            val p=local(if(pinch.held)hand.point else hand.tip)-tray
            // A visible charm remains selectable by gaze. Otherwise direct
            // contact takes priority over a distant button or a toy.
            val charm=next in charms && dwell>=.10f
            touching[i]=sand.touch(i,dt,p.x,p.y,p.z,pinch.held,pinch.pressed && !charm)
            if(BuildConfig.SAMPLE_TIME>=0f && diagnostic<=0f)
                trace("sand $i tip=${p.xyz()} touching=${touching[i]} load=${sand.hands[i].load} grains=${sand.count} low=${sand.h.min()} high=${sand.h.max()}")
            if(touching[i])reserved=true
        }
        if(diagnostic<=0f)diagnostic=.18f
        sand.advance(dt)
        if(sand.changed){
            surface.refresh()
            for(i in charms.indices)if(!hung[i] && held!=charms[i] && flying!=i){
                val p=buried[i]-tray
                buried[i]=V(buried[i].x,sand.height(p.x,p.z)+.006f,buried[i].z)
                pins[i].pose.position=buried[i]
            }
        }
        return reserved
    }
    fun busy(i:Int)=i==owner || touching[i]
    fun step(dt:Float,input:Inputs?,powder:PowderSurface):Boolean{
        if(ended)return true
        val previous=age
        age+=dt
        if(previous<.72f){
            root.pose.position=origin-V(0f,.23f*(1f-ramp(age,0f,.72f)),0f)
            if(age>=.72f)gifts.atTable(origin,yaw)
        }
        if(confirmTime>0f){
            confirmTime-=dt
            if(confirmTime<=0f)confirm(false)
        }
        animate(dt)
        val holding=held
        val next=if(input!=null && age>=.72f && holding==null)choose(input) else null
        if(next!=focus){focus=next;dwell=0f;if(next!=null)trace("focus $next")}
        dwell+=dt
        val selected=next!=null && dwell>=.10f
        val digging=age>=.72f && dig(dt,input,next,powder)
        if(holding!=null)grip(dt,input,holding)
        else if(selected && input!=null){
            val i=input.grips.indices.firstOrNull{!gifts.busy(it) && !powder.occupied(it) && (!touching[it] || next in charms) && input.grips[it]?.pinch?.pressed==true}
            if(i!=null)press(requireNotNull(next),i)
        }
        if(ended)return true
        if(selected && focus!=null && input!=null){
            val point=target(requireNotNull(next))
            val d=local(input.head)-point
            halo.pose.position=point-d.normalize()*.015f
            halo.pose.quaternion=rotationY(atan2(d.x,d.z))*rotationX(-atan2(d.y,hypot(d.x,d.z)))*rotationZ(age)
            halo.pose.scaleVector=V(if(next.ordinal>=Hit.LEAVE.ordinal).148f else .103f)
            if(!halo.selfEnabled)halo.enabled=true
        }else if(halo.selfEnabled)halo.enabled=false
        return digging || holding!=null || next!=null || confirmTime>0f
    }
    val eggHeldFor:Float get()=if(held==Hit.EGG)heldAge else -1f
    fun guide(prompt:ReleaseHints.Kind?){
        if(ended)return
        val tip=when{
            confirmTime>0f->-1
            prompt==ReleaseHints.Kind.EGG->4
            prompt==ReleaseHints.Kind.BOX->5
            held==Hit.EGG->-1
            held!=null->2
            delivery>=0f->1
            complete->3
            else->0
        }
        if(tip!=hint){
            if(hint>=0)signs[hint].enabled=false
            if(tip>=0)signs[tip].enabled=true
            hint=tip
            trace("guide $tip")
        }
    }
    fun pause()=effects.autoPause()
    fun resume()=effects.autoResume()
    fun close(){
        effects.release()
        root.removeFromParent()
        if(::surface.isInitialized)surface.close()
    }
}
