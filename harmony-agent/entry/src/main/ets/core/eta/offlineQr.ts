// Ported from agent/roleplay/CharacterQr.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
// QR Code Model 2, byte mode, M error correction. ArkUI QRCode clips
// values longer than 512 characters. Never truncate offline import links.
export interface QrLayout {data:number;blocks:number;ecc:number}
export interface OfflineQr {side:number;modules:Uint8Array}
// ISO/IEC 18004, symbol characteristics and level M block structure, versions 1–40.
const blocks=[1,1,1,2,2,4,4,4,5,5,5,8,9,9,10,10,11,13,14,16,17,17,18,20,21,23,25,26,28,29,31,33,35,37,38,40,43,45,47,49];
const ecc=[10,16,26,18,24,16,18,22,22,26,30,22,22,24,24,28,28,26,26,26,26,28,28,28,28,28,28,28,28,28,28,28,28,28,28,28,28,28,28,28];
const data=[16,28,44,64,86,108,124,154,182,216,254,290,334,365,415,453,507,563,627,669,714,782,860,914,1000,1062,1128,1193,1267,1373,1455,1541,1631,1725,1812,1914,1992,2102,2216,2334];
export function qrLayout(version:number):QrLayout{
  if(!Number.isInteger(version)||version<1||version>40)throw Error('QR version');
  const i=version-1;
  return {data:data[i],blocks:blocks[i],ecc:ecc[i]};
}
export function qrMask(mask:number,x:number,y:number):boolean{
  const product=x*y;
  switch(mask){
    case 0:return (x+y)%2===0;
    case 1:return y%2===0;
    case 2:return x%3===0;
    case 3:return (x+y)%3===0;
    case 4:return (Math.floor(y/2)+Math.floor(x/3))%2===0;
    case 5:return product%2+product%3===0;
    case 6:return (product%2+product%3)%2===0;
    case 7:return ((x+y)%2+product%3)%2===0;
    default:throw Error('QR mask');
  }
}
function multiply(a:number,b:number):number{
  let value=0;
  while(b){
    if(b&1)value^=a;
    b>>=1;
    a=a&128?(a<<1)^0x11d:a<<1;
  }
  return value;
}
// Short blocks precede long ones; every block has the same parity length.
function interleave(raw:Uint8Array,layout:QrLayout):Uint8Array{
  const len=layout.ecc;
  const gen=new Uint8Array(len+1);
  gen[0]=1;
  let alpha=1;
  for(let i=0;i<len;i++){
    for(let j=i+1;j>0;j--)gen[j]^=multiply(alpha,gen[j-1]);
    alpha=multiply(alpha,2);
  }
  const each=Math.floor(raw.length/layout.blocks);
  const short=layout.blocks-raw.length%layout.blocks;
  const result=new Uint8Array(raw.length+len*layout.blocks);
  let offset=0;
  for(let block=0;block<layout.blocks;block++){
    const size=each+(block<short?0:1);
    const buf=new Uint8Array(size+len);
    for(let i=0;i<size;i++){
      const value=raw[offset++];
      buf[i]=value;
      result[i*layout.blocks+block-(i===each?short:0)]=value;
    }
    for(let i=0;i<size;i++){
      const c=buf[i];
      for(let j=1;j<=len;j++)buf[i+j]^=multiply(c,gen[j]);
    }
    for(let i=0;i<len;i++)result[raw.length+i*layout.blocks+block]=buf[size+i];
  }
  return result;
}
function codewords(text:string,version:number):Uint8Array{
  const layout=qrLayout(version);
  const raw=new Uint8Array(layout.data);
  let position=0;
  const append=(n:number,len:number):void=>{
    for(let bit=len-1;bit>=0;bit--){
      raw[position>>3]|=((n>>bit)&1)<<(7-(position&7));
      position++;
    }
  };
  append(4,4);
  append(text.length,version<10?8:16);
  for(let i=0;i<text.length;i++)append(text.charCodeAt(i),8);
  append(0,4);
  let odd=false;
  for(let i=position>>3;i<raw.length;i++){
    raw[i]=odd?0x11:0xec;
    odd=!odd;
  }
  return interleave(raw,layout);
}
function bch(value:number,bits:number,poly:number,degree:number):number{
  let rem=value<<degree;
  for(let i=bits-1;i>=0;i--)if(rem&(1<<(i+degree)))rem^=poly<<i;
  return (value<<degree)|rem;
}
class Matrix {
  readonly side:number;
  readonly fixed:Uint8Array;
  readonly pixels:Uint8Array;
  constructor(version:number){
    qrLayout(version);
    const n=version*4+17;
    this.side=n;
    this.fixed=new Uint8Array(n*n);
    this.pixels=new Uint8Array(n*n);
    for(let i=8;i<n-8;i++){
      this.put(i,6,1-i%2);this.put(6,i,1-i%2);
    }
    this.finder(3,3);this.finder(n-4,3);this.finder(3,n-4);
    if(version>1){
      const count=Math.floor(version/7)+2;
      const gap=version===32?26:Math.ceil((n-13)/(2*count-2))*2;
      const centers=[6];
      for(let i=count-2;i>=0;i--)centers.push(n-7-i*gap);
      for(const x of centers)for(const y of centers){
        if((x===6&&(y===6||y===n-7))||(x===n-7&&y===6))continue;
        for(let dx=-2;dx<=2;dx++)for(let dy=-2;dy<=2;dy++){
          this.put(x+dx,y+dy,Math.max(Math.abs(dx),Math.abs(dy))===1?0:1);
        }
      }
    }
    if(version>=7){
      const v=bch(version,6,0x1f25,12);
      for(let i=0;i<18;i++){
        const a=n-11+i%3,b=Math.floor(i/3),bit=(v>>i)&1;
        this.put(a,b,bit);this.put(b,a,bit);
      }
    }
    this.format(0);
  }
  private put(x:number,y:number,value:number):void{
    const index=y*this.side+x;
    this.fixed[index]=1;this.pixels[index]=value;
  }
  private finder(x:number,y:number):void{
    for(let i=-4;i<=4;i++)for(let j=-4;j<=4;j++){
      if(x+i<0||x+i>=this.side||y+j<0||y+j>=this.side)continue;
      const d=Math.max(Math.abs(i),Math.abs(j));
      this.put(x+i,y+j,d===2||d===4?0:1);
    }
  }
  private format(mask:number):void{
    const bits=bch(mask,5,0x537,10)^0x5412;
    for(let i=0;i<15;i++){
      const bit=(bits>>i)&1;
      if(i<8)this.put(8,i<6?i:i+1,bit);
      else this.put(i===8?7:14-i,8,bit);
      if(i<8)this.put(this.side-1-i,8,bit);
      else this.put(8,this.side-15+i,bit);
    }
    this.put(8,this.side-8,1);
  }
  fill(input:Uint8Array,mask:number):void{
    this.format(mask);
    let pos=0,up=true;
    for(let col=this.side-1;col>0;col-=2){
      if(col===6)col--;
      for(let i=0;i<this.side;i++){
        const y=up?this.side-i-1:i;
        for(let x=col;x>=col-1;x--){
          const index=y*this.side+x;
          if(this.fixed[index])continue;
          const value=pos<input.length*8?(input[pos>>3]>>(7-pos%8))&1:0;
          this.pixels[index]=value^(qrMask(mask,x,y)?1:0);
          pos++;
        }
      }
      up=!up;
    }
    if(pos<input.length*8||pos-input.length*8>7)throw Error('QR layout');
  }
  penalty():number{
    let score=0,black=0;
    const n=this.side,p=this.pixels;
    for(let a=0;a<n;a++)for(let axis=0;axis<2;axis++){
      let last=-1,length=0,pattern=0;
      for(let b=0;b<n;b++){
        const i=axis?b*n+a:a*n+b;
        const v=p[i];
        if(!axis){
          black+=v;
          if(a&&b&&p[i-1]===v&&p[i-n]===v&&p[i-n-1]===v)score+=3;
        }
        length=last===v?length+1:1;last=v;
        if(length>=5)score+=length===5?3:1;
        pattern=((pattern<<1)|v)&2047;
        if(b>=10&&(pattern===0x5d0||pattern===0x05d))score+=40;
      }
    }
    return score+10*Math.floor(Math.abs(black*20/(n*n)-10));
  }
}
export function qrFunctionModules(version:number):Uint8Array{return new Matrix(version).fixed;}
// Skill and character share links are ASCII base64url. No implicit encoding
// conversion, no HTTP request, and no partial symbol when data does not fit.
export function offlineQr(text:string):OfflineQr|null{
  if(!text||text.length>2331||/[^\x20-\x7e]/.test(text))return null;
  const v=data.findIndex((cap,i)=>cap>=text.length+(i<9?2:3))+1;
  const matrix=new Matrix(v);
  const input=codewords(text,v);
  let best=Infinity,pixels=new Uint8Array(0);
  for(let mask=0;mask<8;mask++){
    matrix.fill(input,mask);
    const cost=matrix.penalty();
    if(cost<best){best=cost;pixels=matrix.pixels.slice();}
  }
  return {side:matrix.side,modules:pixels};
}
