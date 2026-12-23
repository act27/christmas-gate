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
    private data class Surface(val center: V, val solid: Solid)
    private val furniture=mutableListOf<Surface>()
    private var base=V.ZERO
    private var rotation=com.pico.spatial.core.math.Quat.identity()
    fun installTable(p:V,q:com.pico.spatial.core.math.Quat){
        base=p
        rotation=q
        fun add(center:V,size:V){
            val solid=Solid(size,.13f)
            furniture.add(Surface(center,solid))
            val support=Entity()
            world.addChild(support)
            support.pose.position=p+q.rotateVector(center)
            support.pose.quaternion=q
            support.components.set(solid.collider())
        }
        add(V(0f,-.04f,0f),V(TABLE_WIDTH-.01f,.08f,.61f))
        add(V(.272f,.04f,.085f),V(.445f,.08f,.306f))
        add(V(-.296f,.226f,-.114f),V(.3f,.452f,.24f))
        add(V(.013f,.16f,-.162f),V(.18f,.32f,.17f))
    }
    fun supportAt(p:V):Float{
        if(furniture.isEmpty())return floor
        val local=rotation.conjugate().rotateVector(p-base)
        var y=floor
        for(s in furniture){
            val half=s.solid.size*.5f
            val delta=local-s.center
            if(kotlin.math.abs(delta.x)<half.x && kotlin.math.abs(delta.z)<half.z)
                y=maxOf(y,base.y+s.center.y+half.y)
        }
        return y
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
        furniture.forEach{it.solid.close()}
        platform.close()
        solids.forEach{it.close()}
    }
}
