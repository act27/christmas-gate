package dev.tidegate.mr

import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.math.Vector3 as V
import kotlin.math.sin

/** World-locked flurries. Each tile travels from above the stage to below it.
 * The finite stream fills from the top and drains naturally before the loop. */
internal class Snowfall(room: Entity, village: Entity) {
    private class Layer(parent: Entity, asset: String, val room: Boolean, val fast: Boolean) {
        private val tiles = List(3) { i ->
            parent.model(asset).apply {
                enabled = false
                val flip = (i + if (fast) 1 else 0) % 2 == 1
                if (flip) pose.quaternion = rotationY(if (room) 2.41f else .035f)
            }
        }
        private val speed = if (fast) 1.04f else .74f
        private val phase = if (fast) 2.8f else 0f
        fun update(t: Float) {
            val x = .155f*sin(.87f*t+phase) + .058f*sin(2.3f*t+phase)
            val z = if (room) 1.65f + .114f*sin(.71f*t+phase) else .083f*sin(.9f*t+phase)
            val travel = t*speed + if (fast) 0f else .65f
            for (i in tiles.indices) {
                val node = tiles[i]
                val distance = (travel + 18f - i*6f) % 18f
                val start = (travel-distance)/speed
                val visible = start >= -.01f && start < 36f && distance < 12f
                if (visible) node.pose.position = V(x, 5.9f-distance, z)
                if (node.selfEnabled != visible) node.enabled = visible
            }
        }
    }

    private val layers = listOf(
        Layer(room, "roomFlakes", true, false), Layer(room, "roomFlakes", true, true),
        Layer(village, "villageFlakes", false, false), Layer(village, "villageFlakes", false, true)
    )
    private var active = false
    fun show(time: Float) {
        val snowing = time >= 158f && time < 209f
        if (!snowing && !active) return
        active = snowing
        for (layer in layers) layer.update(if (snowing) time-158f else 60f)
    }
}
