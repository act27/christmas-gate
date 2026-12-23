package dev.tidegate.mr

import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.PortalComponent

// All pixels behind this opening are filled by the winter valley. No experimental API is required.
internal fun portalFor(sea: Entity) = PortalComponent(
    targetEntity = sea, enable = true, doubleSide = false, allowClipping = BuildConfig.CLIP_PLANE,
    allowEntityCrossing = !BuildConfig.SEALED_DOOR
)
