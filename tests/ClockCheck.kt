package dev.tidegate.mr
fun main(){
    val wall=listOf(0,16,41,47,71,91,97,127,135,210,420,3600)
    val cues=listOf(0,35,66,80,120,144,158,195,210,210,210,210)
    wall.forEachIndexed{i,t->check(ShowClock.cue(t.toFloat())==cues[i].toFloat())}
    var prev=0f
    for(i in 0..90*480){
        val cue=ShowClock.cue(i/90f)
        check(cue in prev..210f)
        if(i>=135*90)check(cue==210f)
        prev=cue
    }
    println("Clock monotonic, two gift windows, snow at 97s, table persists past both music loops")
}
