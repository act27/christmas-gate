package dev.tidegate.mr

import kotlin.math.abs

fun main(){
    val p=Snowpack()
    val dt=1/60f
    fun total()=p.h.sumOf{it.toDouble()}+p.scoops.sumOf{it.mass.toDouble()}
    check(p.h.all{it==0f})
    p.snowfall(10f)
    val thin=p.height(0f,0f)
    p.snowfall(50f)
    val thick=p.height(0f,0f)
    p.snowfall(120f)
    val full=p.height(0f,0f)
    p.snowfall(600f)
    check(thin>0f && thin<thick && thick<full && full==p.height(0f,0f))
    check(full in .04f.. .075f && p.height(5f,5f)==0f)
    for(i in Snowpack.axis.indices)check(abs(Snowpack.cell(Snowpack.axis[i])-i)<.001f)
    val baseline=total()
    p.hand(0,dt,0f,.3f,0f,true,true,false)
    check(!p.scoops[0].occupied && total()==baseline)
    for(i in -12..12){
        p.hand(0,dt,i*.024f,.018f,0f,false,false,false)
        p.advance(dt)
    }
    check(p.scoops[0].contact)
    val low=p.height(0f,0f)
    val peak=p.h.max()
    check(low<full*.55f && peak>full && abs(total()-baseline)<.0005)
    p.hand(0,dt,.288f,.045f,0f,true,true,false)
    p.missing(1,.5f)
    p.hand(1,dt,-.24f,.045f,.17f,false,false,true)
    check(p.scoops.all{it.occupied && it.radius>.01f} && p.scoops[1].palm)
    check(abs(total()-baseline)<.0005)
    for(i in 1..15){
        p.hand(0,dt,.288f,.045f+i*.04f,-i*.025f,true,false,false)
        p.hand(1,dt,-.24f,.045f+i*.04f,.17f+i*.016f,false,false,true)
        p.advance(dt)
    }
    val landing=p.height(.288f,-.375f)
    p.hand(0,dt,.288f,.645f,-.375f,false,false,false)
    p.hand(1,dt,-.24f,.645f,.41f,false,false,false)
    check(p.scoops.all{it.falling && !it.occupied})
    repeat(70){p.advance(dt)}
    check(p.scoops.all{it.mass==0f && !it.falling})
    check(p.height(.288f,-.375f)>landing)
    check(abs(total()-baseline)<.0005)
    p.hand(1,dt,-.55f,.04f,0f,true,true,false)
    p.hand(1,dt,-.55f,.25f,0f,true,false,false)
    p.missing(1,.06f)
    check(p.scoops[1].occupied)
    p.missing(1,.07f)
    check(p.scoops[1].falling)
    repeat(40){p.advance(dt)}
    check(abs(total()-baseline)<.0005 && p.h.all{it in 0f..Snowpack.PILE})
    val cut=p.height(0f,0f)
    p.snowfall(625f)
    check(p.height(0f,0f)>cut)
    println("Growth $thin -> $thick -> $full, cut $low, pile $peak, refill ${p.height(0f,0f)} metres. Both scoops, release, tracking loss, height limits and conservation passed.")
}
