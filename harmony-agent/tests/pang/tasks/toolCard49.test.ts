import test from 'node:test';
import assert from 'node:assert/strict';
import {projectToolSections,toolDestination,sharedToolRequirement} from '../../../entry/src/main/ets/core/pang/tools/toolCapabilities';

test('ToolCard opens the existing service, browser and image pages, not a second configuration form',()=>{
 const access={browser:true,notifications:true};
 assert.equal(toolDestination({name:'web_search',available:true},access),'WebToolsSettings');
 assert.equal(toolDestination({name:'web_fetch',available:true},access),'WebToolsSettings');
 assert.equal(toolDestination({name:'browser_use',available:true},access),'Browser');
 assert.equal(toolDestination({name:'generate_image',available:true},access),'ImageGenSettings');
 assert.equal(toolDestination({name:'generate_image',available:false},access),undefined);
});
test('common requirement counts available cards only, lists and cancellation do not need notification delivery',()=>{
 const groups=projectToolSections({reminders:true,images:true,workspace:true,memory:true,roles:true},false).flatMap(s=>s.groups);
 const access={browser:false,notifications:false};
 const web=groups.find(g=>g.id==='web')!;
 assert.deepEqual(sharedToolRequirement(web,access),{destination:'Tools',count:3});
 assert.equal(sharedToolRequirement(web,{...access,browser:true}),undefined);
 assert.equal(sharedToolRequirement({...web,entries:web.entries.map((entry,index)=>({...entry,available:index>0}))},access),undefined);
 const device=groups.find(g=>g.id==='device_direct')!;
 assert.equal(sharedToolRequirement(device,access),undefined);
 for(const entry of device.entries){
   assert.equal(toolDestination(entry,access),entry.name==='set_reminder'?'Permissions':undefined);
   assert.equal(toolDestination(entry,{...access,notifications:true}),undefined);
 }
});
