// Compact, deterministic glTF writer. Mesh positions are metres. Colors are linear.
import * as THREE from 'three'
import {writeFileSync} from 'node:fs'
import {fileURLToPath} from 'node:url'
export const V=(x=0,y=0,z=0)=>new THREE.Vector3(x,y,z)
export const C=(c)=>c?.isColor?c.clone():new THREE.Color(c)
export const clamp=(x,lo=0,hi=1)=>Math.min(hi,Math.max(lo,x))
export const mix=(a,b,t)=>C(a).lerp(C(b),clamp(t))
export const lerp=(a,b,t)=>a+(b-a)*t
export const tau=2*Math.PI
export function ramp(a,b,t){t=clamp((t-a)/(b-a));return t*t*(3-2*t)}
export const glow=(x,s)=>Math.exp(-x*x/(s*s))
export function seedRand(s=175) {
  return ()=>{s=(Math.imul(1664525,s)+1013904223)>>>0; return s/4294967296}
}
export function tint(c,s){return C(c).multiplyScalar(Math.max(.005,s))}
export const root=fileURLToPath(new URL('../src/main/assets/',import.meta.url))

export class Batch {
  constructor(name, weights=null){
    this.name=name;this.weights=weights
    this.p=[];this.c=[];this.i=[];this.j=[];this.w=[]
  }
  vertex(p,col,bones=null){
    const index=this.p.length/3
    this.p.push(p.x,p.y,p.z)
    const c=C(col)
    this.c.push(clamp(c.r),clamp(c.g),clamp(c.b),1)
    if(this.weights){
      const weights=bones??this.weights(p)
      for(let k=0;k<4;k++){
        this.j.push(weights[k]?.[0]??0)
        this.w.push(weights[k]?.[1]??0)
      }
    }
    return index
  }
  surface(n,m,fn,reverse=false){
    const start=this.p.length/3
    for(let j=0;j<=m;j++) for(let i=0;i<=n;i++){
      const [p,c,bones]=fn(i/n,j/m)
      this.vertex(p,c,bones)
      if(i<n&&j<m) {
        const a=start+j*(n+1)+i,b=a+1,c=a+n+1,d=c+1
        if(reverse) this.i.push(a,c,b,c,d,b)
        else this.i.push(a,b,c,c,b,d)
      }
    }
  }
  oval(p,r,color,n=14,m=9,weights=null){
    this.surface(n,m,(u,v)=>{
      const a=tau*u,b=(v-.5)*Math.PI, l=V(Math.sin(a)*Math.cos(b),Math.sin(b),Math.cos(a)*Math.cos(b))
      return [l.clone().multiply(r).add(p),typeof color==='function'?color(l,u,v):color,weights]
    })
  }
  // Smoothly transported cross section, useful on thin filaments and coral branches.
  curve(list, subdivisions, sides, radius, color, weights=null) {
    const spline=new THREE.CatmullRomCurve3(list,false,'catmullrom',.5)
    const frames=spline.computeFrenetFrames(subdivisions,false)
    const centers=spline.getPoints(subdivisions)
    this.surface(sides,subdivisions,(u,t)=>{
      const i=Math.round(subdivisions*t)
      const dir=frames.normals[i].clone().multiplyScalar(Math.cos(u*tau)).addScaledVector(frames.binormals[i],Math.sin(u*tau))
      const p=centers[i].clone().addScaledVector(dir,typeof radius==='function'?radius(t):radius)
      return [p,typeof color==='function'?color(t,u,dir):color,weights]
    })
  }
  save(filename,rig=null,options={}){
    if(!this.p.every(Number.isFinite)||!this.c.every(Number.isFinite)) throw Error(this.name+' has non-finite vertices')
    const geom=new THREE.BufferGeometry()
    geom.setAttribute('position',new THREE.Float32BufferAttribute(this.p,3))
    geom.setIndex(this.i)
    geom.computeVertexNormals()
    geom.computeBoundingBox()
    const normal=geom.getAttribute('normal')
    for(let i=0;i<normal.count;i++) if(Math.hypot(normal.getX(i),normal.getY(i),normal.getZ(i))<.1)normal.setXYZ(i,0,1,0)
    const bin=[]
    const d={
      asset:{version:'2.0',generator:'Tidegate · parametric mesh workshop'},
      scene:0,scenes:[{nodes:[0]}],nodes:[{name:this.name,mesh:0}],
      meshes:[],materials:[],buffers:[{byteLength:0}],bufferViews:[],accessors:[]
    }
    function attr(array,width,type,extra={},target){
      const bytes=Buffer.from(array.buffer,array.byteOffset,array.byteLength)
      const view={buffer:0,byteOffset:d.buffers[0].byteLength,byteLength:bytes.length}
      if(target)view.target=target
      const index=d.bufferViews.push(view)-1
      const padding=Buffer.alloc((4-bytes.length%4)%4)
      bin.push(bytes,padding);d.buffers[0].byteLength+=bytes.length+padding.length
      return d.accessors.push({bufferView:index,componentType:type,count:array.length/width,
        type:({1:'SCALAR',2:'VEC2',3:'VEC3',4:'VEC4',16:'MAT4'})[width],...extra})-1
    }
    const a={
      POSITION:attr(new Float32Array(this.p),3,5126,{min:geom.boundingBox.min.toArray(),max:geom.boundingBox.max.toArray()},34962),
      NORMAL:attr(normal.array,3,5126,{},34962),
      COLOR_0:attr(new Float32Array(this.c),4,5126,{},34962)
    }
    const large=this.p.length/3>65535
    const indices=attr(large?new Uint32Array(this.i):new Uint16Array(this.i),1,large?5125:5123,{},34963)
    if(rig){
      a.JOINTS_0=attr(new Uint16Array(this.j),4,5123,{},34962)
      a.WEIGHTS_0=attr(new Float32Array(this.w),4,5126,{},34962)
      d.nodes[0].skin=0
      const joints=[],inverse=[]
      for(const [i,joint] of rig.bones.entries()){
        const local=joint.origin.clone()
        if(joint.parent!=null)local.sub(rig.bones[joint.parent].origin)
        const id=d.nodes.push({name:joint.name,translation:local.toArray()})-1
        if(joint.parent!=null)(d.nodes[joints[joint.parent]].children??=[]).push(id)
        else d.scenes[0].nodes.push(id)
        joints.push(id)
        inverse.push(...new THREE.Matrix4().makeTranslation(joint.origin.clone().negate()).toArray())
      }
      d.skins=[{name:this.name+'Rig',joints,skeleton:joints[0],inverseBindMatrices:attr(new Float32Array(inverse),16,5126)}]
      const clip={name:this.name+'Loop',channels:[],samplers:[]}
      const times=Array.from({length:rig.steps+1},(_,i)=>rig.period*i/rig.steps)
      const time=attr(new Float32Array(times),1,5126,{min:[0],max:[Math.fround(rig.period)]})
      for(const [index,joint] of rig.bones.entries()){
        const quats=times.flatMap(t=>new THREE.Quaternion().setFromEuler(
          new THREE.Euler(...joint.motion(t/rig.period*tau),'YXZ')).toArray())
        const out=attr(new Float32Array(quats),4,5126)
        const sampler=clip.samplers.push({input:time,output:out,interpolation:'LINEAR'})-1
        clip.channels.push({sampler,target:{node:joints[index],path:'rotation'}})
      }
      d.animations=[clip]
    }
    d.meshes.push({name:this.name,primitives:[{attributes:a,indices,material:0}]})
    const mat={name:this.name+' enamel',doubleSided:true,pbrMetallicRoughness:{
      metallicFactor:options.metal??0,roughnessFactor:options.rough??.75}}
    if(!options.lit){d.extensionsUsed=['KHR_materials_unlit'];mat.extensions={KHR_materials_unlit:{}}}
    if(options.target){
      const dst=options.target.p
      if(dst.length!==this.p.length)throw Error("mismatched shape")
      const delta=new Float32Array(dst.map((v,i)=>v-this.p[i]))
      const box=new THREE.Box3().setFromBufferAttribute(new THREE.BufferAttribute(delta,3))
      const target=attr(delta,3,5126,{min:box.min.toArray(),max:box.max.toArray()},34962)
      Object.assign(d.meshes[0],{weights:[0],extras:{targetNames:['Wide']}})
      d.meshes[0].primitives[0].targets=[{POSITION:target}]
    }
    if(options.alpha) mat.alphaMode='BLEND'
    if(options.png){
      a.TEXCOORD_0=attr(new Float32Array(options.uv),2,5126,{},34962)
      const png=options.png
      d.images=[{bufferView:d.bufferViews.push({buffer:0,byteOffset:d.buffers[0].byteLength,byteLength:png.length})-1,mimeType:'image/png'}]
      const pad=Buffer.alloc((4-png.length%4)%4)
      bin.push(png,pad); d.buffers[0].byteLength+=png.length+pad.length
      const wrap=options.repeat?10497:33071
      d.samplers=[{wrapS:wrap,wrapT:wrap}]
      d.textures=[{sampler:0,source:0}]
      mat.pbrMetallicRoughness.baseColorTexture={index:0}
    }
    d.materials.push(mat)
    const json=Buffer.from(JSON.stringify(d))
    const padded=Buffer.concat([json,Buffer.alloc((4-json.length%4)%4,32)])
    const binary=Buffer.concat(bin)
    const ints=(...numbers)=>Buffer.from(new Uint32Array(numbers).buffer)
    const output=Buffer.concat([ints(0x46546c67,2,28+padded.length+binary.length,padded.length,0x4e4f534a),
      padded,ints(binary.length,0x004e4942),binary])
    writeFileSync(root+filename+'.glb',output)
    console.log(filename,this.p.length/3,'vertices',this.i.length/3,'triangles',Math.round(output.length/1024),'KiB')
  }
}
