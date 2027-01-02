import { readFileSync } from 'node:fs';
import { runInNewContext } from 'node:vm';
import { test } from 'node:test';
import assert from 'node:assert/strict';
import { ModuleKind, ScriptTarget, transpileModule } from 'typescript';
import * as widget from '../../../entry/src/main/ets/core/pang/shell/chatWidget';

function compile(name:string){
  return transpileModule(readFileSync('entry/src/main/ets/widget/'+name+'.ets','utf8'),
    {compilerOptions:{target:ScriptTarget.ES2022,module:ModuleKind.CommonJS}}).outputText;
}
const bridgeCode=compile('ChatCardBridge');
const abilityCode=compile('ChatCardAbility');
const state={active:1,task:'task',taskTitle:'Working',step:1,total:2,recent:[{id:'chat',title:'Title'}]};
const chats={contentRevision:1,widgetState:()=>state};
interface Publisher {
  refresh(repository:typeof chats,active:(id:string)=>boolean,voice:boolean,configured:boolean,running:boolean):void;
  pending:Promise<void>;
  shortcutPending:Promise<void>;
}
interface Data {firstId:string;firstTitle:string;voice:boolean;large:boolean;active:number}
interface Card {
  onAddForm(input:{parameters?:Record<string,number>}):Data;
  onUpdateForm(id:string):void;
}
function adapter(){
  const store=new Map<string,unknown>();
  const actions:string[]=[];
  let timer:(()=>void)|undefined;
  const errors=new Set<string>();
  function checked(action:string){
    actions.push(action);
    if(errors.has(action))throw Error('platform failure');
  }
  const cards=[{formId:'one',formName:'PangChat',dimension:4},{formId:'two',formName:'PangChat',dimension:2}];
  const modules:Record<string,object>={
    '../core/pang/shell/chatWidget':widget,
    '@kit.ArkData':{preferences:{getPreferencesSync:()=>{
      checked('read');
      return {getSync:(key:string,fallback:unknown)=>store.get(key)??fallback,
        };
    },getPreferences:async()=>{
      checked('read');
      return {put:async(key:string,value:unknown)=>store.set(key,value),flush:async()=>checked('flush')};
    }}},
    '@kit.FormKit':{
      FormExtensionAbility:class {},
      formInfo:{FormDimension:{Dimension_4_4:4},FormParam:{DIMENSION_KEY:'size'}},
      formBindingData:{createFormBindingData:(value:Data)=>value},
      formProvider:{getPublishedRunningFormInfoById:(id:string)=>{
        checked('lookup');
        return Promise.resolve(cards.find(row=>row.formId===id));
      },getPublishedRunningFormInfos:async()=>{checked('list');return cards;},
      updateForm:async(id:string,data:Data)=>checked('update '+id+' '+data.firstId+' '+data.large)}
    },
    '@kit.AbilityKit':{shortcutManager:{
      setShortcutVisibleForSelf:(_:string,value:boolean)=>{checked('shortcut '+value);return Promise.resolve();}
    }}
  };
  const execute=(code:string):object=>{
    const exports={};
    runInNewContext(code,{exports,require:(key:string)=>{assert.ok(modules[key],key);return modules[key];},
      setTimeout:(fn:()=>void)=>{assert.equal(timer,undefined);timer=fn;return 1;}});
    return exports;
  };
  const bridge=execute(bridgeCode) as {ChatCardPublisher:new(context:object)=>Publisher};
  modules['./ChatCardBridge']=bridge;
  const ability=execute(abilityCode) as {default:new()=>Card};
  const card=new ability.default();
  const publisher=new bridge.ChatCardPublisher({});
  async function refresh(voice=true){
    publisher.refresh(chats,()=>true,voice,true,true);
    const tick=timer;timer=undefined;tick?.();
    await Promise.all([publisher.pending,publisher.shortcutPending]);
  }
  return {card,store,actions,errors,cards,refresh};
}
test('empty, damaged or inaccessible preferences show no card data or microphone on first open',()=>{
  const {card,store,errors}=adapter();
  store.set('voice',true);
  for(const value of [undefined,'','{','{}','null',JSON.stringify({...state,recent:'x'}),
    JSON.stringify({...state,active:-1}),JSON.stringify({...state,recent:[null]})]){
    store.set('state',value);
    const first=card.onAddForm({});
    assert.equal(first.firstId,'');assert.equal(first.active,0);assert.equal(first.voice,false);
  }
  store.set('state',JSON.stringify({...state,recent:[{id:'chat',title:'First line\nprivate line'}]}));
  assert.equal(card.onAddForm({}).firstTitle,'First line');
  errors.add('read');
  assert.equal(card.onAddForm({}).voice,false);
  assert.equal(card.onAddForm({}).firstId,'');
});
test('a denied card does not block the next one and unchanged state retries only until published',async()=>{
  const {card,actions,errors,refresh}=adapter();
  errors.add('update one chat true');
  await refresh();
  assert.ok(actions.includes('update two chat false'));
  errors.clear();actions.length=0;
  await refresh();
  assert.deepEqual(actions,['read','flush','list','update one chat true','update two chat false']);
  actions.length=0;
  await refresh();
  assert.deepEqual(actions,[]);
  const opened=card.onAddForm({parameters:{size:4}});
  assert.equal(opened.large,true);assert.equal(opened.voice,true);assert.equal(opened.firstId,'chat');
});
test('preferences, card list and shortcut failures can recover separately on the next home update',async()=>{
  for(const action of ['read','flush','list','shortcut true']){
    const {actions,errors,refresh}=adapter();
    errors.add(action);await refresh();
    errors.clear();actions.length=0;
    await refresh();
    assert.ok(actions.includes(action),action);
    if(action==='shortcut true')assert.deepEqual(actions,[action]);
    else assert.equal(actions.at(-1),'update two chat false');
    actions.length=0;await refresh();
    assert.deepEqual(actions,[]);
  }
});
test('no subscribed cards still caches the home state and form updates tolerate stale ids and SDK errors',async()=>{
  const {actions,cards,card,errors,refresh}=adapter();
  cards.length=0;await refresh(false);
  assert.equal(card.onAddForm({}).firstId,'chat');
  assert.equal(card.onAddForm({}).voice,false);
  actions.length=0;
  card.onUpdateForm('');assert.deepEqual(actions,[]);
  card.onUpdateForm('missing');
  await Promise.resolve();
  errors.add('lookup');card.onUpdateForm('stale');
  errors.clear();cards.push({formId:'new',dimension:4,formName:'PangChat'});
  errors.add('update new chat true');card.onUpdateForm('new');
  await new Promise(resolve=>setImmediate(resolve));
  assert.deepEqual(actions,['lookup','lookup','lookup','read','update new chat true']);
});
