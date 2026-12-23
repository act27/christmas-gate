package dev.tidegate.mr

import android.util.Log
import kotlinx.coroutines.delay
import com.pico.spatial.core.ecs.*
import com.pico.spatial.core.ecs.animation.AnimationPlaybackController
import com.pico.spatial.core.ecs.resource.AnimationResource
import com.pico.spatial.core.math.Quat
import com.pico.spatial.core.math.Vector3 as V
import kotlin.math.*

private const val TAU=6.2831853f
private fun aim(d:V,bank:Float=0f):Quat =
    rotationY(atan2(d.x,d.z))*rotationX(-atan2(d.y,hypot(d.x,d.z)))*rotationZ(bank)

// A continuous cubic flight path, with repeated end points for gentle departures.
private class Flight(private val start:Float,private val step:Float,vararg val marks:V) {
    fun at(t:Float):V {
        val n=((t-start)/step).coerceIn(0f,marks.lastIndex.toFloat())
        val i=n.toInt()
        val f=n-i
        fun p(k:Int)=marks[(i+k).coerceIn(marks.indices)]
        val a=p(-1); val b=p(0); val c=p(1); val d=p(2)
        return b+((c-a)+((a*2f-b*5f+c*4f-d)+(b*3f-a-c*3f+d)*f)*f)*(.5f*f)
    }
    fun facing(t:Float,limit:Float=1.57f):Quat {
        val v=at(t+.18f)-at(t-.18f)
        val pitch=atan2(v.y,hypot(v.x,v.z)).coerceIn(-limit,limit)
        return rotationY(atan2(v.x,v.z))*rotationX(-pitch)
    }
}

private class Player(world:Entity, name:String, template:Entity?=null) {
    private val root=Entity()
    private val transform=root.pose
    private val body:Entity
    private var clip:AnimationResource?=null
    private var playback:AnimationPlaybackController?=null
    private var visible=false
    init {
        root.enabled=false
        if(!BuildConfig.OMIT_TAG) root.components.set(PortalCrossableComponent())
        world.addChild(root)
        body=template?.clone(Entity.CloneOptions(true,true))?.also{root.addChild(it)} ?: root.model(name)
    }
    fun animate(){
        val motion=body.getAnimationResources().firstOrNull()?:return
        val repeat=motion.repeat(100000)
        clip=repeat
        playback=body.playAnimation(repeat).also { it.setSpeed(1.24f) }
        if(!visible)pause()
    }
    fun pause(){playback?.let { if(it.isPlaying())it.pause() }}
    fun resume(){playback?.let { if(visible&&it.isPaused())it.resume() }}
    fun close(){
        playback?.let{ if(!it.isStopped()) it.stop(); it.close() }
        clip?.close()
    }
    fun hide(){
        if(visible){visible=false; pause(); root.enabled=false}
    }
    fun draw(p:V,q:Quat,size:Float,length:Float=size){
        if(size<.001f){hide();return}
        transform.position=p
        transform.quaternion=q
        transform.scaleVector=V(size,size,length)
        if(!visible){visible=true;root.enabled=true;resume()}
    }
}

internal class Pageant(private val world:Entity, private val presents:Parcels){
    private val snow=List(3){world.model("snow")}
    private lateinit var gifts:List<Player>
    private fun copies(n:Int,name:String,glow:String?=null):List<Player>{
        val source=Entity()
        source.model(name)
        if(glow!=null)source.model(glow)
        return List(n){ Player(world,name,template=source) }
    }
    private val dust=copies(26,"dust","bloom")
    private val threads=copies(20,"filament")
    private val reins=List(4){Player(world,"rein")}
    private val eye=V(0f,.13f,1.65f)
    private var lastCue=-1
    private val cues=intArrayOf(0,4,7,15,35,66,80,120,144,158,166,184,200,207)
    private lateinit var deer: List<Player>
    private lateinit var elves: List<Player>
    private lateinit var sleigh: Player
    private lateinit var animated: List<Player>
    private lateinit var cast: List<Player>
    suspend fun loadCast(){
        delay(16)
        gifts=List(12){
            if(it==6)delay(16)
            Player(world,"gift"+it%3)
        }
        delay(16)
        world.model("forest")
        delay(16)
        world.model("bulbs")
        world.model("tree")
        world.model("candles")
        deer=List(6){
            if (it%2==0) delay(16)
            Player(world,"fawn")
        }
        delay(16)
        elves=List(2){Player(world,"elf")}
        delay(16)
        sleigh=Player(world,"santa")
        animated=deer+elves+sleigh
        cast=animated+reins+gifts+dust+threads
    }
    fun animate()=animated.forEach{it.animate()}
    fun pause()=animated.forEach{it.pause()}
    fun resume()=animated.forEach{it.resume()}
    fun close()=animated.forEach{it.close()}

    fun show(t:Float){
        val cue=cues.indexOfLast { t>=it }
        if(cue!=lastCue){
            // Reset the stage on act changes, including direct jumps in the simulator.
            if(cues[cue] in listOf(0,4,35,66,80,120,144,158) || BuildConfig.SAMPLE_TIME>=0f)
                cast.forEach{ it.hide() }
            Log.i("Tidegate","cue ${cues[cue]} at $t")
            lastCue=cue
        }
        // Three vertically repeating snow strips have matching positions and wind at the seam.
        snow.forEachIndexed { i,node ->
            val phase=(t/35f+i)%3f
            node.pose.position=V(.18f*sin(TAU*t/14f),5f*(1.5f-phase),0f)
        }
        when {
            t<35f -> scout(t)
            t<66f -> helpers(t)
            t<80f -> flourish(t)
            t<120f -> parade(t)
            t<144f -> carousel(t)
            t<158f -> stillness(t)
            else -> finale(t)
        }
    }

    private fun scout(t:Float){
        if(t>=4f){firstDeer(t); return}
        dust.forEachIndexed { i,a ->
            val u=ramp(t,0f,4f)
            val f=TAU*i/dust.size+t
            val r=(1f-u)*(.2f+i%6*.08f)
            a.draw(V(r*cos(f),r*sin(f),.08f),rotationZ(f),.29f*ramp(t,0f,1f)*ramp(t,4f,3f))
        }
    }
    private fun helpers(t:Float){
        dancers(t,false)
        gifts.forEachIndexed { i,a ->
            val s=t-37f-i*1.32f
            val f=s*.38f+i*1.59f
            val r=ramp(s,0f,4f)*ramp(s,12f,9f)
            val z=-1.32f+1.98f*ramp(s,0f,3f)*ramp(s,12f,10f)
            val p=V(.48f*r*cos(f),.36f*r*sin(f)+.04f*cos(2*f),z+.085f*r+.07f*sin(f))
            val facing=rotationY(f)*rotationZ(.25f*sin(f))
            val size=.15f*ramp(s,0f,1.4f)*ramp(s,12f,10f)
            if(presents.offer(i,p,facing,size))a.draw(p,facing,size) else a.hide()
        }
    }
    private fun flourish(t:Float){
        val u=ramp(t,66f,80f)
        dust.forEachIndexed { i,a ->
            val f=i*TAU/dust.size+.38f*t
            val p=V((.49f+u)*cos(f),(.5f+.33f*u)*sin(f),.14f+.07f*cos(f*5))
            a.draw(p,rotationZ(f),(.29f+.12f*cos(i+4*t))*ramp(t,66f,68f)*ramp(t,80f,78f))
        }
    }
    private fun carousel(t:Float){
        dancers(t,true)
        val s=t-120f
        gifts.forEachIndexed { i,a ->
            val u=s-.24f*i
            val f=i*TAU/12+.32f*s
            val r=ramp(u,.5f,5f)*ramp(u,21f,17f)
            val p=V(1.01f*r*cos(f),.53f*r*sin(f)+.08f*sin(f*3),-1.9f+2.56f*ramp(u,0f,4f)*ramp(u,21f,18f)+.19f*sin(2*f))
            val facing=rotationY(2*f)*rotationX(.17f)*rotationZ(.34f*cos(f))
            val size=(.14f+i%3*.026f)*ramp(u,0f,2f)*ramp(u,21f,19f)
            if(presents.offer(i,p,facing,size))a.draw(p,facing,size) else a.hide()
        }
    }
    private fun stillness(t:Float){
        dust.forEachIndexed { i,a ->
            val f=i*2.4f+.73f*t
            val r=(.3f+i%6*.21f)*ramp(t,157f,148f)
            a.draw(V(r*cos(f),r*.55f*sin(f),-.04f-.05f*i),rotationZ(f),.5f*ramp(t,144f,148f)*ramp(t,158f,155f))
        }
    }
    private val firstRun=Flight(15f,2f,
        V(.09f,-.15f,-.28f),V(.42f,-.12f,.44f),V(.76f,.06f,.72f),
        V(.22f,.19f,.86f),V(-.58f,-.06f,.63f),V(-.83f,.11f,.42f),
        V(-.31f,.38f,.29f),V(.18f,.04f,.12f),V(.05f,-.1f,-.88f),
        V(-1.9f,.34f,-3.3f),V(-3.2f,.7f,-4.6f))
    private fun firstDeer(t:Float){
        if(t<7f){deer[0].hide();return}
        val p:V
        val q:Quat
        if(t<15f){
            // The nose clears the plane before the front feet. Look both ways, duck back, spring.
            val approach=ramp(t,7f,11f)
            val back=ramp(t,13f,14.65f)
            p=V(.78f-.74f*approach+.05f*back,-.092f-.26f*(1-approach)-.058f*back+.043f*sin(t*3)*(1-back),
                -1.52f+1.51f*approach-.27f*back+.07f*approach*(1-back))
            q=rotationY(-.44f*cos((t-10)*1.33f)*(1-back)+.35f*back)*rotationZ(.18f*sin(t*1.6f)*(1-back))
        }else{
            p=firstRun.at(t)
            q=firstRun.facing(t,.29f)
        }
        deer[0].draw(p,q,(.62f-.14f*ramp(t,15f,19f))*ramp(t,7f,9f)*ramp(t,35f,32f))
        for(i in 0..8){
            val s=t-.17f*i
            val trail=firstRun.at(s)
            dust[i].draw(trail,aim(eye-trail,i+t),.36f*ramp(s,15f,17f)*ramp(t,33f,30f))
        }
    }
    private fun dancers(t:Float,wide:Boolean){
        elves.forEachIndexed { i,a ->
            val sign=if(i==0) 1 else -1
            val s=if(wide) t-120f else t-35f-i*1.59f
            val end=if(wide) 24f else 29f
            val f=s*.68f
            val u=ramp(s,0f,5f)*ramp(s,end,end-5)
            val x=if(wide) .29f+.084f*sin(f) else .54f+.17f*cos(f)
            val p=V(sign*x*u,sign*(if(wide) .14f else .21f)*sin(f+.7f)+.04f,
                -2.1f+2.67f*ramp(s,0f,4f)*ramp(s,end,end-4f)+.13f*sin(f*1.6f))
            a.draw(p,rotationY(-p.x*.85f+sign*TAU*ramp(s,9f,11f))*rotationZ(sign*.26f*cos(f)),
                .38f*ramp(s,0f,2f)*ramp(s,end,end-2f))
        }
    }

    private val procession=Flight(80f,2f,
        V(-3f,.7f,-5f),V(-1.3f,.55f,-2f),V(-.95f,.19f,-.19f),
        V(-.6f,.1f,.45f),V(.19f,.27f,.61f),V(1.22f,.52f,.41f),
        V(1.96f,.45f,.92f),V(1.48f,.02f,1.5f),V(.75f,-.18f,1.08f),
        V(-.19f,.07f,.77f),V(-1.19f,.47f,.71f),V(-1.9f,.55f,1.27f),
        V(-1.68f,.18f,1.95f),V(-.9f,-.23f,.96f),V(-.44f,-.24f,.38f),
        V(.52f,.06f,.11f),V(1.12f,.34f,-1.26f),V(2f,.56f,-3f))
    private fun parade(t:Float){
        deer.forEachIndexed { i,a ->
            val s=t-i*1.09f
            val lane=if(i%2==0) 1 else -1
            val p=procession.at(s)+V(.09f*lane,.18f*lane+.041f*sin(4*s),.12f*lane)
            val r=.38f+.04f*(i%3)
            val fade=ramp(s,80f,82f)*ramp(s,114f,112f)
            a.draw(p,procession.facing(s,.29f)*rotationX(.069f*sin(4.4f*s))*rotationZ(.18f*sin(s)),r*fade)
            for(j in 0..3){
                val v=procession.at(s-.17f*j-.5f)+V(.09f*lane,.18f*lane,.12f*lane)
                dust[i*4+j].draw(v,aim(eye-v,t+j),fade*(.42f-.068f*j))
            }
        }
    }

    // The sleigh spends eight seconds crossing the audience's forward view before climbing.
    private val ride=Flight(158f,2f,
        V(-1.9f,1.45f,-7.6f),V(-.5f,.5f,-5.7f),V(.63f,.22f,-3.6f),
        V(1.05f,-.08f,-1.57f),V(.85f,-.14f,-.31f),V(.59f,-.095f,.27f),
        V(0f,-.055f,.4f),V(-.74f,.09f,.52f),V(-1.62f,.52f,.71f),
        V(-2.02f,.98f,1.07f),V(-1.79f,1.36f,1.38f),V(-1.21f,1.63f,1.48f),
        V(-.61f,1.75f,1.56f),V(0f,1.8f,1.65f),V(.63f,1.88f,1.85f),
        V(1.35f,2.02f,2.27f),V(2.25f,2.09f,3.01f),V(3.86f,2.42f,4.6f),
        V(6.6f,3.25f,6.81f),V(9f,4.5f,9f))
    private fun coda(t:Float){
        val u=ramp(t,195f,200f)
        dust.forEachIndexed { i,a ->
            val f=i*2.4f+2f*t
            val v=V((1f-u)*1.6f*cos(f),.93f*u+(1f-u)*(.5f+.42f*sin(f)),.14f)
            a.draw(v,aim(eye-v,f),.56f*ramp(t,195f,196f)*(1-u))
        }
    }
    private fun tail(t:Float,age:Float,strand:Int):V{
        val s=t-age
        val a=age*1.78f+.36f*t
        val sign=if(strand==0)1 else -1
        return ride.at(s)+ride.facing(s).rotateVector(
            V(sign*.27f*cos(a),sign*.15f*sin(a)-.22f,-.84f)*carScale(s))
    }
    private fun carScale(t:Float)=.46f+.25f*ramp(t,172f,181f)
    private fun finale(t:Float){
        if(t>=200f){
            dust.forEach{it.hide()}
            return
        }
        if(t>=195f){
            sleigh.hide()
            deer.forEach{it.hide()}
            reins.forEach{it.hide()}
            threads.forEach{it.hide()}
            coda(t)
            return
        }
        if(t>=194f){
            sleigh.hide(); deer.forEach{it.hide()}; reins.forEach{it.hide()}
            threads.forEach{it.hide()}; dust.forEach{it.hide()}
            return
        }
        val p=ride.at(t)
        val q=ride.facing(t)*rotationX(.16f*ramp(t,168f,172f)*ramp(t,178f,175f))
        val size=carScale(t)
        val fade=ramp(t,158f,160f)*ramp(t,194f,191f)
        sleigh.draw(p,q,size*fade)
        // Advance by distance along the curve. A constant time lead stretches the harness in turns.
        var s=t
        var previous=p
        val anchors=Array(2){p}
        for(pair in 0..1){
            val gap=(if(pair==0)1.54f else 1.16f)*size
            for(k in 0 until 60){
                if(s>=196f)break
                val delta=gap-V.distance(ride.at(s),previous)
                if(delta<.002f)break
                s+=min(.15f,delta*.87f)
            }
            val next=ride.at(s)
            val turn=ride.facing(s)
            val tilt=ride.facing(s,.39f)
            for(j in 0..1){
                val side=if(j==0)1f else -1f
                val i=2*pair+j
                val end=next+turn.rotateVector(V(side*.32f,.13f+.045f*sin(t*4+i*1.5f),0f)*size)
                deer[i].draw(end,tilt*rotationX(.071f*sin(4.4f*t+.85f*i)),size*.87f*fade)
                val begin=if(pair==0) p+q.rotateVector(V(.25f*side,.454f,.704f)*size)
                    else anchors[j]
                // Hitch to the outside of the velvet collar, above the moving legs.
                val hitch=end+turn.rotateVector(V(.092f*side,.105f,.152f)*(size*.87f))
                anchors[j]=hitch
                val line=hitch-begin
                reins[i].draw(begin,aim(line),fade*size*1.7f,V.distance(hitch,begin)*fade)
            }
            previous=next
        }
        for(strand in 0..1){
            var prev=tail(t,0f,strand)
            for(i in 0 until threads.size/2){
                val v=tail(t,3.52f*(i+1)/(threads.size/2),strand)
                val life=fade*(1f-i.toFloat()/(threads.size/2))
                threads[threads.size/2*strand+i].draw(prev,aim(v-prev),life,V.distance(prev,v))
                prev=v
            }
        }
        dust.forEachIndexed { i,a ->
            val age=.16f*i
            val time=t-age
            val d=ride.at(time)
            val phase=i*2.4f+t
            val width=.115f+.037f*age
            val v=d+ride.facing(time).rotateVector(V(width*cos(phase),width*sin(phase)-.17f-.013f*age*age,-.88f*carScale(time)))
            val spark=(.89f+.31f*sin(phase+3f*t))*(1.1f-.021f*i)
            a.draw(v,aim(eye-v,phase),spark*ramp(time,158f,162f)*ramp(time,194f,189f)*ramp(t,195f,193f))
        }
    }

}
