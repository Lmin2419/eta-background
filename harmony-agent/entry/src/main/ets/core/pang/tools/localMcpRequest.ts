// Ported from agent/mcp/server/McpHttpServer.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
export const MCP_HEADER_BYTES=16*1024;
export const MCP_BODY_BYTES=1024*1024;

// Read one loopback request per connection. HTTP chunk sizes count bytes, so
// UTF-8 conversion must wait until all payload fragments have been joined.
export class LocalMcpRequest {
  private state:'headers'|'size'|'data'|'cr'|'lf'|'end'='headers';
  private line='';
  private head='';
  private chunked=false;
  private left=0;
  private size=0;
  private data=new Uint8Array(0);
  constructor(private decode:(bytes:Uint8Array)=>string){}
  private readHeaders():void{
    const lines=this.line.slice(0,-4).split('\r\n');
    this.line='';
    const encoding=lines.filter(line=>/^Transfer-Encoding:/i.test(line));
    const lengths=lines.filter(line=>/^Content-Length:/i.test(line));
    if(encoding.length){
      if(lengths.length||encoding.length!==1||!/^Transfer-Encoding: *chunked *$/i.test(encoding[0]))throw Error('MCP_FRAME');
      this.chunked=true;
      this.head=lines.filter(line=>!/^Transfer-Encoding:/i.test(line)).join('\r\n');
      this.state='size';
    }else{
      const match=/^Content-Length: *(\d+) *$/i.exec(lengths[0]||'');
      if(lengths.length!==1||!match||Number(match[1])>MCP_BODY_BYTES)throw Error('MCP_FRAME');
      this.head=lines.join('\r\n');
      this.left=Number(match[1]);this.state='data';
    }
  }
  private finish():string{
    const header=this.head+(this.chunked?'\r\nContent-Length: '+this.size:'');
    return header+'\r\n\r\n'+this.decode(this.data.subarray(0,this.size));
  }
  push(packet:Uint8Array):string|undefined{
    let at=0;
    while(at<packet.length){
      if(this.state==='data'){
        const count=Math.min(this.left,packet.length-at);
        const end=this.size+count;
        if(end>this.data.length){
          const more=new Uint8Array(Math.min(MCP_BODY_BYTES,Math.max(end,1024,this.data.length*2)));
          more.set(this.data);this.data=more;
        }
        this.data.set(packet.subarray(at,at+count),this.size);
        this.size=end;this.left-=count;at+=count;
        if(this.left>0)continue;
        if(!this.chunked){
          if(at!==packet.length)throw Error('MCP_FRAME');
          return this.finish();
        }
        this.state='cr';continue;
      }
      const byte=packet[at++];
      if(this.state==='cr'||this.state==='lf'){
        if(byte!==(this.state==='cr'?13:10))throw Error('MCP_FRAME');
        this.state=this.state==='cr'?'lf':'size';continue;
      }
      if(byte>127||this.line.length>=MCP_HEADER_BYTES)throw Error('MCP_FRAME');
      this.line+=String.fromCharCode(byte);
      if(this.state==='headers'){
        if(!this.line.endsWith('\r\n\r\n'))continue;
        this.readHeaders();
        if(!this.chunked&&!this.left){
          if(at!==packet.length)throw Error('MCP_FRAME');
          return this.finish();
        }
      }else if(this.line.endsWith('\r\n')){
        const line=this.line.slice(0,-2);this.line='';
        if(this.state==='end'){
          if(line||at!==packet.length)throw Error('MCP_FRAME');
          return this.finish();
        }
        const size=line.split(';')[0].trim();
        if(!/^[0-9a-f]+$/i.test(size))throw Error('MCP_FRAME');
        this.left=parseInt(size,16);
        if(this.left>MCP_BODY_BYTES-this.size)throw Error('MCP_FRAME');
        this.state=this.left===0?'end':'data';
      }
    }
    return undefined;
  }
}
