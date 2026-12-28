// Exercise both memory catalogs through Home, runtime tool calls and a new
// repository. All stories, approvals, model replies and storage are synthetic.
import assert from 'node:assert/strict';
import test from 'node:test';
import {createHash} from 'node:crypto';
import {ConversationRepository} from '../../../entry/src/main/ets/core/conversations';
import {AgentMemoryRepository} from '../../../entry/src/main/ets/core/eta/memory/agentMemoryRepository';
import {FoundationController} from '../../../entry/src/main/ets/core/foundation/controller';
import {previewController} from '../../../entry/src/main/ets/core/foundation/previewFixture';
import {chatToolSteps} from '../../../entry/src/main/ets/core/pang/chat/chatToolSteps';
import {PangLocalRoleRepository} from '../../../entry/src/main/ets/core/role/localRoleLibrary';

function file(raw=''){
  return {read:async()=>raw,write:async(text:string)=>{raw=text;}};
}
const digest=async(text:string)=>createHash('sha256').update(text).digest('hex');
function answer(name='',args:object={}){
  const tool_calls=[{id:'call_'+name,type:'function',function:{name,arguments:JSON.stringify(args)}}];
  return JSON.stringify({choices:[{message:{role:'assistant',...(name?{content:null,tool_calls}:{content:'finished'})},
    finish_reason:name?'tool_calls':'stop'}]});
}

for(const character of [false,true])for(const allow of [false,true]){
  const prefix=character?'character_memory_':'memory_';
  const names=[prefix+'get',prefix+'write'];
  test(names.join(' then ')+' with '+(allow?'approval':'denial')+' shows both live steps and reopens the correct notebook',async()=>{
    const privateNote='personal notebook fixture',storyNote='chapter notebook fixture',otherNote='unrelated notebook fixture';
    const added='only the new line';
    const personal=file(privateNote),notes=file(),db=file();
    const preview=previewController();
    const makeRoles=()=>new PangLocalRoleRepository(notes,preview.ports.uuid);
    const makeMemory=()=>new AgentMemoryRepository(personal,digest,file());
    const chats=new ConversationRepository(db,preview.ports.uuid);
    const roles=makeRoles();
    const first=(await roles.save({name:'First',description:'Fiction'},null)).record;
    const second=(await roles.save({name:'Second',description:'Separate'},null)).record;
    assert.ok(await roles.saveMemory(first.id,storyNote,''));
    assert.ok(await roles.saveMemory(second.id,otherNote,''));
    const running=new Map<string,string>();
    const approvals:{id:string;args:Record<string,unknown>;running:string[]}[]=[];
    const requests:string[]=[];
    const controller=new FoundationController({...preview.ports,chats,localRoles:roles,memory:makeMemory(),
      load:async()=>{await preview.ports.load();await chats.load();},
      approveMemory:async(id,_label,args)=>{
        approvals.push({id,args,running:[...running.values()]});
        return allow;
      },
      transport:()=>({cancel(){},async post(_url,_headers,body){
        requests.push(body);
        if(requests.length===1)return answer(names[0],{query:'notebook'});
        if(requests.length===2){
          const history=JSON.parse(body).messages;
          const previous=JSON.parse(history.at(-1).content);
          return answer(names[1],{mode:'append',revision:previous.data.revision,content:added});
        }
        return answer();
      }})
    });
    await controller.initialize();
    controller.ports.profiles.document.profiles[0].streaming=false;
    assert.equal(controller.snapshot().screen,'chat');
    if(character){
      controller.navigate('settings');
      controller.openSettingsCategory('Tools');
      assert.ok(controller.openLinePage('Characters'));
      assert.ok(controller.openLinePage('CharacterDetail',first.id));
      assert.ok(await controller.startCharacterChat(first,false));
    }
    const id=controller.snapshot().chat.id;
    const off=controller.subscribe(()=>{
      for(const card of controller.runtime.projection(id)){
        if(card.kind==='tool'&&card.status==='Running')running.set(card.id,card.toolName);
      }
    });
    try{
      controller.runtime.start(id,'remember','preview','示例模型');
      await controller.runtime.idle();
    }finally{off();}
    assert.equal(requests.length,3);
    const catalog=JSON.parse(requests[0]).tools.map((entry:{function:{name:string}})=>entry.function.name);
    assert.ok(names.every(name=>catalog.includes(name)));
    assert.equal(catalog.includes('memory_write'),!character);
    assert.equal(catalog.includes('character_memory_write'),character);
    assert.ok(requests.every(text=>!text.includes(otherNote)));
    const results=requests.slice(1).map(text=>JSON.parse(JSON.parse(text).messages.at(-1).content));
    assert.equal(results[0].ok,true);
    assert.ok(results[0].data.content.includes(character?storyNote:privateNote));
    assert.equal(results[1].ok,allow);
    if(!allow)assert.equal(results[1].code,'DENIED');
    assert.deepEqual([...running.values()],names);
    assert.deepEqual(approvals,[{id,args:{新增内容:added},running:names}]);

    const reopened=new ConversationRepository(db,preview.ports.uuid);
    await reopened.load();
    const chat=reopened.get(id)!;
    const turn=chat.turns[0];
    assert.equal(turn.status,'completed');
    assert.equal(turn.reply,'finished');
    assert.equal(chat.story?.characterId,character?first.id:undefined);
    const cards=chatToolSteps(chat).get(turn.id)!;
    assert.deepEqual(cards.map(card=>card.toolName),names);
    assert.deepEqual(cards.map(card=>card.status),['Success',allow?'Success':'Failed']);
    assert.doesNotMatch(await db.read(),/notebook fixture|only the new line/);
    const saved=(await makeRoles().notes()).memories;
    assert.equal(saved.find(row=>row.characterId===second.id)?.memoryMd,otherNote);
    assert.equal(saved.find(row=>row.characterId===first.id)?.memoryMd,storyNote+(character&&allow?'\n'+added:''));
    assert.equal((await makeMemory().snapshot()).content,privateNote+(!character&&allow?'\n'+added:''));
  });
}
