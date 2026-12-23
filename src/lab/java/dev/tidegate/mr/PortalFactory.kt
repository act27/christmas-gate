package dev.tidegate.mr

import com.pico.spatial.core.annotation.ExperimentalSpatialApi
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.PortalComponent
import com.pico.spatial.core.ecs.portal.PortalBackgroundMode

// Developer comparison only. Enable the experimental manifest in this source set.
@OptIn(ExperimentalSpatialApi::class)
internal fun portalFor(sea: Entity) = PortalComponent(
    targetEntity = sea, enable = true, doubleSide = false, allowClipping = BuildConfig.CLIP_PLANE,
    allowEntityCrossing = !BuildConfig.SEALED_DOOR,
    backgroundMode = PortalBackgroundMode.PASSTHROUGH
)
