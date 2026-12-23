package dev.tidegate.mr

/** Original art cues and wall seconds. Give the two grab windows more
 * time than the transitions. Hands and gravity always use real time. */
internal object ShowClock {
    private val seconds = floatArrayOf(0f,16f,41f,47f,71f,91f,97f,127f,135f)
    private val cues = floatArrayOf(0f,35f,66f,80f,120f,144f,158f,195f,210f)
    fun cue(time: Float): Float {
        if (time >= seconds.last()) return cues.last()
        val i = seconds.indexOfLast { time >= it }.coerceAtLeast(0)
        val u = (time.coerceAtLeast(0f)-seconds[i])/(seconds[i+1]-seconds[i])
        return cues[i]+u*(cues[i+1]-cues[i])
    }
}
