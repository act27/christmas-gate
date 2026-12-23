package dev.tidegate.mr

import kotlin.random.Random

/** A draw happens on release of a closed box, never on lock or pickup.
 * Acts and music loops do not interrupt a round. */
internal class GiftDeck(count:Int,private val random:Random=Random.Default){
    private val order=IntArray(count){it}
    private var next=count
    private var last=-1
    init{require(count>0)}
    fun draw():Int{
        if(next==order.size){
            order.shuffle(random)
            if(order.size>1 && order[0]==last){
                val other=random.nextInt(1,order.size)
                order[0]=order[other]
                order[other]=last
            }
            next=0
        }
        last=order[next++]
        return last
    }
}
