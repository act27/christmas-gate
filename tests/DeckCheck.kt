package dev.tidegate.mr
import kotlin.random.Random
fun main(){
    val count=15
    val orders=mutableSetOf<List<Int>>()
    for(seed in 0..99){
        val deck=GiftDeck(count,Random(seed))
        var last=-1
        repeat(100){
            val gifts=List(count){deck.draw()}
            check(gifts.first()!=last)
            check(gifts.toSet()==(0 until count).toSet())
            orders.add(gifts)
            last=gifts.last()
        }
    }
    check(orders.size>9000)
    val probe=GiftDeck(count,Random(202612))
    println("100 seeds x 100 rounds = 150000 draws, 15 distinct gifts per round, no consecutive repeats")
    println("probe order "+List(count){probe.draw()})
}
