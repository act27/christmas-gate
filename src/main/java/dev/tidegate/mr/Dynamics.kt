package dev.tidegate.mr

import com.pico.spatial.core.ecs.*
import com.pico.spatial.core.ecs.resource.*
import com.pico.spatial.core.ecs.simulation.*
import com.pico.spatial.core.math.Vector3 as V

// Actors live in the fixed stage, never in the portal's rotating or clipping hierarchy.
internal class Dynamics(stage:Entity) {
    val world=Entity()
    private class Solid(val size:V,bounce:Float){
        // Picking a toy up removes its collider. The same resources must survive
        // that removal until this world closes, including subsequent drops.
        val shape=ShapeResource.createBox(size).apply { toGlobal() }
        val mat=PhysicsMaterialResource(.76f,.54f,bounce).apply { toGlobal() }
        fun collider()=CollisionComponent(listOf(shape),mat,CollisionResponseMode.COLLIDER_FULL)
        fun close(){shape.close();mat.close()}
    }
    private val platform=Solid(V(40f,.20f,40f),.19f)
    private val solids=Keepsake.entries.map{Solid(it.size,it.bounce)}
    val floor=stage.convertPositionFrom(V.ZERO,null).y
    init{
        stage.addChild(world)
        world.components.set(PhysicsWorldComponent().apply{gravity=V(0f,-9.81f,0f)})
        val ground=Entity()
        world.addChild(ground)
        ground.pose.position=V(0f,floor-.1f,0f)
        ground.components.set(platform.collider())
    }
    fun release(item:Entity,kind:Keepsake,velocity:V,spin:V){
        val solid=solids[kind.ordinal]
        item.components.set(solid.collider())
        item.components.set(RigidBodyComponent(
            MassProperties.generateByShapesAndMass(listOf(solid.shape),kind.kg),RigidBodyMode.DYNAMIC
        ).apply {
            isAffectedByGravity=true
            linearDamping=if(kind==Keepsake.CARD).63f else .095f
            angularDamping=.64f
            collisionDetectionMode=CollisionDetectionMode.CONTINUOUS_DYNAMIC
        })
        item.components.set(PhysicsVelocityComponent(velocity,spin))
    }
    fun take(item:Entity){
        item.components.remove(PhysicsVelocityComponent::class.java)
        item.components.remove(RigidBodyComponent::class.java)
        item.components.remove(CollisionComponent::class.java)
    }
    fun close(){
        world.removeFromParent()
        platform.close()
        solids.forEach{it.close()}
    }
}
