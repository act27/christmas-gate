// Vertex-coloured material carrier and a handful of loose fresh snow.
import {Batch,V,seedRand,tau} from './forge.mjs'
const bed=new Batch('Powder')
bed.surface(1,1,(u,v)=>[V(u,0,v),0xffffff])
bed.save('powder',null,{alpha:true})
const snow=new Batch('Handful'),rand=seedRand(241225)
const tint=n=>n.y>.4?0xffffff:n.y>0?0xe2f3ff:n.y>-.5?0xc6ddf8:0x9db9e1
snow.oval(V(),V(.91,.67,.92),tint,16,9)
for(let i=0;i<87;i++){
  const a=i*2.39996,y=rand()*2-1,r=Math.sqrt(1-y*y),s=.07+rand()*.15
  snow.oval(V(.86*r*Math.sin(a),y*.60,.87*r*Math.cos(a)),V(s,s*.95,s),tint,7,4)
}
snow.save('handful')
