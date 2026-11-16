// Lossless timing/container assembly of captured JPEG frames. MJPEG AVI, 10 fps, no audio track.
const fs=require('fs'),path=require('path');
const root=process.argv[2]||'build/phase2-awakening',prefix=process.argv[3]||'silver',fps=10,width=960,height=540;
const angles=process.argv[4]?.split(',')||['front','side','upper'];
const names=fs.readdirSync(path.join(root,'jpg')).filter(n=>/^(front|side|upper|height)-.*\.jpg$/.test(n));
const u32=n=>{let b=Buffer.alloc(4);b.writeUInt32LE(n>>>0);return b;};
function chunk(name,bytes){return Buffer.concat([Buffer.from(name),u32(bytes.length),bytes,Buffer.alloc(bytes.length%2)]);}
function list(name,bytes){return chunk('LIST',Buffer.concat([Buffer.from(name),bytes]));}
function avi(output,files){
 const frames=files.map(f=>fs.readFileSync(path.join(root,'jpg',f))),max=Math.max(...frames.map(b=>b.length));
 const avih=Buffer.alloc(56);[1e6/fps,max*fps,0,0x10,frames.length,0,1,max,width,height,0,0,0,0].forEach((n,i)=>avih.writeUInt32LE(n>>>0,i*4));
 const strh=Buffer.alloc(56);strh.write('vids',0);strh.write('MJPG',4);strh.writeUInt32LE(1,20);strh.writeUInt32LE(fps,24);
 strh.writeUInt32LE(frames.length,32);strh.writeUInt32LE(max,36);strh.writeUInt32LE(0xffffffff,40);strh.writeInt16LE(width,52);strh.writeInt16LE(height,54);
 const strf=Buffer.alloc(40);strf.writeUInt32LE(40,0);strf.writeInt32LE(width,4);strf.writeInt32LE(height,8);
 strf.writeUInt16LE(1,12);strf.writeUInt16LE(24,14);strf.write('MJPG',16);strf.writeUInt32LE(width*height*3,20);
 const hdrl=list('hdrl',Buffer.concat([chunk('avih',avih),list('strl',Buffer.concat([chunk('strh',strh),chunk('strf',strf)]))]));
 let offset=4,indices=[],data=[];
 for(let frame of frames){let c=chunk('00dc',frame),idx=Buffer.alloc(16);idx.write('00dc');idx.writeUInt32LE(0x10,4);idx.writeUInt32LE(offset,8);idx.writeUInt32LE(frame.length,12);indices.push(idx);data.push(c);offset+=c.length;}
 const body=Buffer.concat([Buffer.from('AVI '),hdrl,list('movi',Buffer.concat(data)),chunk('idx1',Buffer.concat(indices))]);
 fs.writeFileSync(path.join(root,output),Buffer.concat([Buffer.from('RIFF'),u32(body.length),body]));
 console.log(JSON.stringify({output,frames:frames.length,fps,seconds:frames.length/fps,width,height,audio:false}));
}
let combined=[];
for(let angle of angles){let frames=names.filter(n=>n.startsWith(angle+'-')).sort();if(!frames.length)throw Error('No '+angle+' frames');avi(prefix+'-'+angle+'.avi',frames);combined.push(...frames);}
avi(prefix+(angles.length===4?'-four-angles.avi':'-three-angles.avi'),combined);
