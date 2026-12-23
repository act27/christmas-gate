package dev.tidegate.mr

import kotlin.math.*

fun main(){
    val n=60
    val snow=RoomSnow(n)
    val stride=RoomSnow.STRIDE
    val v=snow.vertices
    for(floor in listOf(-.78f,-1.52f,-1.93f)){
        val bottom=floor+RoomSnow.CLEARANCE
        val old=v.copyOf()
        var fading=0
        var landed=0
        var resets=0
        var peak=0f
        for(frame in 0..(60*30)){
            val seconds=frame/60.0
            snow.update(seconds,floor)
            for(k in 0 until n*4){
                val p=k*stride
                check(v[p+1]>=bottom && v[p+6] in 0f..1f)
                if(frame>0 && old[p+1]==bottom && v[p+1]==bottom){
                    check(old[p]==v[p] && old[p+2]==v[p+2] && old[p+6]>=v[p+6])
                    if(old[p+6]>v[p+6])fading++
                }
                if(frame>0 && old[p+1]>bottom && v[p+1]==bottom)landed++
                if(frame>0 && old[p+1]==bottom && v[p+1]>bottom){
                    check(old[p+6]<.003f && v[p+6]<.033f)
                    resets++
                }
                if(k%4==0){
                    val width=sqrt((v[p]-v[p+stride]).pow(2)+(v[p+1]-v[p+1+stride]).pow(2)+(v[p+2]-v[p+2+stride]).pow(2))
                    peak=max(peak,width)
                }
            }
            v.copyInto(old)
        }
        check(peak<=.0428f*1.5f*128/110+.0001f)
        check(landed>=n*4 && fading>=n*4*55 && resets>=n*4)
        println("Floor $floor, landings ${landed/4}, stationary fading corner samples $fading, max quad width $peak m, no penetration")
    }
}
