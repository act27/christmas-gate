package dev.tidegate.mr

import kotlin.math.*

/** The Snowbell globe in millimetres. Only active while the pile is moving. */
internal class Hopper {
    class Ball(i:Int) {
        private val a=i*2f*PI.toFloat()/7+(if(i<7)0f else .42f)
        var x=sin(a)*86;var y=if(i<7)-52f else 27f;var z=cos(a)*86
        var vx=0f;var vy=0f;var vz=0f
        var roll=.75f*sin(i*7.5f);var pitch=cos(i*1.6f)*.55f
        val kick=720+sin(i*13.43f)*340
    }
    val balls=Array(14){Ball(it)}
    private var motion=0f
    val resting get()=motion<=0f
    init {repeat(100){simulate(1f/120,0f)}}
    fun advance(dt:Float,impulse:Float):Boolean{
        if(impulse>0f)motion=1.35f
        if(resting)return false
        motion-=dt
        val steps=max(1,ceil(dt*100).toInt())
        repeat(steps){simulate(dt/steps,if(it==0)impulse else 0f)}
        return true
    }
    private fun simulate(dt:Float,impulse:Float){
        for(p in balls){
            p.vx+=p.z*impulse*6;p.vz-=p.x*impulse*6
            p.vy+=impulse*p.kick-dt*2570
            val speed=sqrt(p.vx*p.vx+p.vy*p.vy+p.vz*p.vz)
            val drag=min(1-.86f*dt,960f/max(1f,speed))
            p.vx*=drag;p.vy*=drag;p.vz*=drag
            p.x+=dt*p.vx;p.y+=dt*p.vy;p.z+=dt*p.vz
        }
        repeat(3){
            for(i in balls.indices){
                val p=balls[i]
                for(j in 0 until i){
                    val b=balls[j]
                    val x=p.x-b.x;val y=p.y-b.y;val z=p.z-b.z
                    val d2=x*x+y*y+z*z
                    if(d2>=72*72 || d2<1e-8f)continue
                    val amt=36f/sqrt(d2)-.5f
                    p.x+=x*amt;p.y+=y*amt;p.z+=z*amt
                    b.x-=x*amt;b.y-=y*amt;b.z-=z*amt
                    val kick=.67f*max(0f,x*(b.vx-p.vx)+y*(b.vy-p.vy)+z*(b.vz-p.vz))/d2
                    p.vx+=kick*x;p.vy+=kick*y;p.vz+=kick*z
                    b.vx-=kick*x;b.vy-=kick*y;b.vz-=kick*z
                }
            }
            // Project after all pair contacts. A later pair can move the
            // first ball back through the glass if we clamp inside the loop.
            for(p in balls){
                val d2=p.x*p.x+p.y*p.y+p.z*p.z
                if(d2>109*109){
                    val s=109f/sqrt(d2)
                    p.x*=s;p.y*=s;p.z*=s
                    val bounce=1.46f*max(0f,p.x*p.vx+p.y*p.vy+p.z*p.vz)/(109*109)
                    p.vx=(p.vx-p.x*bounce)*.93f
                    p.vy=(p.vy-p.y*bounce)*.93f
                    p.vz=(p.vz-p.z*bounce)*.93f
                }
                if(p.y< -69f || p.y>61f){
                    p.y=p.y.coerceIn(-69f,61f)
                    if(p.y*p.vy>0f)p.vy*=-.41f
                    p.vx*=.94f;p.vz*=.94f
                }
            }
        }
        for(p in balls){p.pitch+=p.vz*dt*.009f;p.roll-=p.vx*dt*.009f}
    }
}
