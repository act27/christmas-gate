package dev.tidegate.mr

import dev.tidegate.mr.ReleaseHints.Kind.*

fun main(){
    val hints=ReleaseHints()
    fun checkSign(box:Float=-1f,egg:Float=-1f,want:ReleaseHints.Kind?=null){
        val seen=hints.update(box,egg)
        check(seen==want){"Holding box=$box, egg=$egg, expected $want, got $seen"}
    }
    checkSign()
    // The same sign staying up, even past five seconds, only counts once.
    repeat(600){checkSign(box=it/90f,want=BOX)}
    checkSign()
    checkSign(box=0f,want=BOX)
    checkSign()
    checkSign(egg=0f,want=EGG)
    checkSign(egg=.45f,want=EGG)
    checkSign()
    for(t in listOf(0f,.1f,4.99f,5f))checkSign(box=t)
    checkSign(box=5.01f,want=BOX)
    checkSign(box=7f,want=BOX)
    checkSign()
    // An interrupted grab, or the other hand holding something new, starts fresh.
    checkSign(egg=4.8f)
    checkSign()
    checkSign(egg=.3f)
    checkSign(egg=5f)
    checkSign(egg=5.01f,want=EGG)
    checkSign(box=1f,egg=6f,want=EGG)
    checkSign(box=1.1f)
    checkSign(box=5.1f,want=BOX)
    checkSign()
    check(ReleaseHints().update(-1f,0f)==EGG)
    println("Three shared hints per session, strict >5s reminders, interruption, overlap and restart OK")
}
