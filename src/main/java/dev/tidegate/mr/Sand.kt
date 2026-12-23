package dev.tidegate.mr

import kotlin.math.*
import kotlin.random.Random

/** Snowbell tray coordinates, in metres. Each cell stores a column of sand. */
internal class Sand {
    companion object {
        const val X=.212f
        const val Z=.142f
        const val NX=81
        const val NZ=55
        const val DX=2*X/(NX-1)
        const val DZ=2*Z/(NZ-1)
        const val LOW=.017f
        const val HIGH=.097f
        const val LIMIT=144
    }
    private val random=Random(2412)
    val h=FloatArray(NX*NZ)
    val grit=FloatArray(h.size)
    var changed=true
    init {
        for(i in h.indices){
            val x=i%NX*DX-X
            val z=i/NX*DZ-Z
            h[i]=.076f+.0015f*sin(37*x+10*z)*cos(26*z)+.0008f*cos(73*z+12*sin(6*x))+.0005f*(random.nextFloat()-.5f)
            grit[i]=(.90f+.20f*random.nextFloat())*(1-.45f*exp(-min(X-abs(x),Z-abs(z))/.009f))
        }
    }

    class Hand {
        var x=0f; var y=0f; var z=0f
        var load=0f; var stream=0f; var miss=1f
    }
    class Grain {
        var x=0f; var y=0f; var z=0f
        var vx=0f; var vy=0f; var vz=0f; var mass=0f
    }
    val hands=Array(2){Hand()}
    val air=Array(LIMIT){Grain()}
    var count=0;private set
    private val ids=IntArray(h.size)
    private val weights=FloatArray(h.size)
    private var settling=0f
    fun height(x:Float,z:Float):Float {
        val u=((x+X)/DX).coerceIn(0f,NX-1f)
        val v=((z+Z)/DZ).coerceIn(0f,NZ-1f)
        val a=min(u.toInt(),NX-2);val b=min(v.toInt(),NZ-2)
        val i=a+b*NX
        return (h[i]*(a+1-u)+h[i+1]*(u-a))*(b+1-v)+(h[i+NX]*(a+1-u)+h[i+NX+1]*(u-a))*(v-b)
    }

    private inline fun near(x:Float,z:Float,r:Float,visit:(Int,Float,Float)->Unit){
        val x0=max(0,ceil((x+X-r)/DX).toInt())
        val x1=min(NX-1,((x+X+r)/DX).toInt())
        val z0=max(0,ceil((z+Z-r)/DZ).toInt())
        val z1=min(NZ-1,((z+Z+r)/DZ).toInt())
        for(j in z0..z1)for(i in x0..x1)visit(j*NX+i,i*DX-X-x,j*DZ-Z-z)
    }
    // Deposit into a ridge in the direction of the stroke. Spread excess
    // locally first, so brushing against a wall never deletes sand.
    private fun pour(x:Float,z:Float,m:Float,r:Float=0f,ux:Float=0f,uz:Float=0f){
        val radius=if(r>0f)r+.019f else .014f
        var n=0;var sum=0f
        near(x,z,radius){i,a,b->
            val d=sqrt(a*a+b*b)
            if(d<radius && d>=r && h[i]<HIGH){
                val w=(radius-d)*(1+.8f*(a*ux+b*uz)/radius)
                ids[n]=i;weights[n++]=w;sum+=w
            }
        }
        var extra=m
        for(j in 0 until n){
            val i=ids[j]
            val add=min(HIGH-h[i],m*weights[j]/sum)
            h[i]+=add;extra-=add
        }
        for(pass in 0..1){
            if(extra<=1e-7f)break
            val reach=if(pass==0)radius+.028f else 1f
            n=0;var room=0f
            near(x,z,reach){i,a,b->
                val d=a*a+b*b
                if(d>=r*r && d<=reach*reach && h[i]<HIGH){ids[n++]=i;room+=HIGH-h[i]}
            }
            if(room>0f){
                val f=min(1f,extra/room)
                for(j in 0 until n){val i=ids[j];h[i]+=(HIGH-h[i])*f}
                extra-=room*f
            }
        }
        changed=true;settling=.55f
    }
    private fun eject(x:Float,y:Float,z:Float,m:Float,number:Int,vx:Float,vy:Float,vz:Float,r:Float){
        val total=min(number,LIMIT-count)
        if(total==0)return pour(x,z,m)
        repeat(total){
            val a=random.nextFloat()*6.283185f;val d=random.nextFloat()*r
            val p=air[count++]
            p.x=(x+d*cos(a)).coerceIn(-X,X);p.y=y+random.nextFloat()*.009f
            p.z=(z+d*sin(a)).coerceIn(-Z,Z)
            p.vx=vx+cos(a)*random.nextFloat()*.14f;p.vz=vz+sin(a)*random.nextFloat()*.14f
            p.vy=vy+random.nextFloat()*.19f;p.mass=m/total
        }
        changed=true
    }
    private fun brush(hand:Hand,x:Float,y:Float,z:Float,ux:Float,uz:Float,grab:Boolean){
        val r=if(grab).045f else (.021f+(.076f-y)*.36f).coerceIn(.021f,.039f)
        val speed=hypot(ux,uz)
        val contact=height(x,z)
        var moved=0f
        near(x,z,r){i,a,b->
            val q=(a*a+b*b)/(r*r)
            if(q<1){
                val depth=if(grab).020f else max(0f,h[i]-max(LOW,y-.005f))
                val take=min(h[i]-LOW,depth*(1-q)*(1-q))
                h[i]-=take;moved+=take
            }
        }
        if(moved<1e-8f)return
        changed=true;settling=.55f
        if(grab){hand.load+=moved;return}
        if(speed>.055f && moved>.015f){
            val splash=moved*.043f
            eject(x,contact,z,splash,min(9,ceil(moved*9).toInt()),ux*.55f,.27f,uz*.55f,.013f)
            moved-=splash
        }
        pour(x,z,moved,r,ux/max(.1f,speed),uz/max(.1f,speed))
    }
    private fun release(s:Hand){
        if(s.load>0f)eject(s.x,s.y,s.z,s.load,70,0f,-.07f,0f,.018f)
        s.load=0f;s.stream=0f
    }
    fun missing(index:Int,dt:Float){
        val s=hands[index]
        s.miss+=dt
        if(s.miss>.095f)release(s)
    }
    // Press comes from the same fresh open -> closed latch as the gifts.
    // Never draw a stroke across an interruption, teleport or absent hand.
    fun touch(index:Int,dt:Float,x:Float,y:Float,z:Float,closed:Boolean,press:Boolean):Boolean{
        val s=hands[index]
        val inside=abs(x)<X && abs(z)<Z && y in -.025f.. .53f
        val dx=x-s.x;val dz=z-s.z;val dy=y-s.y;val d=hypot(dx,dz)
        val continuous=s.miss==0f && d<.090f && abs(dy)<.105f
        if(!inside || !closed || (!continuous && hypot(d,dy)>.105f))release(s)
        if(!inside){s.miss=1f;return false}
        if(y<HIGH+.006f){
            if(press && closed && y<=height(x,z)+.012f)brush(s,x,y,z,0f,0f,true)
            val steps=if(continuous)max(1,ceil(d/.012f).toInt()) else 1
            val t=max(.001f,max(dt,d/.8f))
            for(i in steps-1 downTo 0){
                val f=i.toFloat()/steps
                brush(s,x-dx*f,y-dy*f,z-dz*f,if(continuous)dx/t else 0f,if(continuous)dz/t else 0f,false)
            }
        }
        s.x=x;s.y=y;s.z=z;s.miss=0f
        if(s.load>0f){
            changed=true
            if(y>height(x,z)+.014f){
                s.stream+=dt
                if(s.stream>=.012f){
                    val m=min(s.load,s.stream*.57f)
                    eject(x,y-.005f,z,m,ceil(s.stream*210).toInt(),0f,-.1f,0f,.012f)
                    s.load-=m;s.stream=0f
                }
            }
        }
        return y<HIGH+.006f || s.load>0f
    }
    private fun slide(a:Int,b:Int,limit:Float,k:Float){
        val diff=h[a]-h[b]
        if(abs(diff)<=limit)return
        val transfer=(if(diff>0f)diff-limit else diff+limit)*k
        h[a]-=transfer;h[b]+=transfer
    }
    fun advance(dt:Float){
        if(count>0)changed=true
        for(i in count-1 downTo 0){
            val p=air[i]
            p.x+=p.vx*dt;p.z+=p.vz*dt;p.y+=(p.vy-4.905f*dt)*dt;p.vy-=9.81f*dt
            if(abs(p.x)>X-.004f){p.x=p.x.coerceIn(-X+.004f,X-.004f);p.vx*=-.28f}
            if(abs(p.z)>Z-.004f){p.z=p.z.coerceIn(-Z+.004f,Z-.004f);p.vz*=-.28f}
            if(p.y<=height(p.x,p.z)){
                pour(p.x,p.z,p.mass)
                air[i]=air[--count];air[count]=p
            }
        }
        if(settling<=0f)return
        val k=min(.46f,dt*28)
        for(i in h.indices){
            if(i%NX<NX-1)slide(i,i+1,DX*.66f,k)
            if(i<h.size-NX)slide(i,i+NX,DZ*.66f,k)
        }
        changed=true;settling-=dt
    }
}
