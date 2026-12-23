package dev.tidegate.mr

import com.pico.spatial.core.math.Vector3 as V
import com.pico.spatial.core.math.Quat
import kotlin.math.*

internal fun V.limit(n:Float):V {
    val r=length()
    return if(r>n)this*(n/r) else this
}
internal fun damp(dt:Float,tau:Float)=1f-exp(-dt/tau)

// Only fresh, measured fingertips drive the latch. Starting or recovering closed is not a press.
internal class Pinch {
    var armed=false;private set
    var held=false;private set
    var pressed=false;private set
    var released=false;private set
    private var opening=0
    private var measuredClosed=false
    val loosening get()=opening>0
    fun reset(){armed=false;held=false;opening=0;measuredClosed=false;beginFrame()}
    // Only the current owner can use this, during the bounded loss grace period.
    // Confirm a closed hand, without sending a new press to the gaze selector.
    fun resumeHold():Boolean{
        if(!measuredClosed || armed || released)return false
        held=true
        return true
    }
    fun beginFrame(){pressed=false;released=false}
    fun sample(gap:Float,strength:Float){
        val closed=gap<.029f || (gap<.045f && strength>.74f)
        measuredClosed=closed
        val open=gap>.042f && (strength<.52f || gap>.057f)
        if(!open)opening=0
        if(open){
            if(held && ++opening<2)return
            released=held
            held=false
            armed=true
        } else if(armed && closed){
            pressed=true
            held=true
            armed=false
        }
    }
}

// A render-rate follower with a common, bounded translation predictor. Never extrapolate
// relative finger positions: that would bend stationary joints during tracking outages.
internal class HandMotion {
    val pinch=Pinch()
    private var target:Array<V>?=null
    private var shown:Array<V>?=null
    private var speed=V.ZERO
    private var period=.016f
    private var age=10f
    var valid=false;private set
    fun clear(){target=null;shown=null;age=10f;valid=false;speed=V.ZERO;pinch.reset()}
    fun update(dt:Float,newFrame:Boolean,raw:Array<V>?,strength:Float):Array<V>?{
        age+=dt
        pinch.beginFrame()
        val current=raw?.takeIf { j ->
            j.size==26 && j.all{it.isFinite()} && V.distance(j[7],j[22]) in .024f.. .128f &&
            V.distance(j[1],j[12]) in .032f.. .16f && V.distance(j[7],j[10]) in .007f.. .15f &&
            V.distance(j[5],j[10])<.196f && V.distance(j[1],j[5]) in .025f.. .21f
        }
        if(newFrame){
            valid=current!=null
            if(current!=null){
                val old=target
                val elapsed=age.coerceAtLeast(.004f)
                val leap=old==null || age>.095f || V.distance(old[1],current[1])>.16f
                if(leap){
                    speed=V.ZERO
                    shown=current.copyOf()
                }else{
                    period+=(elapsed-period)*.27f
                    val v=((current[1]-old!![1])/elapsed).limit(2.2f)
                    speed=if(V.dot(speed,v)<=0f)v*.62f else V.lerp(speed,v,damp(elapsed,.018f))
                }
                if(age>.10f)pinch.reset()
                target=current
                age=0f
                pinch.sample(V.distance(current[5],current[10]),strength)
            }
        }
        if(age>.065f)valid=false
        if(age>.10f){clear();return null}
        val goals=target?:return null
        val render=shown?:return null
        val window=min(.013f,max(0f,period-dt)*.5f)
        val offset=speed*((age-window).coerceIn(-.013f,.016f)*(1f-ramp(age,.038f,.078f)))
        val lead=offset.limit(.0078f)
        // The wrist and all phalanges share the fast-motion response. Local flexion
        // can still be fast even while the wrist is at rest.
        val wristTravel=V.distance(goals[1],render[1])
        for(i in render.indices){
            val goal=goals[i]+lead
            val u=ramp(max(wristTravel,V.distance(goal,render[i])),.0015f,.018f)
            val alpha=damp(dt,.024f-.017f*u)
            render[i]=V.lerp(render[i],goal,alpha)
        }
        return render
    }
}

// Palm metacarpals give a stable reference even if the provider has no wrist rotations.
internal fun palm(j:Array<V>):Quat?{
    val x=(j[7]-j[22]).normalize()
    val n=V.cross(x,j[12]-j[1])
    if(n.length()<.015f)return null
    val z=n.normalize()
    val y=V.cross(z,x)
    val sum=x.x+y.y+z.z
    val q=when{
        sum>0 -> Quat(y.z-z.y,z.x-x.z,x.y-y.x,1f+sum)
        x.x>y.y && x.x>z.z -> Quat(1f+x.x-y.y-z.z,x.y+y.x,x.z+z.x,y.z-z.y)
        y.y>z.z -> Quat(x.y+y.x,1f+y.y-x.x-z.z,y.z+z.y,z.x-x.z)
        else -> Quat(x.z+z.x,y.z+z.y,1f+z.z-x.x-y.y,x.y-y.x)
    }
    return q.normalize()
}

internal fun ramp(t:Float,a:Float,b:Float): Float {
    val u=((t-a)/(b-a)).coerceIn(0f,1f)
    return u*u*(3f-2f*u)
}
