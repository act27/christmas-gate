package dev.tidegate.mr

/** One shared lesson for opening parcels and capsules in a single play session. */
internal class ReleaseHints {
    enum class Kind { BOX, EGG }

    private var shown=0
    private var lesson:Kind?=null

    // Negative means no such object in hand. Count appearances, not frames,
    // hands, or the number of times an existing sign moves between scenes.
    fun update(boxSeconds:Float,eggSeconds:Float):Kind? {
        if(lesson==Kind.BOX && boxSeconds>=0f)return Kind.BOX
        if(lesson==Kind.EGG && eggSeconds>=0f)return Kind.EGG
        lesson=null
        if(shown<3){
            lesson=when {
                boxSeconds>=0f->Kind.BOX
                eggSeconds>=0f->Kind.EGG
                else->return null
            }
            shown++
            return lesson
        }
        // Each new hold has its own timer, including after a cancelled grab.
        return when {
            boxSeconds>5f && boxSeconds>=eggSeconds->Kind.BOX
            eggSeconds>5f->Kind.EGG
            else->null
        }
    }
}
