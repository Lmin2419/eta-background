// Additional Home traversal after all normal pairing and recovery checks.
// The actual bridge supplies the protocol. Synthetic DSH owns the selections.
import assert from 'node:assert/strict';
import {previewController} from '../../../entry/src/main/ets/core/foundation/previewFixture.ts';
import {DesktopClient} from '../../../entry/src/main/ets/core/pang/desktop/desktopClient.ts';
import {modelCaption,modelEfforts} from '../../../entry/src/main/ets/core/pang/desktop/desktopModels.ts';

export async function verifyModels({ports,code,until,controller,values,project}){
  const selections=[];
  const fallback={provider:'fixture',model:'fast'};
  const deep={provider:'fixture',model:'deep'};
  controller.modelCatalog=async()=>({default:fallback,groups:[{id:'fixture',name:'Studio',models:[
    {id:'fast',name:'Swift'},
    {id:'deep',name:'Reason',reasoning:{efforts:[{id:'low'},{id:'high'}],defaultEffort:'high'}}
  ]}]});
  controller.selectModel=async({sessionId,...selection})=>{
    assert.equal(sessionId,'s1');
    selections.push(selection);
    values.modelSelection=selection;
    project(sessionId,selection);
    return {selected:true};
  };
  async function open(pair){
    const app=previewController();
    const client=new DesktopClient(ports);
    app.ports.desktop=client;
    await app.initialize();
    assert.ok(app.openLinePage('DesktopSessions'));
    client.observe(()=>{});
    await until(()=>!client.snapshot().loading);
    if(pair)assert.ok(await client.pair(code));
    await until(()=>client.snapshot().rows.some(row=>row.id==='s1')&&client.snapshot().catalog.groups.length===1);
    assert.ok(app.openLinePage('DesktopChat','s1'));
    client.select('s1');
    await until(()=>client.snapshot().loaded);
    return client;
  }
  const first=await open(true);
  try{
    assert.equal(modelCaption(first.snapshot()),'Swift');
    assert.ok(await first.selectModel('s1',deep));
    await until(()=>modelCaption(first.snapshot())==='Reason');
    assert.deepEqual(modelEfforts(first.snapshot()),{items:['low','high'],current:'high'});
    assert.ok(await first.selectModel('s1',{...deep,reasoningEffort:'low'}));
    await until(()=>modelEfforts(first.snapshot()).current==='low');
    assert.deepEqual(selections,[deep,{...deep,reasoningEffort:'low'}]);
  }finally{first.stop();}
  const second=await open(false);
  try{
    assert.equal(modelCaption(second.snapshot()),'Reason');
    assert.equal(modelEfforts(second.snapshot()).current,'low');
    assert.equal(selections.length,2);
    assert.ok(await second.pair(''));
  }finally{second.stop();}
}
