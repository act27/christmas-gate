// Eight masks share one texture and one draw per 6 m cell. All dimensions
// below are radial, so a large dendrite fits the former largest six-point star.
import {Batch,V,seedRand,tau} from './forge.mjs'
import {createCanvas} from '@napi-rs/canvas'
import {writeFileSync} from 'node:fs'
const rand=seedRand(241223)
const {sin,cos,hypot}=Math
const atlas=createCanvas(1024,512),g=atlas.getContext('2d')
function path(pts,w,fill=false){
  g.beginPath()
  for(let i=0;i<pts.length;i+=2)g.lineTo(pts[i],pts[i+1])
  if(fill){g.closePath();g.fill()}
  if(w){g.lineWidth=w;g.stroke()}
}
function hex(r,w,fill=false){
  const p=[]
  for(let k=0;k<=6;k++)p.push(r*cos(k*tau/6),r*sin(k*tau/6))
  path(p,w,fill)
}
function forks(x,d,w){
  path([x+d*.64,-d,x,0,x+d*.64,d],w)
}
function crystal(style){
  hex([0,0,24,28,17,33,26,17][style],9,style===4||style===7)
  for(let k=0;k<6;k++){
    g.rotate(tau/6)
    switch(style){
      case 2: // broad, classic stellar dendrite
        path([20,0,104,0],12)
        forks(39,29,10);forks(66,21,10);forks(86,12,8)
        break
      case 3: // sectored plate with hollow spear tips
        path([26,0,50,0],14)
        path([42,0,64,-25,101,0,64,25,42,0],10)
        path([58,0,90,0],7)
        break
      case 4: // fernlike dendrite with secondary branching
        path([0,0,104,0],9)
        for(let j=0;j<5;j++)forks(27+14*j,37-j*6,7)
        for(const s of [-1,1])path([40,19*s,42,32*s],6)
        break
      case 5: // lacy double hexagon and needles
        path([12,0,103,0],9)
        path([47,0,29,17,23.5,40.7],7)
        forks(60,25,9)
        break
      case 6: // split fan plate
        path([21,0,43,0],11)
        path([35,0,59,-24,84,-29,82,-15,105,0,82,15,84,29,59,24],0,true)
        break
      case 7: // six long columns, each tipped with a small hexagonal plate
        path([8,0,85,0],10)
        forks(35,23,9)
        g.save();g.translate(85,0);hex(19,8);g.restore()
        break
    }
  }
}
for(let style=0;style<8;style++){
  g.save()
  g.translate(128+style%4*256,128+Math.floor(style/4)*256)
  g.lineJoin=g.lineCap='round'
  if(style<2){
    const r=style===0?72:107
    const dot=g.createRadialGradient(0,0,0,0,0,r)
    dot.addColorStop(0,'white');dot.addColorStop(style?.57:.38,'#fafcff')
    dot.addColorStop(.83,'#e5f6ff99');dot.addColorStop(1,'#effcff00')
    g.fillStyle=dot;g.fillRect(-r,-r,r*2,r*2)
  }else{
    g.rotate(Math.PI/6)
    g.shadowColor='#b0ddff';g.shadowBlur=5
    g.strokeStyle='#f7fdff';g.fillStyle='#e0f5ff'
    crystal(style)
    g.shadowBlur=0;g.strokeStyle='#ffffff'
    hex(10,4)
  }
  g.restore()
}
const png=atlas.toBuffer('image/png')
if(process.argv[2])writeFileSync(process.argv[2],png)
// The runtime replaces this small carrier with the dynamic floor-aware mesh.
const roomMask=new Batch('RoomFlurries')
roomMask.surface(1,1,(u,v)=>[V(u-.5,v-.5,0),0xffffff])
roomMask.save('roomFlakes',null,{alpha:true,png,uv:[0,1,1,1,0,0,1,0]})
{
  const mesh=new Batch('VillageFlurries'),uv=[]
  for(let i=0;i<750;i++){
    const x=(rand()-.5)*10
    const z=-.28-5.7*rand()
    const y=rand()*6-3
    const p=V(x,y,z)
    const f=rand(),style=f<.36?0:f<.63?1:2+Math.floor(rand()*6)
    const reach=Math.min(1.5,hypot(x,z-1.65)*.51)
    const size=style===0?.006+.011*rand():style===1?.012+.015*rand():.024+.0188*rand()
    const r=size*reach*.5*.78*128/110
    const phase=rand()*tau
    const yaw=Math.atan2(x,z-1.65)
    const u=V(cos(yaw),0,-sin(yaw)),v=V(0,1,0)
    v.applyAxisAngle(u,(rand()-.5)*1.1)
    const base=mesh.p.length/3
    const opacity=style<2?.54+.37*rand():.97
    for(const [a,b] of [[-1,-1],[1,-1],[1,1],[-1,1]]){
      const pos=p.clone().addScaledVector(u,r*(a*cos(phase)-b*sin(phase))).addScaledVector(v,r*(a*sin(phase)+b*cos(phase)))
      const id=mesh.vertex(pos,0xffffff)
      mesh.c[id*4+3]=opacity
      uv.push((style%4+.5+a*.49)/4,(Math.floor(style/4)+.5-b*.49)/2)
    }
    mesh.i.push(base,base+1,base+2,base,base+2,base+3)
  }
  mesh.save('villageFlakes',null,{alpha:true,png,uv})
}
