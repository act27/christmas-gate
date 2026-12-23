import assert from 'node:assert/strict'
import {createHash} from 'node:crypto'
import {readFileSync,readdirSync} from 'node:fs'
import {root} from '../tools/forge.mjs'

const art={}
for(const name of readdirSync(root).filter(f=>f.endsWith('.glb'))){
  const data=readFileSync(root+name)
  assert.equal(data.readUInt32LE(8),data.length)
  const len=data.readUInt32LE(12)
  const d=JSON.parse(data.subarray(20,20+len))
  const mesh=d.meshes[0], p=mesh.primitives[0]
  const get=i=>{
    const a=d.accessors[i],v=d.bufferViews[a.bufferView]
    const Typed={5123:Uint16Array,5125:Uint32Array,5126:Float32Array}[a.componentType]
    return new Typed(data.buffer,data.byteOffset+28+len+v.byteOffset,v.byteLength/Typed.BYTES_PER_ELEMENT)
  }
  const points=get(p.attributes.POSITION),indices=get(p.indices)
  assert(points.every(Number.isFinite),name)
  assert(indices.every(i=>i<points.length/3),name)
  if(d.skins){
    assert(d.animations[0].channels.length>1)
    assert.equal(get(p.attributes.JOINTS_0).length,points.length/3*4)
    for(const c of d.animations[0].samplers){
      const q=get(c.output)
      for(let i=0;i<4;i++)assert(Math.abs(q[i]-q[q.length-4+i])<1e-5,name)
    }
  }
  if(p.targets){
    const delta=get(p.targets[0].POSITION)
    assert.equal(points.length,delta.length)
    assert(delta.every(Number.isFinite))
    art[name.split('.')[0]]=(i,u)=>[0,1,2].map(k=>points[3*i+k]+delta[3*i+k]*u)
  }
  console.log(name,points.length/3,'vertices',indices.length/3,'triangles')
}
// Ring rows 0 and 3 straddle the hole. Test 101 stages of the interpolation.
for(let j=0;j<=100;j++){
  const u=j/100
  const cross=(p,q)=>p[0]*q[1]-p[1]*q[0]
  for(let k=0;k<256;k++){
    const p=art.cut(k+1,u),next=art.cut((k+1)%256+1,u)
    const a=art.rim(k,u),b=art.rim(k+3*257,u)
    assert(cross(p,next)>0)
    for(let i=0;i<2;i++)assert(Math.abs((a[i]+2*b[i])/3-p[i])<1e-6)
    if(k%64===0)assert(Math.abs(Math.hypot(...p)-(.56+u*(k%128?.35:1.06)))<1e-5)
  }
}
console.log('101 aperture/frame shapes OK')

// Scene audits for the rebuilt Christmas production.
const expected='village forest bulbs tree candles cut rim light polaris halo fawn elf gift0 gift1 gift2 santa snow powder handful roomFlakes villageFlakes rein bloom dust filament base0 base1 base2 lid0 lid1 lid2 aura burst train card book gloveL gloveR teddy penguin owl fox plane truck horse soldier cottage lantern ballet watch againHint bench capsule charm0 charm1 charm2 confirm crank dispenser eggHint fir globe leave mint openHint pinchHint playHint posts releaseEgg runner hopper0 hopper1 hopper2 hopper3 hopper4 hopper5 hopper6 sandBed sandBox sandSpray shutter stay toyHint treeHint treetop'.split(' ')
assert.deepEqual(readdirSync(root).filter(f=>f.endsWith('.glb')).sort(),expected.map(k=>k+'.glb').sort())
for(const id of expected){
  const data=readFileSync(root+id+'.glb'),n=data.readUInt32LE(12)
  const d=JSON.parse(data.subarray(20,20+n))
  const prim=d.meshes[0].primitives[0], attrs=prim.attributes
  const read=k=>{
    const a=d.accessors[attrs[k]],v=d.bufferViews[a.bufferView],T=a.componentType===5126?Float32Array:Uint16Array
    return new T(data.buffer,data.byteOffset+28+n+v.byteOffset,v.byteLength/T.BYTES_PER_ELEMENT)
  }
  const color=read('COLOR_0')
  assert(color.every(c=>Number.isFinite(c)&&c>=0&&c<=1),id+' colors')
  if(['forest','bulbs','tree','candles'].includes(id)){
    assert.equal(d.images,undefined,id+' has a bitmap')
    assert(d.accessors[attrs.POSITION].max[2]<0,id+' spills through aperture')
  }
  if(id==='village'||id==='fawn'){
    assert.equal(d.images.length,1)
    assert(read('TEXCOORD_0').every(Number.isFinite))
    if(id==='village'){
      const v=d.bufferViews[d.images[0].bufferView],p=28+n+v.byteOffset
      assert.equal(createHash('sha256').update(data.subarray(p,p+v.byteLength)).digest('hex'),'37b442b17dda09f8b80066315a13f8ca7dcf657702d1b33618c386f1071d1d6b')
    }
  }
  if(['fawn','elf','santa','gloveL','gloveR'].includes(id)){
    const weights=read('WEIGHTS_0'),joints=read('JOINTS_0')
    assert(joints.every(j=>j<d.skins[0].joints.length))
    assert(weights.every(w=>w>=0&&w<=1))
    for(let j=0;j<weights.length;j+=4)assert(Math.abs(weights[j]+weights[j+1]+weights[j+2]+weights[j+3]-1)<.00001)
  }
  if(id.startsWith('glove'))assert.equal(d.skins[0].joints.length,20)
  if(id.endsWith('Flakes')){
    assert.equal(d.materials[0].alphaMode,'BLEND')
    assert.equal(d.images.length,1)
    assert(read('TEXCOORD_0').every(i=>i>=0&&i<=1))
  }
  if(id==='aura')assert.equal(d.materials[0].alphaMode,'BLEND')
  const size={train:[.18,.128,.078],book:[.12,.168,.03],card:[.12,.168,.0044]}[id]
  if(size){
    const a=d.accessors[attrs.POSITION]
    for(let k=0;k<3;k++){
      assert(Math.abs(a.max[k]*2-size[k])<1e-5)
      assert(Math.abs(a.min[k]*2+size[k])<1e-5)
    }
  }
}
console.log(expected.length+' scene assets, portal depth, sky texture, vertex colors and skinning OK')

// Check the exact solids actually delivered to the spatial runtime.
const registry=readFileSync('src/main/java/dev/tidegate/mr/Keepsake.kt','utf8')
const catalog=[...registry.matchAll(/\("([a-z]+)",V\(([^)]+)\),/g)]
assert.equal(catalog.length,15)
assert.equal(new Set(catalog.map(m=>m[1])).size,15)
for(const [,name,bounds] of catalog){
  const data=readFileSync(root+name+'.glb')
  const g=JSON.parse(data.subarray(20,20+data.readUInt32LE(12)))
  assert.equal(g.meshes.length,1)
  assert.equal(g.meshes[0].primitives.length,1)
  const p=g.meshes[0].primitives[0],a=g.accessors[p.attributes.POSITION]
  const dims=bounds.split(',').map(parseFloat)
  for(let i=0;i<3;i++){
    assert(Math.abs(a.min[i]+a.max[i])<1e-5)
    assert(Math.abs(a.max[i]*2-dims[i])<1e-5)
  }
  console.log(name,dims.join(' x '),'m,',g.accessors[p.indices].count/3,'tris')
}
