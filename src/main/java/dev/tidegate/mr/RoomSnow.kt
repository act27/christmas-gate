package dev.tidegate.mr

import kotlin.math.*
import kotlin.random.Random

/** A fixed pool of world-space flakes. Units are metres and seconds.
 * Each cell holds xyz, white RGBA and atlas UV for four corners. */
internal class RoomSnow(val count:Int=2210) {
    companion object {
        const val STRIDE=9
        const val FADE=1.05f
        const val ABOVE=3.05f
        const val CLEARANCE=.0015f
        private const val WAVE=2048
        private val wave=FloatArray(WAVE){sin(it*2*PI/WAVE).toFloat()}
        private fun smooth(t:Float):Float {
            val u=t.coerceIn(0f,1f)
            return u*u*(3-2*u)
        }
    }
    private class Flake(rng:Random) {
        var last=-1f
        var landed=Float.MAX_VALUE
        val radius=sqrt(1.05f*1.05f+rng.nextFloat()*(4.7f*4.7f-1.05f*1.05f))
        val yaw=rng.nextFloat()*6.283185f
        val x=radius*sin(yaw)
        val z=1.65f+radius*cos(yaw)
        val waveId=rng.nextInt(WAVE)
        val speed=.72f+rng.nextFloat()*.38f
        val delay=rng.nextFloat()*5.85f
        val style=when(rng.nextInt(100)){
            in 0..35->0
            in 36..62->1
            else->rng.nextInt(2,8)
        }
        val opacity=if(style<2).54f+.37f*rng.nextFloat() else .97f
        val rotation=rng.nextFloat()*6.283185f
        val tilt=(rng.nextFloat()-.5f)*1.1f
        val halfWidth=.5f*min(1.5f,radius*.51f)*128/110*when(style){
            0->.006f+.011f*rng.nextFloat()
            1->.012f+.015f*rng.nextFloat()
            else->.024f+.0188f*rng.nextFloat()
        }
    }
    private val rng=Random(241224)
    private val flakes=Array(count){Flake(rng)}.apply{sortByDescending{it.radius}}
    val vertices=FloatArray(count*4*STRIDE)
    private val airborne=FloatArray(count*12)
    private val flat=FloatArray(count*8)
    init {
        for((i,f) in flakes.withIndex()){
            val co=cos(f.rotation);val si=sin(f.rotation)
            val c=cos(f.yaw);val s=sin(f.yaw)
            repeat(4){j->
                val a=if(j==1 || j==2)1f else -1f
                val b=if(j>=2)1f else -1f
                val u=f.halfWidth*(a*co-b*si)
                val v=f.halfWidth*(a*si+b*co)
                val k=i*4+j
                airborne[k*3]=c*u+s*v*sin(f.tilt)
                airborne[k*3+1]=v*cos(f.tilt)
                airborne[k*3+2]=-s*u+c*v*sin(f.tilt)
                flat[k*2]=c*u-s*v
                flat[k*2+1]=-s*u-c*v
                val p=k*STRIDE
                vertices[p+3]=1f;vertices[p+4]=1f;vertices[p+5]=1f
                vertices[p+7]=(f.style%4+.5f+a*.49f)/4
                // RawMesh v=0 starts at the bottom of the imported glTF texture.
                vertices[p+8]=1f-(f.style/4+.5f-b*.49f)/2
            }
        }
    }
    fun update(seconds:Double,floor:Float,pack:Snowpack?=null) {
        val bottom=floor+CLEARANCE
        for(i in flakes.indices){
            val f=flakes[i]
            val t=seconds-f.delay
            val flight=(ABOVE-bottom)/f.speed
            val age=if(t<0)0f else (t%(flight+FADE)).toFloat()
            val remainingTime=max(0f,flight-age)
            // Freeze the horizontal wind when the flake first reaches a pile.
            if(age<f.last || age<flight-.24f)f.landed=flight
            f.last=age
            if(pack!=null && remainingTime<.21f && age<f.landed){
                val at=(age*310).toInt()+f.waveId
                val px=f.x+.128f*wave[at and (WAVE-1)]+.035f*wave[(at*3) and (WAVE-1)]
                val pz=f.z-1.65f+.092f*wave[(at+519) and (WAVE-1)]
                if(remainingTime*f.speed<=pack.height(px,pz))f.landed=age
            }
            val fall=if(pack==null)min(age,flight) else min(age,min(flight,f.landed))
            val remaining=remainingTime*f.speed
            // Sample wind at the time of impact. A resting flake must not
            // slide across the room while its opacity approaches zero.
            val w=(fall*310).toInt()+f.waveId
            val x=f.x+.128f*wave[w and (WAVE-1)]+.035f*wave[(w*3) and (WAVE-1)]
            val z=f.z+.092f*wave[(w+519) and (WAVE-1)]
            val surface=if(pack!=null && remaining<.32f)pack.height(x,z-1.65f) else 0f
            val y=bottom+max(surface,remaining)
            val upright=smooth((remaining-surface)/.16f)
            val laid=1f-upright
            val alpha=if(t<0)0f else f.opacity*smooth(age/.18f)*(1f-smooth((age-flight)/FADE))
            for(k in i*4 until i*4+4){
                val p=k*STRIDE
                vertices[p]=x+airborne[k*3]*upright+flat[k*2]*laid
                vertices[p+1]=max(bottom,y+airborne[k*3+1]*upright)
                vertices[p+2]=z+airborne[k*3+2]*upright+flat[k*2+1]*laid
                vertices[p+6]=alpha
            }
        }
    }
}
