// CharacterQr.kt @ bc970716. Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
// Decode the QR Model 2 level M links shared by Android and Harmony. This is
// entirely offline. A picture never results in navigation or a network request.
import { OfflineQr,qrMask,qrLayout,qrFunctionModules } from './offlineQr';

const formats=[0x5412,0x5125,0x5e7c,0x5b4b,0x45f9,0x40ce,0x4f97,0x4aa0];
function distance(a:number,b:number):number{
  let diff=a^b,count=0;
  while(diff){diff&=diff-1;count++;}
  return count;
}
function symbolMask(side:number,pixels:Uint8Array):number{
  let first=0,second=0;
  for(let i=0;i<15;i++){
    const a=i<8?8+side*(i<6?i:i+1):side*8+(i===8?7:14-i);
    const b=i<8?8*side+side-1-i:8+side*(side-15+i);
    first|=pixels[a]<<i;second|=pixels[b]<<i;
  }
  let mask=-1,best=4;
  for(let i=0;i<formats.length;i++){
    const score=Math.min(distance(first,formats[i]),distance(second,formats[i]));
    if(score<best){best=score;mask=i;}
  }
  return mask;
}
const powers=new Uint8Array(512);
const logs=new Uint8Array(256);
for(let index=0,value=1;index<255;index++){
  powers[index]=value;powers[255+index]=value;logs[value]=index;
  value=value&128?(value<<1)^0x11d:value<<1;
}
function validateParity(bytes:Uint8Array,ecc:number):boolean{
  // Each block must agree with all Reed-Solomon parity symbols. Reject an
  // unreadable image even when its remaining bytes happen to resemble a URL.
  for(let i=0;i<ecc;i++){
    let syndrome=0;
    for(let j=0;j<bytes.length;j++)syndrome=bytes[j]^(syndrome?powers[logs[syndrome]+i]:0);
    if(syndrome)return false;
  }
  return true;
}
function readPayload(bytes:Uint8Array,version:number):string|null{
  let bit=0;
  function read(count:number):number{
    if(bit+count>bytes.length*8)return -1;
    let value=0;
    while(count--){value=(value<<1)|((bytes[bit>>3]>>(7-bit%8))&1);bit++;}
    return value;
  }
  let mode=read(4);
  if(mode===7){ // ECI: some external encoders specify UTF-8 explicitly.
    const eci=read(8);
    if(eci!==3&&eci!==26)return '';
    mode=read(4);
  }
  // PANG links are always printable ASCII in byte mode. A different, valid
  // symbol should show the foreign-code error rather than the no-code error.
  if(mode!==4)return '';
  const count=read(version<10?8:16);
  if(count<=0||bit+count*8>bytes.length*8)return null;
  let value='';
  for(let i=0;i<count;i++){
    const byte=read(8);
    if(byte<32||byte>126)return '';
    value+=String.fromCharCode(byte);
  }
  return read(4)===0?value:'';
}
export function decodeQrGrid(grid:OfflineQr):string|null{
  const n=grid.side,pixels=grid.modules,v=(n-17)/4;
  if(!Number.isInteger(v)||v<1||v>40||pixels.length!==n*n)return null;
  const mask=symbolMask(n,pixels);
  if(mask<0)return null;
  const fixed=qrFunctionModules(v),layout=qrLayout(v),{data,blocks,ecc}=layout;
  const stream=new Uint8Array(data+blocks*ecc);
  let pos=0,up=true;
  for(let col=n-1;col>0;col-=2){
    if(col===6)col--;
    for(let row=0;row<n;row++){
      const y=up?n-row-1:row;
      for(let x=col;x>=col-1;x--){
        const offset=y*n+x;
        if(fixed[offset])continue;
        if(pos<stream.length*8){
          const bit=pixels[offset]^(qrMask(mask,x,y)?1:0);
          stream[pos>>3]|=bit<<(7-pos%8);
          pos++;
        }
      }
    }
    up=!up;
  }
  if(pos!==stream.length*8)return null;
  const chunks=new Uint8Array(data);
  const each=Math.floor(data/blocks),short=blocks-data%blocks;
  let offset=0;
  for(let index=0;index<blocks;index++){
    const size=each+(index<short?0:1),part=new Uint8Array(size+ecc);
    for(let i=0;i<size;i++)part[i]=stream[i*blocks+index-(i===each?short:0)];
    for(let i=0;i<ecc;i++)part[size+i]=stream[data+i*blocks+index];
    if(!validateParity(part,ecc))return null;
    chunks.set(part.subarray(0,size),offset);offset+=size;
  }
  return readPayload(chunks,v);
}
export function qrSampleSize(width:number,height:number):number{
  if(!Number.isSafeInteger(width)||!Number.isSafeInteger(height)||width<1||height<1||width*height>64000000)return 0;
  let sample=1;
  while(Math.max(width,height)/sample>2048||width*height/(sample*sample)>2000000)sample*=2;
  return sample;
}
function sampleGrid(luma:Uint8Array,stride:number,left:number,top:number,width:number,height:number):string|null{
  if(width<21||height<21||width*10<height*9||width*10>height*11)return null;
  // Infer the symbol's version from a 7-module corner finder. Check adjacent
  // sizes too: older mobile UIs scale dialog screenshots to fractional pixels.
  const estimates=new Set<number>();
  for(const y of [top,top+1,top+height-1]){
    for(const sign of [1,-1]){
      const row=y*stride+left+(sign===1?0:width-1);
      let finder=0;
      while(finder<width&&luma[row+finder*sign]<128)finder++;
      if(finder<4||finder===width)continue;
      const estimate=21+4*Math.round((width*7/finder-21)/4);
      for(const n of [estimate,estimate-4,estimate+4])if(n>=21&&n<=177&&n<=Math.min(width,height))estimates.add(n);
    }
  }
  for(const n of estimates){
    let modules=new Uint8Array(n*n);
    for(let y=0;y<n;y++){
      const row=(top+Math.floor((2*y+1)*height/(2*n)))*stride+left;
      for(let x=0;x<n;x++)modules[y*n+x]=luma[row+Math.floor((2*x+1)*width/(2*n))]<128?1:0;
    }
    for(let rotation=0;rotation<4;rotation++){
      const value=decodeQrGrid({side:n,modules});
      if(value!==null)return value;
      const rotated=new Uint8Array(n*n);
      for(let y=0;y<n;y++)for(let x=0;x<n;x++)rotated[x*n+n-1-y]=modules[y*n+x];
      modules=rotated;
    }
  }
  return null;
}
export function readQrLuma(luma:Uint8Array,width:number,height:number):string|null{
  if(qrSampleSize(width,height)!==1||luma.length!==width*height)return null;
  let left=width,right=-1,top=height,bottom=-1;
  const bands:Array<{start:number;end:number}>=[];
  let start=0,last=-10;
  const edge=(a:number,b:number)=>Math.abs(luma[a]-luma[b])>128;
  for(let y=0;y<height;y++){
    const row=y*width;
    let changes=0;
    for(let x=0;x<width;x++){
      if(luma[row+x]<128){
        left=Math.min(left,x);right=Math.max(right,x);top=Math.min(top,y);bottom=y;
      }
      if(x&&changes<14&&edge(row+x,row+x-1)&&++changes===14){
        if(y-last>8){
          if(last-start>=40)bands.push({start,end:last});
          start=y;
        }
        last=y;
      }
    }
  }
  if(right<left)return null;
  const direct=sampleGrid(luma,width,left,top,right-left+1,bottom-top+1);
  if(direct!==null)return direct;
  if(last-start>=40)bands.push({start,end:last});
  for(const band of bands.sort((a,b)=>(b.end-b.start)-(a.end-a.start)).slice(0,3)){
    left=width;right=-1;
    for(let x=0;x<width;x++){
      let changes=0;
      for(let y=band.start+1;y<=band.end;y++){
        const i=y*width+x;
        if(edge(i,i-width)&&++changes===8){left=Math.min(left,x);right=x;break;}
      }
    }
    const value=sampleGrid(luma,width,left,band.start,right-left+1,band.end-band.start+1);
    if(value!==null)return value;
  }
  return null;
}
