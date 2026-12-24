package dev.tidegate.mr

import android.util.Log
import kotlinx.coroutines.delay
import com.pico.spatial.core.ecs.*
import com.pico.spatial.core.math.Quat
import com.pico.spatial.core.math.Vector3 as V
import kotlin.math.*

private const val REACH=1.58f
private const val DWELL=.135f
private val probe get()=BuildConfig.SAMPLE_TIME>=0f
private fun trace(message:String){if(probe)Log.i("Unbox",message)}
private fun front(d:V)=rotationY(atan2(d.x,d.z))*rotationX(-atan2(d.y,hypot(d.x,d.z)))
private fun Entity.draw(p:V,q:Quat,scale:Float=1f){
    if(scale<.001f){enabled=false;return}
    pose.position=p
    pose.quaternion=q
    pose.scaleVector=V(scale)
    if(!selfEnabled)enabled=true
}
private enum class Mode { IDLE, PASSING, PARKED, HAND, OPENING, FLOATING, FALLEN }
private class Target(val name:String,val kind:Keepsake?=null){
    var mode=Mode.IDLE
    var p=V.ZERO
    var q=Quat.identity()
    var size=1f
    var velocity=V.ZERO
    var age=0f
    var lost=0f
    var owner=-1
    var handRef=Quat.identity()
    var from=V.ZERO
    var start=Quat.identity()
    var startSize=1f
    var anchor=V.ZERO
    var face=Quat.identity()
    var lane=0
    var body:Entity?=null
    val radius get()=if(kind==null) .64f*size else .104f
    fun use(next:Mode){
        mode=next
        age=0f
        lost=0f
        velocity=V.ZERO
        owner=-1
    }
}

// The halo, lift-off, and new hand press all use the same physical target.
// A held pinch never changes target when another gift passes beneath the gaze ray.
internal class Parcels(private val stage:Entity,private val origin:Entity){
    private val physics=Dynamics(stage)
    private val root=physics.world
    private fun model(id:String)=root.model(id).also{it.enabled=false}
    private val aura=model("aura")
    private val hints=listOf("pinchHint","openHint","toyHint").map{model(it)}
    private var hint=-1
    private var readingTime=0f
    private var taught=false
    private var grabTip=0f
    private var featured:Target?=null
    private var bench:V?=null
    private var benchTurn=Quat.identity()
    val floor get()=physics.floor
    fun busy(hand:Int)=hands[hand]!=null
    fun atTable(p:V,q:Quat){
        bench=p
        benchTurn=q
        physics.installTable(p,q)
        // Keep previous gifts within view but clear of the crank and sand.
        for((i,obj) in active.filter{it.mode==Mode.FLOATING}.withIndex())shelve(obj,i)
    }
    private fun shelve(obj:Target,index:Int){
        val side=if(index%2==0) -1f else 1f
        obj.anchor=requireNotNull(bench)+benchTurn.rotateVector(
            V(side*.655f,.20f+.22f*(index/4),if(index%4<2)-.16f else .115f))
    }
    fun openCapsule(point:V,input:Inputs){
        val box=Target("capsule")
        box.p=point
        box.anchor=requireNotNull(bench)+benchTurn.rotateVector(V(-.07f,.16f,.16f))
        spawn(box,benchTurn,input)
        trace("open capsule")
    }
    private val boxes=List(12){Target("gift$it")}
    private val consumed=BooleanArray(boxes.size)
    private var act=-1
    private var clock=0f
    private var portal=V.ZERO
    private var turn=Quat.identity()
    private var locked:Target?=null
    private var candidate:Target?=null
    private var dwell=0f
    private val deck=if(probe)GiftDeck(Keepsake.entries.size,kotlin.random.Random(202612)) else GiftDeck(Keepsake.entries.size)
    private val active=mutableListOf<Target>()
    private val historyLimit=12
    private var report=0f
    // Keep two independent opening animations for simultaneous left and right releases.
    private inner class Shell(val variant:Int){
        val item=Target("parcel$variant")
        val cup=model("base$variant")
        val lid=model("lid$variant")
        val glint=model("burst")
        fun render(){
            val u=item
            if(u.mode==Mode.IDLE)return
            val a=if(u.mode==Mode.OPENING)u.age else 0f
            val expand=ramp(a,.02f,.49f)
            val fade=ramp(a,.87f,.45f)
            val s=u.size*fade
            val rise=V(0f,.018f*sin(expand*3.14f)-.13f*expand,0f)
            cup.draw(u.p+rise,u.q,s)
            val jump=u.face.rotateVector(V(.13f*expand, .135f*sin(expand*2.53f),-.12f*expand))
            lid.draw(u.p+jump,u.q*rotationZ(-1.5f*expand)*rotationX(-.9f*expand),s)
            if(a>0f){
                glint.draw(u.p+V(0f,.093f,0f),u.face*rotationZ(.65f*a),.37f*ramp(a,.02f,.35f)*ramp(a,.69f,.40f))
                if(a>=.88f)u.use(Mode.IDLE)
            }
        }
    }
    private lateinit var shells:List<Shell>
    // One preloaded visual per kind. A spare will be populated only if the
    // first copy is still being held when that kind comes around again.
    private val kinds=Keepsake.entries
    private val items=List(kinds.size*2){i->
        val kind=kinds[i%kinds.size]
        Target(kind.asset+(i/kinds.size),kind)
    }
    private lateinit var interactables:List<Target>
    private lateinit var all:List<Target>
    private fun toy(kind:Keepsake)=Entity().apply{
        enabled=false
        root.addChild(this)
        model(kind.asset)
    }
    // Entity.load must stay on the scene thread. Limit each uninterrupted
    // batch rather than doing all 15 toys and six shells in the constructor.
    suspend fun loadGifts(){
        shells=List(6){
            if(it%3==0)delay(16)
            Shell(it%3)
        }
        for(kind in kinds){
            if(kind.ordinal%2==0)delay(16)
            items[kind.ordinal].body=toy(kind)
        }
        interactables=shells.map{it.item}+items
        all=boxes+interactables
    }
    private val hands=arrayOfNulls<Target>(2)

    fun begin(t:Float){
        val cue=when {t in 35f..<66f->1;t in 120f..<144f->2;else->0}
        if(cue!=act){
            consumed.fill(false)
            act=cue
        }
        boxes.forEach{it.mode=Mode.IDLE}
        if(cue!=0){
            portal=origin.pose.position
            turn=origin.pose.quaternion
        }
    }
    fun offer(i:Int,p:V,q:Quat,size:Float):Boolean{
        if(consumed[i])return false
        if(p.z>.18f && size>.11f){
            val target=boxes[i]
            target.mode=Mode.PASSING
            target.p=portal+turn.rotateVector(p)
            target.q=turn*q
            target.size=size
        }
        return true
    }
    private fun look(ray:Sight?):Target?{
        if(ray==null)return null
        var best:Target?=null
        var score=Float.MAX_VALUE
        for(obj in all){
            val distance=when(obj.mode){
                Mode.PASSING,Mode.PARKED->REACH
                Mode.FLOATING->if(obj.age>.43f)2.2f else continue
                Mode.FALLEN->if(obj.age>.46f)3.1f else continue
                else->continue
            }
            val delta=obj.p-ray.start
            val depth=V.dot(delta,ray.dir)
            if(depth<.13f || delta.length()>distance)continue
            val error=(delta-ray.dir*depth).length()
            val padding=if(obj===locked).038f else .019f
            val width=obj.radius+padding*depth
            if(error>width)continue
            val cost=error/width+.24f*depth-(if(obj===locked).20f else 0f)
            if(cost<score){score=cost;best=obj}
        }
        return best
    }
    private fun updateLock(dt:Float,input:Inputs?){
        val ray=input?.sight
        val next=look(ray)
        // Reading a hint can take the eyes off a moving box. Retain only an
        // existing live target, briefly, and only on the actual text panel.
        val prev=locked
        if(next==null && ray!=null && prev!=null && hint==0 && readingTime<.65f &&
            (prev.mode==Mode.PASSING || prev.mode==Mode.PARKED) &&
            (prev.p-ray.start).length()<=REACH){
            val local=origin.pose.quaternion.conjugate()
            val dir=local.rotateVector(ray.dir)
            val p=local.rotateVector(ray.start-hints[0].pose.position)
            if(dir.z<-.1f && p.z>0f){
                val hit=p-dir*(p.z/dir.z)
                if(abs(hit.x)<.237f && abs(hit.y)<.052f){readingTime+=dt;return}
            }
        }
        if(next!=null)readingTime=0f
        if(next!==candidate || next==null){
            dwell=0f
            candidate=next
            locked=null
        }
        if(next!=null){
            dwell+=dt
            if(dwell>=DWELL && locked==null){
                locked=next
                trace("lock ${next.name} at ${next.p.xyz()}")
            }
        }
    }
    private fun take(which:Int,input:Inputs,g:Grip){
        val hit=locked?:return
        val u=if(hit.mode==Mode.PASSING){
            val index=boxes.indexOf(hit)
            val shell=shells.firstOrNull{it.variant==index%3 && it.item.mode==Mode.IDLE}?:return
            consumed[index]=true
            hit.mode=Mode.IDLE
            shell.item.also{it.p=hit.p;it.q=hit.q;it.size=hit.size}
        }else hit
        if(u.mode==Mode.FALLEN)physics.take(requireNotNull(u.body))
        hands[which]=u
        u.use(Mode.HAND)
        u.owner=which
        u.from=u.p
        u.start=u.q
        u.startSize=u.size
        u.handRef=g.q.conjugate()
        u.face=front(input.head-g.point)*rotationY(u.kind?.angle?:0f)
        trace("take $which ${hit.name} -> ${u.name}")
        locked=null;candidate=null;dwell=0f
    }
    private fun hold(u:Target,g:Grip,dt:Float){
        val side=if(u.owner==0) -1f else 1f
        val socket=when(u.kind){
            null -> V(.057f*side,-.028f,.05f)
            else -> u.kind.grip.let{V(it.x*side,it.y,it.z)}
        }
        val q=g.q*u.handRef*u.face
        val amount=ramp(u.age,0f,.19f)
        val goal=g.point-q.rotateVector(socket)
        val p=V.lerp(u.from,goal,amount)
        if(u.age>.23f && dt>.001f){
            val v=((p-u.p)/dt).limit(2.2f)
            u.velocity=V.lerp(u.velocity,v,damp(dt,.066f))
        }
        u.p=p
        u.q=Quat.slerp(u.start,q,amount)
        u.size=u.startSize+((if(u.kind==null).143f else 1f)-u.startSize)*amount
    }
    private fun park(u:Target,input:Inputs){
        val side=if(u.owner==0)-1f else 1f
        val yaw=rotationY(atan2(-input.forward.x,-input.forward.z))
        u.anchor=input.head+yaw.rotateVector(V(side*.36f,-.28f,-.73f))
        u.use(if(u.kind==null)Mode.PARKED else Mode.FLOATING)
        u.lane=0
        trace("lost -> parked ${u.name}")
    }
    private fun release(u:Target,input:Inputs){
        if(u.kind==null){
            u.use(Mode.OPENING)
            val f=V(input.forward.x,0f,input.forward.z)
            val yaw=if(f.length()>.2f)rotationY(atan2(-f.x,-f.z)) else origin.pose.quaternion
            u.face=yaw
            u.start=u.q
            u.from=u.p
            // Open slightly forward of the fingers, away from the face.
            val local=yaw.conjugate().rotateVector(u.p-input.head)
            u.anchor=input.head+yaw.rotateVector(V(local.x.coerceIn(-.36f,.36f),
                local.y.coerceIn(-.5f,-.18f),local.z.coerceIn(-.7f,-.46f)))
            spawn(u,yaw,input)
            trace("open ${u.name}")
        }else{
            val v=u.velocity.limit(1.8f)
            val spin=V(-v.z*2f+.62f,.7f*v.x,-v.x*2.2f+.28f)
            u.use(Mode.FALLEN)
            val body=requireNotNull(u.body)
            val safe=physics.supportAt(u.p)+u.kind.size.length()*.5f
            if(u.p.y<safe)u.p=V(u.p.x,safe,u.p.z)
            body.draw(u.p,u.q)
            physics.release(body,u.kind,v,spin)
            trace("drop ${u.name} ${u.p.xyz()} velocity=${v.xyz()}")
        }
    }
    private fun retire(a:Target){
        check(a.mode!=Mode.HAND)
        if(a.mode==Mode.FALLEN)physics.take(requireNotNull(a.body))
        if(a===featured)featured=null
        if(a===candidate){candidate=null;locked=null;dwell=0f}
        a.body?.enabled=false
        a.use(Mode.IDLE)
        active.remove(a)
    }
    private fun spawn(box:Target,yaw:Quat,input:Inputs){
        val pick=deck.draw()
        val first=items[pick]
        val u=if(first.mode==Mode.HAND)items[pick+kinds.size] else first
        if(u.body==null)u.body=toy(kinds[pick])
        if(u.mode!=Mode.IDLE)retire(u)
        if(active.size>=historyLimit)retire(active.first{it.mode!=Mode.HAND})
        // Leave the centre open for the next reveal. Do not move dropped or held toys.
        var slot=0
        for(a in active.asReversed()){
            if(a.mode!=Mode.FLOATING)continue
            val lane=(slot/2+1)*(if(slot%2==0)-1 else 1)
            a.lane=lane
            val angle=.324f*lane
            a.anchor=input.head+yaw.rotateVector(V(.89f*sin(angle),-.19f-.048f*abs(lane),-.89f*cos(angle)))
            if(bench!=null)shelve(a,slot)
            slot++
        }
        active.add(u)
        u.use(Mode.FLOATING)
        u.lane=0
        u.p=box.p
        u.from=box.anchor
        u.size=0f
        u.q=yaw
        u.face=yaw
        u.anchor=input.head+yaw.rotateVector(V(0f,-.132f,-.77f))
        if(bench!=null){
            featured=u
            u.anchor=requireNotNull(bench)+benchTurn.rotateVector(V(-.04f,.275f,.095f))
        }
        if(!taught && bench==null)grabTip=3.6f
        taught=true
        u.velocity=yaw.rotateVector(V(0f,1.48f,-.57f))
        if(probe)trace("reveal ${u.name} active=${active.size}")
    }
    private fun drift(u:Target,dt:Float,input:Inputs?){
        val a=u.age
        val bob=V(.017f*sin(clock*.89f+u.lane),.022f*sin(1.87f*clock+u.lane*1.7f),0f)
        val p=u.anchor+bob
        if(a<.17f && u.kind!=null && u.size<1f){
            u.p=V.lerp(u.p,u.from,ramp(a,0f,.15f))+V(0f,.048f,0f)*ramp(a,.09f,.17f)
            u.size=.21f*ramp(a,.08f,.17f)
        }else{
            // Integrate the damped suspension in short substeps, including slow render frames.
            val count=max(1,ceil(dt*120f).toInt())
            val step=dt/count
            repeat(count){
                val spring=if(a<.34f)50f else 78f
                val brake=if(a<.34f)5.8f else 13f
                u.velocity+=((p-u.p)*spring-u.velocity*brake)*step
                u.p+=u.velocity*step
            }
            if(u.kind!=null)u.size=max(u.size,.21f+.79f*ramp(a,.17f,.49f))
        }
        if(input!=null){
            val angle=(u.kind?.angle?:0f)+.07f*sin(clock+u.lane)
            val target=front(input.head-u.p)*rotationY(angle)*rotationZ(.04f*sin(clock*1.38f+u.lane))
            u.q=Quat.slerp(u.q,target,damp(dt,.099f))
        }
    }
    val boxHeldFor:Float get(){
        var longest=-1f
        for(u in hands)if(u!=null && u.kind==null)longest=max(longest,u.age)
        return longest
    }
    fun guide(dt:Float,inWorkshop:Boolean,prompt:ReleaseHints.Kind?){
        grabTip-=dt
        val next=when{
            inWorkshop->-1
            prompt==ReleaseHints.Kind.BOX->1
            boxHeldFor>=0f->-1
            grabTip>0 && hands.all{it==null}->2
            !taught && act!=0 && boxes.any{it.mode==Mode.PASSING}->0
            else->-1
        }
        if(hint==next)return
        if(hint>=0)hints[hint].enabled=false
        hint=next
        if(next>=0){
            val q=origin.pose.quaternion
            val offset=if(next==0)V(0f,.452f,.844f) else V(0f,.21f,.72f)
            hints[next].draw(origin.pose.position+q.rotateVector(offset),q,1f)
        }
        trace("guide $next")
    }
    fun step(dt:Float,input:Inputs?,reserved:Boolean=false){
        clock+=dt
        report-=dt
        for(u in interactables){
            if(u.mode!=Mode.HAND)u.age+=dt
            when(u.mode){
                Mode.FLOATING,Mode.PARKED->drift(u,dt,input)
                Mode.FALLEN->{
                    val node=requireNotNull(u.body)
                    u.p=node.pose.position
                    u.q=node.pose.quaternion
                    if(probe && report<=0 && u.age<3f)trace("fall ${u.name} ${u.p.xyz()}")
                }
                Mode.OPENING->{
                    val f=ramp(u.age,0f,.16f)
                    u.q=Quat.slerp(u.start,u.face,f)
                    u.p=V.lerp(u.from,u.anchor,f)
                }
                else->Unit
            }
        }
        updateLock(dt,if(reserved)null else input)
        for(i in hands.indices){
            val g=input?.grips?.get(i)
            val u=hands[i]
            if(u==null){
                if(g!=null && g.pinch.pressed)take(i,input,g)
            }else if(g!=null && g.pinch.released){
                release(u,input)
                hands[i]=null
            }else if(g!=null && (g.pinch.held || g.pinch.resumeHold())){
                val recovering=u.lost>0f
                u.lost=0f
                u.age+=dt
                if(!g.pinch.loosening)hold(u,g,dt)
                // A change of pose across an occlusion is not a throw.
                if(recovering)u.velocity=V.ZERO
            }else{
                u.lost+=dt
                if(u.lost>.23f && input!=null){park(u,input);hands[i]=null}
            }
        }
        featured?.let{piece->
            if(piece.mode!=Mode.FLOATING)featured=null
            else if(piece.age>3.7f && piece!==locked){
                var slot=0
                for(obj in active.asReversed())if(obj.mode==Mode.FLOATING)shelve(obj,slot++)
                featured=null
            }
        }
        for(s in shells)s.render()
        for(u in items)if(u.mode==Mode.HAND||u.mode==Mode.FLOATING)requireNotNull(u.body).draw(u.p,u.q,u.size)
        val obj=locked
        if(obj!=null && input!=null){
            val dir=input.head-obj.p
            val radius=obj.radius*(1.83f+.075f*sin(clock*5f))
            aura.draw(obj.p-dir.normalize()*.026f,front(dir)*rotationZ(.78f*clock),radius)
        }else if(aura.selfEnabled)aura.enabled=false
        if(probe && report<=0f){
            report=.33f
            // Sample world-space half extents too. A toy can rest on another toy.
            if(active.any{it.mode==Mode.FALLEN && it.age<3f}){
                val solids=active.filter{it.mode==Mode.FALLEN}.joinToString(" "){u->
                    val d=requireNotNull(u.kind).size
                    fun extent(axis:V):Float{
                        val v=u.q.conjugate().rotateVector(axis)
                        return .5f*(abs(v.x)*d.x+abs(v.y)*d.y+abs(v.z)*d.z)
                    }
                    val half=V(extent(V(1f,0f,0f)),extent(V(0f,1f,0f)),extent(V(0f,0f,1f)))
                    "${u.name}=${u.p.xyz()}/${half.xyz()}"
                }
                trace("solids floor=${(physics.floor*1000).roundToInt()} $solids")
            }
            if(act!=0||items.any{it.mode!=Mode.IDLE})trace("targets "+all.filter{it.mode in listOf(Mode.PASSING,Mode.FLOATING,Mode.HAND,Mode.PARKED)}.joinToString{"${it.name}=${it.p.xyz()}"})
        }
    }
    fun close()=physics.close()
}
