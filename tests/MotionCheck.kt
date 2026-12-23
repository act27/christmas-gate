package dev.tidegate.mr

import com.pico.spatial.core.math.Vector3 as V
import kotlin.math.*

private fun hand(x:Float,gap:Float=.065f):Array<V>{
    val p=V(x,1.3f,-.45f)
    val j=Array(26){p}
    j[7]=p+V(.03f,.079f,0f)
    j[22]=p+V(-.03f,.079f,0f)
    j[12]=p+V(0f,.08f,0f)
    j[10]=p+V(.03f,.15f,0f)
    j[5]=j[10]-V(gap,0f,0f)
    return j
}
private fun rms(a:List<Float>)=sqrt(a.map{(it*it).toDouble()}.average())*1000
fun main(){
    for(hz in listOf(72,90,120)){
        for(rate in listOf(24,30,45,60)){
            val dt=1f/hz
            val f=HandMotion()
            var last=-1
            var x=0f;var y=0f
            val raw=mutableListOf<Float>();val cooked=mutableListOf<Float>()
            val jitter=mutableListOf<Float>();val smooth=mutableListOf<Float>()
            var maxStop=0f
            for(i in 0..3*hz){
                val t=i*dt
                val tick=i*rate/hz
                val fresh=tick!=last
                val measured=if(t<1f).0015f*(if(tick%2==0)1f else -1f) else .52f*(tick.toFloat()/rate-1f).coerceIn(0f,1f)
                val j=f.update(dt,fresh,if(fresh)hand(measured) else null,0f)!!
                val v=j[1].x
                if(t in .25f.. .97f){jitter.add(measured);smooth.add(v)}
                if(t in 1.2f..1.97f){raw.add(measured-x-.52f*dt);cooked.add(v-y-.52f*dt)}
                if(t>=2f)maxStop=max(maxStop,v-.52f)
                if(t>2.10f)check(abs(v-.52f)<.001f)
                x=measured;y=v;last=tick
            }
            println("$rate -> $hz Hz, still RMS %.2f -> %.2f mm, travel step RMS %.2f -> %.2f mm, overshoot %.2f mm".format(rms(jitter),rms(smooth),rms(raw),rms(cooked),maxStop*1000))
            check(rms(smooth)<rms(jitter) && rms(cooked)<rms(raw) && maxStop<.009)
        }
    }
    val h=HandMotion()
    fun sample(d:Float) = h.update(1/90f,true,hand(.1f,d),if(d<.039f).9f else 0f)
    sample(.015f);check(!h.pinch.pressed)
    sample(.075f);sample(.02f);check(h.pinch.pressed)
    repeat(40){sample(if(it%2==0).038f else .035f);check(h.pinch.held && !h.pinch.pressed)}
    repeat(4){h.update(1/90f,true,null,0f);check(!h.valid && !h.pinch.released)}
    sample(.021f);check(h.pinch.held && !h.pinch.pressed)
    sample(.08f);check(!h.pinch.released)
    sample(.079f);check(h.pinch.released)
    sample(.02f);check(h.pinch.pressed)
    repeat(15){h.update(1/90f,false,null,-1f);check(!h.pinch.released)}
    check(!h.valid && !h.pinch.held)
    sample(.014f);check(!h.pinch.pressed)
    sample(.07f);sample(.015f);check(h.pinch.pressed)
    repeat(14){h.update(1/90f,false,null,-1f)}
    check(!h.valid && !h.pinch.resumeHold())
    sample(.016f)
    check(!h.pinch.held && !h.pinch.pressed)
    check(h.pinch.resumeHold() && h.pinch.held && !h.pinch.pressed)
    sample(.08f);check(!h.pinch.released)
    sample(.08f);check(h.pinch.released && !h.pinch.resumeHold())
    sample(.015f);check(h.pinch.pressed)
    repeat(14){h.update(1/90f,false,null,-1f)}
    sample(.08f);check(!h.pinch.resumeHold() && !h.pinch.released)
    println("156 ms gap: same closed owner resumes without a press, open hand does not release")
    println("Pinch rearm, hold, opening, occlusion and loss OK")
}
