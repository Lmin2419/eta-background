// Ported from agent/browser/{BrowserActionBatch,BrowserDomScripts,BrowserMergeContract}Test.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import test from 'node:test';
import assert from 'node:assert/strict';
import vm from 'node:vm';
import {RunControl} from '../../entry/src/main/ets/core/types';
import {pageSteps,runPageSteps} from '../../entry/src/main/ets/core/eta/browser/browserBatch';
import {scrollScript,readableScript} from '../../entry/src/main/ets/core/eta/browser/browserDomScripts';
import {BrowserTools} from '../../entry/src/main/ets/core/browser';
import {chatBrowser} from '../../entry/src/main/ets/core/pang/tools/chatBrowser';
import {chatBrowserActions} from '../../entry/src/main/ets/core/pang/tools/chatBrowserActions';

const step={action:'click',observation_id:'current',node_id:0};
const fill={...step,action:'fill',text:'demo'};
const read={action:'get_readable'};
const shot={action:'screenshot'};
test('validatesAllStepsBeforeAnyActionCanRun',async()=>{
  assert.throws(()=>pageSteps([step,{action:'batch'}]),/INVALID_ARGUMENT/);
  assert.throws(()=>pageSteps(Array(9).fill({action:'get_page_info'})),/INVALID_ARGUMENT/);
  const tools=new BrowserTools({ready:()=>assert.fail(),invalidate:()=>{},navigate:async()=>assert.fail(),script:async()=>assert.fail()});
  const companion=chatBrowser(tools,()=>true,async()=>assert.fail());
  const device=chatBrowserActions(tools,companion,()=>true,async()=>assert.fail(),()=>assert.fail()).device;
  const failed=await device.execute('browser_batch',{actions:[step,{action:'scroll',direction:'other'}]},new RunControl());
  assert.equal(failed.code,'INVALID_ARGUMENT');
});
test('fillWithoutTextOrTargetIsRejectedBeforeAnyStepRuns',()=>{
  assert.throws(()=>pageSteps([{...step,action:'fill'}]),/INVALID_ARGUMENT/);
  assert.throws(()=>pageSteps([{action:'fill',text:'sample'}]),/INVALID_ARGUMENT/);
});
test('stopAtUncertainSubmitAndNeverExecuteFollowingAction',async()=>{
  let count=0;
  const result=await runPageSteps(pageSteps([fill,step,step]),new RunControl(),async()=>{
    count++;return count===1?{ok:true}:{ok:false,code:'ACTION_TIMEOUT',data:{operationMayHaveRun:true}};
  });
  assert.equal(count,2);assert.equal(result.data?.completed_count,1);assert.equal(result.data?.failed_index,1);
  assert.equal(result.data?.remaining_count,1);assert.equal(result.data?.operationMayHaveRun,true);
  assert.equal(result.data?.automatic_replay,false);
});
test('lostSubmitContextStopsBatchDespiteAChangedCurrentUrl',async()=>{
  let count=0;
  const result=await runPageSteps(pageSteps([fill,step]),new RunControl(),async()=>{
    count++;return {ok:false,code:'SCRIPT_CONTEXT_CHANGED',data:{operationMayHaveRun:true,status:'unconfirmed',
      outcome:'UNKNOWN',url:'https://fixture.invalid/result'}};
  });
  assert.equal(count,1);assert.equal(result.data?.completed_count,0);assert.equal(result.code,'SCRIPT_CONTEXT_CHANGED');
  assert.equal(result.data?.automatic_replay,false);assert.equal(result.data?.operationMayHaveRun,true);
});
test('pendingDelayedFeedbackStopsBeforeNextInput',async()=>{
  let count=0;
  const result=await runPageSteps(pageSteps([fill,step,read]),new RunControl(),async()=>{
    count++;return count===1?{ok:true}:{ok:false,code:'PENDING_ACTION_FEEDBACK',data:{operationMayHaveRun:false}};
  });
  assert.equal(count,2);assert.equal(result.data?.operationMayHaveRun,true);
  assert.equal(result.data?.failed_step_operation_may_have_run,false);assert.equal(result.code,'PENDING_ACTION_FEEDBACK');
});
test('returnsFinalReadAndOnlyLastImageWithoutRepeatingEarlierBody',async()=>{
  let count=0;
  const result=await runPageSteps(pageSteps([shot,shot,read]),new RunControl(),async()=>{
    count++;return {ok:true,data:{text:'final-'+count},images:count<3?[{type:'image_url',image_url:{url:'image-'+count}}]:[]};
  });
  assert.equal(result.data?.text,'final-3');assert.equal(result.data?.completed_count,3);
  assert.equal(result.images?.length,1);assert.equal(result.images?.[0].image_url?.url,'image-2');
  assert.doesNotMatch(JSON.stringify(result),/final-1|image-1/);
});

interface Node {nodeType:number;tagName?:string;nodeValue?:string;firstChild?:Node;nextSibling?:Node;hidden?:boolean;}
function element(tagName:string,...children:Node[]):Node{
  for(let i=1;i<children.length;i++)children[i-1].nextSibling=children[i];
  return {tagName,nodeType:1,firstChild:children[0]};
}
const text=(nodeValue:string):Node=>({nodeType:3,nodeValue});
test('readable extraction is bounded and preserves absolute urls',()=>{
  const link=Object.assign(element('A',text('guide')),{getAttribute:()=>'/guide'});
  const root=element('MAIN',link,element('SCRIPT',text('avoid script')),element('INPUT',text('avoid form')),
    {...element('DIV',text('avoid hidden')),hidden:true},text(' visible text '),...Array.from({length:8200},()=>text('a')));
  const env={URL,getComputedStyle:()=>({}),document:{baseURI:'https://fixture.test/news',querySelector:()=>root}};
  const script=readableScript(0,8000);
  const result=JSON.parse(vm.runInNewContext(script,env));
  assert.match(result.text,/\[guide\]\(https:\/\/fixture.test\/guide\) visible text/);
  assert.doesNotMatch(result.text,/avoid/);assert.ok(result.visited_nodes<=8001);assert.equal(result.source_truncated,true);
  assert.doesNotMatch(script,/innerText|textContent/);
});
test('scroll script uses instant behavior and reports boundary metrics',()=>{
  const target={scrollHeight:1200,clientHeight:700,scrollTop:0,scrollTo(options:{top:number;behavior:string}){
    assert.equal(options.behavior,'instant');this.scrollTop=options.top;
  }};
  const env={document:{scrollingElement:target}};
  const run=()=>JSON.parse(vm.runInNewContext(scrollScript('down',600),env));
  const first=run();assert.equal(first.max_scroll,500);assert.equal(first.at_bottom,true);assert.equal(first.moved,true);
  assert.equal(run().moved,false);
  const top=JSON.parse(vm.runInNewContext(scrollScript('up',600),env));
  assert.equal(top.at_top,true);assert.equal(top.at_bottom,false);
});
test('browser node pagination reaches visible controls past the old 150 ceiling',async()=>{
  const nodes=Array.from({length:400},(_,i)=>({tagName:'BUTTON',innerText:'button-'+i,
    getBoundingClientRect:()=>({x:5,y:10,left:5,top:10,width:10,height:10,bottom:20,right:15}),getAttribute:()=>''}));
  const env={window:{},location:{href:'https://fixture.test/'},innerWidth:300,innerHeight:200,getComputedStyle:()=>({}),
    document:{title:'fixture',body:{innerText:'Test'},querySelectorAll:()=>nodes}};
  const tools=new BrowserTools({ready:()=>true,invalidate(){},navigate:async()=>{},script:async code=>vm.runInNewContext(code,env)});
  const seen:string[]=[];
  let cursor:number|null=0;
  while(cursor!==null){
    const result=await tools.execute('browser_read',{node_offset:cursor},new RunControl());
    const page=result.data?.page as {nodes:{label:string}[];next_node_offset:number|null};
    assert.ok(page.nodes.length>0);assert.ok(Buffer.byteLength(JSON.stringify(page))<=12288);
    seen.push(...page.nodes.map(item=>item.label));
    if(page.next_node_offset!==null)assert.equal(page.next_node_offset,seen.length);
    cursor=page.next_node_offset;
  }
  assert.deepEqual(seen,nodes.map(node=>node.innerText));
});

test('a user switch during approval stops scrolling even if the restored page has the same URL',async()=>{
  let scripts=0;
  const tools=new BrowserTools({ready:()=>true,invalidate(){},navigate:async()=>{},script:async()=>{scripts++;return '{}';}});
  const approve=async()=>{tools.invalidate();return true;};
  const companion=chatBrowser(tools,()=>true,approve);
  const device=chatBrowserActions(tools,companion,()=>true,approve,()=> 'https://fixture.test/').device;
  const result=await device.execute('browser_batch',{actions:[{action:'scroll',direction:'down'},read]},new RunControl());
  assert.equal(result.ok,false);assert.equal(result.code,'SCRIPT_CONTEXT_CHANGED');assert.equal(scripts,0);
  assert.equal(result.data?.remaining_count,1);
});
