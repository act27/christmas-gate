package dev.tidegate.mr

import android.util.Log
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.SkeletonPoseComponent
import com.pico.spatial.core.ecs.TransformComponent
import com.pico.spatial.core.math.Quat
import com.pico.spatial.core.math.Transform
import com.pico.spatial.core.math.Vector3 as V
import kotlin.math.sqrt

/** The Christmas gloves from Snowbell. All 26 samples are in tracking space
 * (HandJoint.Index order). This renderer never writes back into the input. */
internal class FestiveGloves(parent: Entity) {
    private val l = Mitten(parent, "L", -1f)
    private val r = Mitten(parent, "R", 1f)
    fun update(left: Array<V>?, right: Array<V>?) {
        l.track(left)
        r.track(right)
    }
    fun close() {
        l.close()
        r.close()
    }

    private class Mitten(val parent: Entity, val side: String, sign: Float) {
        private val root = Entity()
        private val mesh = Entity.load("asset://glove$side.glb")
        private val pose = requireNotNull(root.components[TransformComponent::class.java])
        private val rig = KnitRig(sign)
        private var skeleton: SkeletonPoseComponent? = null
        private var order = IntArray(0)
        private val ordered = ArrayList<Transform>(20)
        private var visible = false
        private var failures = 0

        init {
            root.enabled = false
            parent.addChild(root)
            root.addChild(mesh)
        }

        // Resolve the imported order by joint names. Different importers may
        // enumerate siblings differently, or include a parent above the skin.
        private fun bind(): Boolean {
            val skin = mesh.findSkinnedMeshEntity(true).firstOrNull() ?: return false
            if (skin.components[SkeletonPoseComponent::class.java] == null)
                skin.components.set(SkeletonPoseComponent())
            val driver = skin.components[SkeletonPoseComponent::class.java] ?: return false
            val names = driver.getJointNames()
            val source = names.map { it.substringAfterLast("Knit", "").toIntOrNull() ?: -1 }
            if (!(0..19).all { it in source }) {
                if (failures == 0) Log.w("Tidegate", "glove $side unexpected joints $names")
                return false
            }
            order = source.toIntArray()
            ordered.clear()
            val rest = driver.getJointTransforms()
            for (i in order.indices) ordered.add(rest.getOrNull(i) ?: Transform())
            skeleton = driver
            Log.i("Tidegate", "glove $side skinned mesh ready, joints=${names.size}")
            return true
        }

        fun track(joints: Array<V>?) {
            if (joints == null || !rig.solve(joints)) {
                if (visible) {
                    root.enabled = false
                    visible = false
                }
                return
            }
            // Keep the portal calibration out of the hand transform.
            pose.position = parent.convertPositionFrom(joints[1], null)
            pose.quaternion = parent.convertRotationFrom(rig.rotation, null)
            pose.scaleVector = V(rig.scale)
            if (!visible) root.enabled = true
            if (skeleton == null && !bind()) {
                if (failures++ % 180 == 0) Log.w("Tidegate", "glove $side waiting for skin")
                root.enabled = false
                return
            }
            for (i in order.indices) {
                val j = order[i]
                if (j in rig.bones.indices) ordered[i] = rig.bones[j]
            }
            val ok = requireNotNull(skeleton).setJointTransforms(ordered)
            if (!ok) {
                if (failures++ % 180 == 0) Log.w("Tidegate", "glove $side rejected pose")
                root.enabled = false
            }
            visible = ok
        }

        fun close() {
            root.removeFromParent()
        }
    }
}

/** One rigid cuff, four palm anchors and fifteen independently stretched
 * finger bones. Each bind segment points up and measures 27 mm. See
 * tools/gloves.mjs. No extra radius is added beyond a measured fingertip. */
internal class KnitRig(private val sign: Float) {
    val bones = Array(20) { Transform(V.ZERO, Quat.identity(), V.ONE) }
    var rotation = Quat.identity()
        private set
    var scale = 1f
        private set
    private val roots = intArrayOf(2, 7, 12, 17, 22)

    fun solve(j: Array<V>): Boolean {
        if (j.size != 26) return false
        val wrist = j[1]
        val along = (j[7] + j[12] + j[17] + j[22]) * .25f - wrist
        val span = (j[22] - j[7]) * sign
        val length = along.length()
        val breadth = span.length()
        if (length !in .024f.. .17f || breadth !in .024f.. .128f) return false
        val y = along / length
        val back = V.cross(span, y)
        if (back.length() < .009f) return false
        val z = back.normalize()
        rotation = axes(V.cross(y, z), y, z)
        scale = (.66f * breadth * 1.31f + .34f * length).coerceIn(.054f, .104f) / .079f
        val inverse = rotation.conjugate()
        fun local(p: V) = inverse.rotateVector(p - wrist) / scale

        for (k in roots.indices) {
            val first = roots[k]
            var a = local(j[first])
            // Some trackers omit the thumb base. Reconstruct that display
            // anchor only, retaining the precisely measured pinch endpoints.
            if (k == 0 && a.length() !in .002f.. .115f)
                a = V(-.021f * sign, .024f, -.009f)
            if (a.length() !in .002f.. .21f) return false
            if (k > 0) bones[k] = Transform(a, Quat.identity(), V.ONE)
            var across = if (k == 0) V(1f, .64f * sign, 0f).normalize() else V.RIGHT
            var previous = V.UP
            for (i in 0..2) {
                val b = local(j[first + i + 1])
                val segment = b - a
                val len = segment.length()
                // Only the display may extend a malformed distal measurement.
                // The application's grip point always comes from the tracker.
                val valid = len in .001f.. .086f
                val d = if (valid) segment / len else previous
                val size = if (valid) len else .019f
                // Parallel-transport the cross-section through a curled finger.
                var normal = V.cross(across, d)
                if (normal.length() < .01f) normal = V.cross(V.UP, d)
                if (normal.length() < .01f) normal = V.cross(V.RIGHT, d)
                normal = normal.normalize()
                across = V.cross(d, normal)
                val turn = axes(across, d, normal)
                bones[5 + k * 3 + i] = Transform(a, turn, V(1f, size / .027f, 1f))
                previous = d
                a = if (valid) b else a + d * size
            }
        }
        return true
    }

    private fun axes(x: V, y: V, z: V): Quat {
        val trace = x.x + y.y + z.z
        return when {
            trace > 0f -> {
                val s = 2f * sqrt(1f + trace)
                Quat((y.z - z.y) / s, (z.x - x.z) / s, (x.y - y.x) / s, s * .25f)
            }
            x.x >= y.y && x.x >= z.z -> {
                val s = 2f * sqrt(1f + x.x - y.y - z.z)
                Quat(s * .25f, (x.y + y.x) / s, (x.z + z.x) / s, (y.z - z.y) / s)
            }
            y.y >= z.z -> {
                val s = 2f * sqrt(1f + y.y - x.x - z.z)
                Quat((x.y + y.x) / s, s * .25f, (y.z + z.y) / s, (z.x - x.z) / s)
            }
            else -> {
                val s = 2f * sqrt(1f + z.z - x.x - y.y)
                Quat((x.z + z.x) / s, (y.z + z.y) / s, s * .25f, (x.y - y.x) / s)
            }
        }.normalize()
    }
}
