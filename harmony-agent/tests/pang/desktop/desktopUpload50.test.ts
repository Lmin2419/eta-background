import assert from 'node:assert/strict';
import test from 'node:test';
import { DesktopUploadPort,readDesktopSelection,uploadIssue } from '../../../entry/src/main/ets/core/pang/desktop/desktopUpload';
import { desktopFileBytes,desktopFileCount } from '../../../entry/src/main/ets/core/pang/desktop/desktopBranches';

function input(rows:string[],failure=''){
  const opened:string[]=[],closed:string[]=[],offsets:number[]=[];
  const selected:number[]=[];
  const port:DesktopUploadPort={
    async select(limit){
      selected.push(limit);
      if(failure==='picker')throw Error('picker');
      if(failure==='deny-picker')throw {code:201};
      return rows;
    },
    async open(uri){
      if(failure==='deny-file'&&uri==='b')throw {code:13900012};
      opened.push(uri);
      let read=false;
      return {
        name:uri,
        async size(){
          if(failure==='empty')return 0;
          if(failure==='large')return desktopFileBytes;
          if(failure==='aggregate')return desktopFileBytes*3/4;
          if(failure==='stat')throw {code:13900005};
          return failure==='changed'&&read?4:3;
        },
        async read(buffer,offset){
          read=true;offsets.push(offset);
          if(failure==='short')return 0;
          if(failure==='read')throw {code:13900001};
          const bytes=Buffer.from('abc').subarray(offset,offset+2);
          new Uint8Array(buffer).set(bytes);
          return bytes.length;
        },
        async close(){closed.push(uri);if(failure==='close')throw Error('service');}
      };
    },
    async base64(bytes){return failure==='encoding'?'':Buffer.from(bytes).toString('base64');}
  };
  return {port,opened,closed,offsets,selected};
}
const draft=[{name:'before.txt',data:'b2s='}];
test('Desktop picker opens only for an explicit selection, cancellation does nothing, and short reads continue at the correct offset',async()=>{
 const f=input(['a','b']);
 assert.deepEqual(f.selected,[]);
 assert.deepEqual(await readDesktopSelection(f.port,Array(desktopFileCount).fill(draft[0])),[]);
 assert.deepEqual(f.selected,[]);
 const canceled=input([]);
 assert.deepEqual(await readDesktopSelection(canceled.port,draft),[]);
 assert.deepEqual(canceled.opened,[]);
 assert.deepEqual(await readDesktopSelection(f.port,draft),[{name:'a',data:'YWJj'},{name:'b',data:'YWJj'}]);
 assert.deepEqual(f.selected,[7]);assert.deepEqual(f.offsets,[0,2,0,2]);assert.deepEqual(f.closed,['a','b']);
 assert.deepEqual(draft,[{name:'before.txt',data:'b2s='}]);
});
test('Empty, denied, changed and failed reads never replace the previous draft or leak a file handle',async()=>{
 for(const [failure,expected] of Object.entries({
   picker:'failed','deny-picker':'denied','deny-file':'denied',stat:'failed',empty:'empty',
   large:'large',aggregate:'large',changed:'changed',short:'changed',read:'denied',close:'failed',encoding:'failed'
 })){
   const f=input(['a','b'],failure);
   await assert.rejects(readDesktopSelection(f.port,draft),e=>uploadIssue(e)===expected,failure);
   assert.deepEqual(f.opened,f.closed,failure);assert.deepEqual(draft,[{name:'before.txt',data:'b2s='}]);
   if(['aggregate','large','empty','stat'].includes(failure))assert.equal(f.offsets.length,0);
 }
 assert.equal(uploadIssue({code:13900002}),'changed');
 assert.equal(uploadIssue(undefined),'failed');
});
