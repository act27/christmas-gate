// One 6 m vertical cell for each depth domain. The two wind speeds share geometry.
// Local axes for the room are centred on the viewer, not the portal.
import {Batch,V,seedRand,tau} from './forge.mjs'
const rand=seedRand(241223)
const {sin,cos,hypot}=Math
for(const room of [true,false]){
  const mesh=new Batch(room?'RoomFlurries':'VillageFlurries')
  for(let i=0;i<(room?1150:750);i++){
    const angle=rand()*tau
    const dist=Math.sqrt(1.05**2+rand()*(4.7**2-1.05**2))
    const x=room?dist*sin(angle):(rand()-.5)*10
    const z=room?dist*cos(angle):-.28-5.7*rand()
    const y=rand()*6-3
    const p=V(x,y,z)
    const size=room ? .009+.024*rand()**2 : .007+.019*rand()**2
    const r=size*Math.min(1.5,(room?dist:hypot(x,z-1.65))*.51)
    const phase=rand()*tau
    const yaw=room?angle:Math.atan2(x,z-1.65)
    const u=V(cos(yaw),0,-sin(yaw)),v=V(0,1,0)
    const tilt=(rand()-.5)*1.5
    v.applyAxisAngle(u,tilt)
    const core=mesh.vertex(p,0xffffff)
    const arms=i%4===0?12:7
    for(let k=0;k<arms;k++){
      const a=phase+k*tau/arms
      const rad=r*(arms===12?(k%2?.43:1.3):.72+.3*rand())
      const id=mesh.vertex(p.clone().addScaledVector(u,cos(a)*rad).addScaledVector(v,sin(a)*rad),i%5?0xe1f3ff:0xfff7e3)
      mesh.c[4*id+3]=.36
      mesh.i.push(core,id,core+1+(k+1)%arms)
    }
  }
  mesh.save(room?'roomFlakes':'villageFlakes',null,{alpha:true})
}
