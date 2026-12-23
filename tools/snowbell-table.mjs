// Offline bridge from the original Snowbell meshes to Spatial SDK. No WebView.
import * as T from 'three'
import {Batch,V,C,seedRand} from './forge.mjs'
import {createCanvas,GlobalFonts} from '@napi-rs/canvas'
import {machine} from '../../Snowbell/src/machine.js'
import {tree} from '../../Snowbell/src/decor.js'
import {sand} from '../../Snowbell/src/sand.js'
import {table,ornament,capsule} from '../../Snowbell/src/toys.js'
Math.random=seedRand(241224)
const key=V(-.48,.81,.49).normalize()
function bake(name,object,options={}) {
  const batch=new Batch(name),uv=[]
  object.updateMatrixWorld(true)
  object.traverseVisible(o=>{
    if(!o.isMesh||options.skip?.includes(o))return
    const g=o.geometry,a=g.attributes
    if(a.corner){
      for(let i=0;i<a.position.count;i+=4){
        const r=a.corner.getZ(i)
        batch.oval(V().fromBufferAttribute(a.position,i).applyMatrix4(o.matrixWorld),V(r,r,r),0xffea98,6,4)
      }
      return
    }
    for(let n=0;n<(o.isInstancedMesh?o.count:1);n++){
      let m=o.matrixWorld.clone(),color=C(o.material.color??0xffffff)
      if(o.isInstancedMesh){
        const local=new T.Matrix4();o.getMatrixAt(n,local);m.multiply(local)
        if(o.instanceColor)o.getColorAt(n,color)
      }
      const nm=new T.Matrix3().getNormalMatrix(m),base=batch.p.length/3
      for(let i=0;i<a.position.count;i++){
        const p=V().fromBufferAttribute(a.position,i).applyMatrix4(m)
        const normal=V().fromBufferAttribute(a.normal,i).applyNormalMatrix(nm)
        const c=color.clone()
        if(a.color)c.multiply(C(0).fromBufferAttribute(a.color,i))
        if(options.png)uv.push(a.uv.getX(i),1-a.uv.getY(i))
        else if(!o.material.isMeshBasicMaterial){
          const light=.48+.26*normal.y+.39*Math.max(0,normal.dot(key))
          c.multiplyScalar(light).addScalar(.17*Math.max(0,normal.dot(V(-.27,.45,.85)))**18)
        }
        if(options.glass)c.setHex(0xd4f8ff)
        const j=batch.vertex(p,c)
        if(options.glass){
          const {x,y,z}=normal
          batch.c[4*j+3]=.026+.26*(1-Math.abs(z))**3+(z>0?.39*Math.exp(-(((x+.6+y*.28)/.09)**2+((y-.26)/.31)**2)):0)
        }
      }
      if(g.index)for(const j of g.index.array)batch.i.push(j+base)
      else for(let i=0;i<a.position.count;i++)batch.i.push(i+base)
    }
  })
  batch.save(name,null,{png:options.png,uv,alpha:options.glass})
}
const desk=new T.Group()
globalThis.document={createElement:()=>createCanvas(1,1)}
const legs=table(desk),cloth=desk.children.at(-1)
delete globalThis.document
legs.removeFromParent();cloth.removeFromParent()
bake('bench',desk);bake('posts',legs);bake('runner',cloth,{png:cloth.material.map.image.toBuffer('image/png')})
const m=machine(),pivot=m.root.getObjectByName('Crank pivot'),knob=pivot.children[0],door=m.root.children[5]
const glass=m.root.children.find(o=>o.material?.isShaderMaterial)
function separate(name,node,scale=1){
  node.removeFromParent();node.position.set(0,0,0);node.rotation.set(0,0,0);node.scale.setScalar(scale)
  bake(name,node)
}
separate('mint',knob,.001);separate('crank',pivot,.001);separate('shutter',door,.001)
// Keep the two halves of each Snowbell sphere together, apart from the cabinet.
const shells=m.root.children.filter(o=>o.isInstancedMesh&&o.count===14)
if(shells.length!==2)throw Error('Expected 14 matching capsule pairs')
bake('dispenser',m.root,{skip:[glass,...shells]})
for(let i=0;i<7;i++){
  const ball=new T.Group()
  ball.scale.setScalar(.001)
  for(const o of shells){
    const part=new T.Mesh(o.geometry,o.material.clone())
    if(o.instanceColor)o.getColorAt(i,part.material.color)
    ball.add(part)
  }
  bake('hopper'+i,ball)
}
const dome=new T.Group();dome.scale.setScalar(.001);dome.add(glass);bake('globe',dome,{glass:true})
const pine=tree(),star=pine.root.children[0];star.visible=true;separate('treetop',star);bake('fir',pine.root)
const tray=sand()
const bed=tray.root.getObjectByName('Sand surface')
bake('sandBox',tray.root,{skip:tray.root.children.filter(o=>o.isInstancedMesh||o===bed)})
bake('sandBed',bed)
for(let i=0;i<3;i++)bake('charm'+i,ornament(new T.Group(),i))
bake('capsule',capsule(new T.Group()).root)
const grit=new Batch('sandSpray')
for(let i=0;i<74;i++){
 const a=i*2.4,r=.013+Math.random()*.043
 grit.oval(V(r*Math.sin(a),Math.random()*.074,r*Math.cos(a)),V(.002,.0025,.002),i%2?0xf6bd64:0xffe79e,4,3)
}
grit.save('sandSpray')
if(!GlobalFonts.registerFromPath('/System/Library/Fonts/STHeiti Medium.ttc','Workshop'))throw Error('Missing Chinese font')
function sign(id,text,width,tone='#0b4241'){
  const h=160,w=Math.round(h*width/.064),c=createCanvas(w,h),g=c.getContext('2d')
  g.beginPath();g.roundRect(5,5,w-10,h-10,h*.44);g.fillStyle=tone;g.fill()
  g.strokeStyle='#ffdb8d';g.lineWidth=5;g.stroke()
  for(const x of [47,w-47]){
    g.fillStyle='#ffd373';g.beginPath();g.moveTo(x,h/2-15);g.lineTo(x+8,h/2);g.lineTo(x,h/2+15);g.lineTo(x-8,h/2);g.fill()
  }
  g.font='78px Workshop';g.fillStyle='#fff6da';g.textAlign='center';g.textBaseline='middle'
  g.fillText(text,w/2,h/2+3,w-137)
  const b=new Batch(id)
  b.surface(1,1,(u,v)=>[V(width*(u-.5),.064*(v-.5),0),0xffffff])
  b.save(id,null,{png:c.toBuffer('image/png'),uv:[0,1,1,1,0,0,1,0],alpha:true})
}
sign('pinchHint','看向礼盒，捏合双指抓取',.437)
sign('openHint','松手打开礼盒',.272,'#842337')
sign('toyHint','看向礼物，捏合拿起',.36)
sign('playHint','捏合摇柄，伸手拨沙，捏起挂饰',.50)
sign('eggHint','捏合拿起扭蛋，松手打开',.437)
sign('treeHint','松手挂到树上',.30)
sign('againHint','捏合星星，再玩一次',.36)
sign('leave','退出',.148,'#782736')
sign('confirm','确认退出',.21,'#982639')
sign('stay','继续玩',.18)
sign('releaseEgg','松手打开扭蛋',.272,'#842337')
