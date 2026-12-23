package dev.tidegate.mr

import kotlin.math.*

fun main(){
    val dt=1f/90
    val hopper=Hopper()
    check(!hopper.advance(dt,0f))
    val rest=hopper.balls.map{it.y}
    var lift=0f
    repeat(1800){i->
        val kick=when(i%180){0->.74f;13->.39f;26->.64f;else->0f}
        hopper.advance(dt,kick)
        hopper.balls.forEachIndexed{j,p->
            check(p.y in -69.01f..61.01f && p.x*p.x+p.y*p.y+p.z*p.z<109.01f*109.01f)
            if(i<140)lift=max(lift,p.y-rest[j])
        }
    }
    check(lift>35f && hopper.resting)
    println("14 spheres, 10 turns, peak rise $lift mm, settled")
    val sand=Sand()
    fun total()=sand.h.sumOf{it.toDouble()}+sand.hands.sumOf{it.load.toDouble()}+(0 until sand.count).sumOf{sand.air[it].mass.toDouble()}
    val start=total()
    val original=sand.h.copyOf()
    check(!sand.touch(0,dt,0f,.2f,0f,false,false))
    check(!sand.touch(1,dt,.24f,.02f,.0f,false,false))
    check(sand.h.contentEquals(original))
    repeat(52){i->
        for(j in 0..1){
            val side=if(j==0)-1 else 1
            check(sand.touch(j,dt,side*(.208f-i*.007f),.041f,side*.058f,false,false))
        }
        sand.advance(dt)
    }
    check(sand.h.min()<.05f && sand.h.max()>.087f)
    for(j in 0..1){
        sand.touch(j,dt,j*.1f,.070f,0f,true,true)
        check(sand.hands[j].load>0f)
    }
    val before=sand.hands[0].load
    repeat(17){i->
        sand.touch(0,dt,0f,.07f+i*.011f,0f,true,false)
        sand.missing(1,dt)
        sand.advance(dt)
    }
    check(sand.hands[0].load in .001f..<before && sand.hands[1].load==0f && sand.count>0)
    sand.touch(0,dt,0f,.24f,0f,false,false)
    repeat(140){sand.advance(dt)}
    check(sand.hands.all{it.load==0f} && sand.count==0)
    check(sand.h.all{it in Sand.LOW..Sand.HIGH})
    check(abs(total()-start)<.002)
    sand.changed=false
    sand.advance(dt)
    check(!sand.changed)
    println("hover, outside, two-hand strokes, scoop, hand loss, trickle, release, settle OK. Mass error = ${abs(total()-start)/start}")
}
