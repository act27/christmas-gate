package dev.tidegate.mr

import kotlin.math.*

/** Coordinates in metres relative to the Stage floor beneath the initial viewer.
 * A fine central grid covers the interaction area. Outer cells grow toward the room edge. */
internal class Snowpack {
    companion object {
        const val N=193
        const val MID=N/2
        const val STEP=.024f
        const val CAP=.055f
        const val PILE=.135f
        private const val CORE=80
        private const val EDGE=.0115f
        val axis=FloatArray(N){i->
            val d=abs(i-MID)
            val k=max(0,d-CORE)
            (d*STEP+EDGE*k*k)*if(i<MID)-1 else 1
        }
        fun cell(x:Float):Float{
            val a=abs(x)
            val d=if(a<=CORE*STEP)a/STEP else CORE+(sqrt(STEP*STEP+4*EDGE*(a-CORE*STEP))-STEP)/(2*EDGE)
            return (MID+if(x<0)-d else d).coerceIn(0f,N-1f)
        }
    }
    class Scoop {
        var x=0f;var y=0f;var z=0f
        var mass=0f
        var palm=false
        var missed=1f
        var armed=true
        var falling=false
        var velocity=0f
        var contact=false
        val occupied get()=contact || (mass>0 && !falling)
        val radius get()=cbrt(mass*STEP*STEP*.25f)
    }
    val scoops=Array(2){Scoop()}
    val h=FloatArray(N*N)
    val drift=FloatArray(h.size)
    val grain=FloatArray(h.size)
    val border=FloatArray(h.size)

    var dirty=false
    private var last=0f
    private var settling=0f
    private var relaxTime=0f
    private val ids=IntArray(h.size)
    private val weights=FloatArray(h.size)
    init {
        val rng=kotlin.random.Random(1225)
        for(i in h.indices){
            val x=axis[i%N];val z=axis[i/N]
            val noise=.48f*sin(4.3f*x+sin(z*3))+.33f*sin(7.1f*z-3*x)+.19f*cos(15*x+9*z)
            drift[i]=1+.26f*noise+.05f*cos(20*x+sin(18*z)*2)+.07f*(rng.nextFloat()-.5f)
            grain[i]=rng.nextFloat()
            border[i]=ramp(hypot(x,z)+.14f*noise,4.83f,3.45f)
        }
    }
    fun height(x:Float,z:Float):Float{
        val u=cell(x);val v=cell(z)
        val a=min(N-2,u.toInt());val b=min(N-2,v.toInt())
        val i=b*N+a
        return (h[i]*(a+1-u)+h[i+1]*(u-a))*(b+1-v)+(h[i+N]*(a+1-u)+h[i+N+1]*(u-a))*(v-b)
    }
    // Continuous deposition from the storm. Fresh snow also gradually fills
    // furrows. Local mounds are kept even after undisturbed snow reaches its cap.
    fun snowfall(age:Float){
        if(age<=last || age-last<.16f)return
        val layer=(age-last)*.00061f
        last=age
        for(i in h.indices){
            val limit=CAP*drift[i]*border[i]
            if(h[i]<limit){
                h[i]=min(limit,h[i]+layer*drift[i]*border[i])
                dirty=true
            }
        }
    }
    private inline fun around(x:Float,z:Float,r:Float,visit:(Int,Float,Float,Float)->Unit){
        val lo=cell(x-r).toInt()
        val hi=ceil(cell(x+r)).toInt()
        for(b in cell(z-r).toInt()..ceil(cell(z+r)).toInt()){
            val dz=axis[b]-z
            for(a in lo..hi){
                val dx=axis[a]-x
                val d2=dx*dx+dz*dz
                if(d2<r*r)visit(b*N+a,dx,dz,d2)
            }
        }
    }
    // Scatter brushed snow along the leading lip, or dropped snow into a mound.
    private fun deposit(x:Float,z:Float,amount:Float,r:Float=0f,ux:Float=0f,uz:Float=0f){
        if(amount<=0f)return
        var left=amount
        for(pass in 0..3){
            val reach=if(pass==0)r+.078f else if(pass==1).19f else if(pass==2).37f else 1f
            var n=0;var total=0f
            around(x,z,reach){i,dx,dz,d2->
                if(h[i]<PILE && d2>=r*r){
                    val w=(reach-sqrt(d2))*(1f+.82f*(dx*ux+dz*uz)/reach)
                    ids[n]=i;weights[n++]=w;total+=w
                }
            }
            if(total>0f){
                val each=left/total
                for(j in 0 until n){
                    val i=ids[j]
                    val add=min(PILE-h[i],each*weights[j])
                    h[i]+=add;left-=add
                }
            }
            if(left<.000001f)break
        }
        dirty=true;settling=.44f
    }
    private fun brush(x:Float,y:Float,z:Float,ux:Float,uz:Float,scoop:Boolean):Float{
        val radius=if(scoop).098f else .066f
        var moved=0f
        around(x,z,radius){i,_,_,d2->
            val q=1f-d2/(radius*radius)
            val cut=if(scoop)min(.041f,h[i]) else max(0f,h[i]-max(.0005f,y-.030f))
            val take=cut*q*q
            h[i]-=take;moved+=take
        }
        if(moved>0){
            dirty=true;settling=.44f
            if(!scoop)deposit(x,z,moved,radius*.83f,ux,uz)
        }
        return moved
    }
    private fun release(s:Scoop){
        if(s.mass>0f && !s.falling){s.falling=true;s.velocity=-.06f}
        s.contact=false;s.armed=false
    }
    fun missing(index:Int,dt:Float){
        val s=scoops[index]
        s.missed+=dt;s.contact=false
        if(s.missed>.115f){
            release(s)
            s.armed=true
        }
    }
    fun hand(index:Int,dt:Float,x:Float,y:Float,z:Float,pinch:Boolean,press:Boolean,palmUp:Boolean){
        val s=scoops[index]
        if(s.falling)return
        s.contact=false
        if(!pinch && !palmUp)s.armed=true
        if(y !in -.075f..2.65f || !x.isFinite() || !z.isFinite() || hypot(x,z)>4.25f){
            release(s);s.missed=1f;return
        }
        val dx=x-s.x;val dz=z-s.z
        val dist=hypot(dx,dz)
        val continuous=s.missed==0f && dist<.18f && abs(y-s.y)<.21f
        if(s.mass>0f){
            if((!s.palm && !pinch) || (s.palm && !palmUp && !pinch) || dist>.32f || abs(y-s.y)>.36f){
                release(s);return
            }
        }else{
            val depth=height(x,z)
            val grab=(press && pinch) || (palmUp && s.armed)
            if(grab && y<=max(.012f,depth)+.085f){
                s.mass=brush(x,0f,z,0f,0f,true)
                s.palm=palmUp && !pinch
                if(s.mass>0f)s.armed=false
            }
            if(s.mass==0f && y<=PILE+.032f){
                s.contact=y<=depth+.038f
                val steps=if(continuous)max(1,ceil(dist/.023f).toInt()) else 1
                val scale=if(continuous)1f/max(.012f,dist) else 0f
                for(j in steps-1 downTo 0){
                    val t=j.toFloat()/steps
                    brush(x-dx*t,y-(y-s.y)*t,z-dz*t,dx*scale,dz*scale,false)
                }
            }
        }
        s.x=x;s.y=y;s.z=z;s.missed=0f
    }
    fun advance(dt:Float){
        for(s in scoops)if(s.falling){
            s.y+=dt*(s.velocity-4.905f*dt);s.velocity-=9.81f*dt
            if(s.y<=height(s.x,s.z)+s.radius*.65f){
                deposit(s.x,s.z,s.mass);s.mass=0f;s.falling=false;s.missed=1f
            }
        }
        if(settling<=0f)return
        relaxTime+=dt
        if(relaxTime<.028f)return
        settling-=relaxTime
        val gain=min(.38f,relaxTime*16f)
        relaxTime=0f
        for(i in h.indices){
            if(i%N<N-1)slide(i,i+1,gain)
            if(i<h.size-N)slide(i,i+N,gain)
        }
        dirty=true
    }
    private fun slide(a:Int,b:Int,gain:Float){
        val delta=h[a]-h[b]
        if(abs(delta)<.017f)return
        val transfer=(delta-.017f*sign(delta))*gain
        h[a]-=transfer;h[b]+=transfer
    }
}
