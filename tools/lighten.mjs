// Run once on full-resolution output from the art pipeline. Keep animation,
// UV, weights and vertex colour aligned while simplifying geometry offline.
import {MeshoptSimplifier as opt} from 'meshoptimizer'
import {readFileSync,writeFileSync} from 'node:fs'
import {root} from './forge.mjs'
await opt.ready
const budgets={forest:100000,tree:39000,fawn:25500,elf:24500,santa:52000,gift0:5000,gift1:5000,gift2:5000,dust:320,bloom:140,filament:126}
const types={5123:Uint16Array,5125:Uint32Array,5126:Float32Array}
for(const [name,target] of Object.entries(budgets)){
 const file=root+name+'.glb',src=readFileSync(file)
 const end=20+src.readUInt32LE(12),doc=JSON.parse(src.subarray(20,end))
 const prim=doc.meshes[0].primitives[0],a=prim.attributes
 const blocks=doc.bufferViews.map(v=>src.subarray(end+8+v.byteOffset,end+8+v.byteOffset+v.byteLength))
 function read(i){const ac=doc.accessors[i],b=blocks[ac.bufferView],type=types[ac.componentType]
   return new type(b.buffer,b.byteOffset,b.length/type.BYTES_PER_ELEMENT)}
 const pos=read(a.POSITION),ind=new Uint32Array(read(prim.indices)),color=read(a.COLOR_0)
 if(ind.length<=target*3)continue
 const [indices,error]=opt.simplifyWithAttributes(ind,pos,3,color,4,[.025,.03,.025,.012],null,3*target,.009)
 const [map,count]=opt.compactMesh(indices)
 for(const i of Object.values(a)){
   const ac=doc.accessors[i],values=read(i),stride=values.length/ac.count
   const compact=new values.constructor(count*stride)
   for(let j=0;j<map.length;j++)if(map[j]<count)
     for(let k=0;k<stride;k++)compact[map[j]*stride+k]=values[j*stride+k]
   if(i===a.POSITION)for(let k=0;k<3;k++){
     let min=Infinity,max=-Infinity
     for(let j=k;j<compact.length;j+=3){min=Math.min(min,compact[j]);max=Math.max(max,compact[j])}
     ac.min[k]=min;ac.max[k]=max
   }
   ac.count=count;blocks[ac.bufferView]=Buffer.from(compact.buffer)
 }
 const ia=doc.accessors[prim.indices];ia.count=indices.length;ia.componentType=count<=65535?5123:5125
 blocks[ia.bufferView]=Buffer.from(new types[ia.componentType](indices).buffer)
 const parts=[];let offset=0
 blocks.forEach((b,i)=>{
   const pad=Buffer.alloc((4-b.length%4)%4)
   Object.assign(doc.bufferViews[i],{byteOffset:offset,byteLength:b.length})
   parts.push(b,pad);offset+=b.length+pad.length
 })
 doc.buffers[0].byteLength=offset
 const json=Buffer.from(JSON.stringify(doc)),n=(json.length+3)&~3
 const ints=(...x)=>Buffer.from(new Uint32Array(x).buffer)
 writeFileSync(file,Buffer.concat([ints(0x46546c67,2,28+n+offset,n,0x4e4f534a),json,Buffer.alloc(n-json.length,32),ints(offset,0x004e4942),...parts]))
 console.log(name,ind.length/3,'->',indices.length/3,'triangles',count,'vertices',error.toFixed(5))
}
