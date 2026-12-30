import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { ModuleKind, ScriptTarget, transpileModule } from 'typescript';
import { sameLocalProjectDeletionTarget } from '../../../entry/src/main/ets/core/eta/presentation/localProjects';

function source(path:string):string{
  return readFileSync(new URL('../../../entry/src/main/ets/ui/'+path+'.ets',import.meta.url),'utf8');
}
function mount<T>(logic:string,globals:Record<string,unknown>={}):T{
  const js=transpileModule('export class Harness{'+logic+'}',{
    compilerOptions:{target:ScriptTarget.ES2022,module:ModuleKind.CommonJS}
  }).outputText;
  const result={} as {Harness:new()=>T};
  new Function('exports',...Object.keys(globals),js)(result,...Object.values(globals));
  return new result.Harness();
}
interface Choice{
  modelMenu:boolean;modelSheet:boolean;actionsEnabled:boolean;
  controller:{ports:{chats:{selectedId:string}};requestMessageMutation:(...args:string[])=>void};
  selection:{active:boolean};message:{id:string;kind:string;isStreaming:boolean};
  menuSelectionConversation:string;menuSelectionMessage:string;menuText:string;content:()=>string;
  pickReplyModel(key:string):void;finishReplyModel(sheet:boolean):void;
}
function model(sheet:boolean){
  const code=source('eta/components/ChatMessageItem');
  const choice=mount<Choice>(code.slice(code.indexOf('  private pickReplyModel('),code.indexOf('  private searchReplyModels(')));
  const requests:string[][]=[];
  choice.modelMenu=!sheet;choice.modelSheet=sheet;choice.actionsEnabled=true;
  choice.controller={ports:{chats:{selectedId:'chat'}},requestMessageMutation:(...args)=>{requests.push(args);}};
  choice.selection={active:false};choice.message={id:'old-answer',kind:'assistant',isStreaming:false};
  choice.menuSelectionConversation='chat';choice.menuSelectionMessage='old-answer';
  choice.menuText='answer';choice.content=()=>'answer';
  return {choice,requests};
}
test('both choosers wait for their own dismissal before allowing an earlier-turn confirmation',()=>{
  for(const sheet of [true,false]){
    const {choice,requests}=model(sheet);
    choice.pickReplyModel('one');choice.pickReplyModel('other');
    assert.equal(choice.modelMenu,false);assert.equal(choice.modelSheet,false);
    choice.finishReplyModel(!sheet);assert.deepEqual(requests,[]);
    choice.finishReplyModel(sheet);choice.finishReplyModel(sheet);
    assert.deepEqual(requests,[['old-answer','regenerate','one']]);
    const cancelled=model(sheet);cancelled.choice.finishReplyModel(sheet);assert.deepEqual(cancelled.requests,[]);
  }
});
test('closing a stale chooser never retries a changed answer or an unrelated conversation',()=>{
  for(const change of [
    (c:Choice)=>{c.message.id='new';},(c:Choice)=>{c.message.isStreaming=true;},
    (c:Choice)=>{c.content=()=>'new answer';},(c:Choice)=>{c.selection.active=true;},
    (c:Choice)=>{c.controller.ports.chats.selectedId='other';},(c:Choice)=>{c.actionsEnabled=false;}
  ]){
    const {choice,requests}=model(true);
    choice.pickReplyModel('one');change(choice);choice.finishReplyModel(true);
    assert.deepEqual(requests,[]);
  }
});

interface Header{
  open:boolean;dialogFailed:boolean;group:{id:string;name:string;createdAt:number;updatedAt:number};
  owner:object;menu():void;edit(remove:boolean):void;finishOptions():void;aboutToDisappear():void;selectGroup(edit:boolean):void;
}
function group(){
  const code=source('pang/chat/ConversationGroupDialogs');
  const section=code.slice(code.indexOf('export struct PaneGroupHeader'),code.indexOf('  private directory():string'));
  const calls:string[]=[],members=['c1'];
  let fail=false;
  class Dialog {
    constructor(private params:{builder:{deletion?:{memberIds:string[]}}}){}
    open(){
      if(fail)throw Error('window unavailable');
      calls.push(this.params.builder.deletion?'delete':'rename');
    }
    close(){calls.push('closed');}
  }
  const header=mount<Header>(section.slice(section.indexOf('  @State private open:')).replaceAll('@State ',''),{
    CustomDialogController:Dialog,PaneGroupDialog:(options:object)=>options,sameLocalProjectDeletionTarget
  });
  const item={id:'group',name:'work',createdAt:1,updatedAt:2};
  header.group={...item};
  header.owner={
    log:(area:string,text:string)=>calls.push(area+' '+text),
    editPaneGroup:()=>calls.push('edit'),startPaneGroupChat:()=>calls.push('start'),
    ports:{chats:{
      groupOrderTarget:()=>({...item,orderedIds:['group']}),
      projectChoices:()=>[{...item}],
      groupDeletionTarget:()=>({...item,memberIds:[...members],count:members.length})
    }}
  };
  header.menu();
  return {header,calls,item,members,reject:(value:boolean)=>{fail=value;}};
}
test('group rename, delete and navigation use one closing receipt and keep the original action',()=>{
  for(const action of ['delete','rename','edit','start']){
    const {header,calls}=group();
    if(action==='delete'||action==='rename')header.edit(action==='delete');
    else header.selectGroup(action==='edit');
    header.edit(true);header.menu();
    assert.deepEqual(calls,[]);assert.equal(header.open,false);
    header.finishOptions();header.finishOptions();
    assert.deepEqual(calls,[action]);
  }
  const {header,calls}=group();header.edit(true);header.aboutToDisappear();header.finishOptions();
  assert.deepEqual(calls,[]);
});
test('changed membership or a failed window leaves a visible group error and allows retry',()=>{
  for(const mode of ['members','project','window']){
    const {header,calls,members,item,reject}=group();
    header.edit(true);
    if(mode==='members')members[0]='c2';
    if(mode==='project')item.updatedAt=3;
    if(mode==='window')reject(true);
    header.finishOptions();
    assert.equal(header.dialogFailed,true);
    assert.deepEqual(calls,mode==='window'?['ui chat.group.dialog.open']:[]);
    reject(false);header.group={...item};header.menu();assert.equal(header.dialogFailed,false);
    header.edit(false);header.finishOptions();
    assert.equal(calls.at(-1),'rename');
  }
});

interface PaneRow {
  moving:boolean;item:{id:string;isArchived?:boolean;isActiveRun?:boolean};busy:boolean;controller:object;
  afterMenu(action:()=>void):void;finishMenu():void;createGroup():void;finishMove():void;aboutToDisappear():void;
  getUIContext:()=>object;
}
function paneRow(){
  const code=source('eta/components/ConversationPanePanel');
  const logic=code.slice(code.indexOf('  private pendingMenu?'),code.indexOf('  @Builder private picker()')).replaceAll('@State ','');
  const opened:string[]=[],log:string[]=[];
  let fail=false;
  class Dialog {
    constructor(private params:{builder:{ids:string[]}}){}
    open(){
      if(fail)throw Error('window unavailable');
      opened.push(...this.params.builder.ids);
    }
    close(){}
  }
  const row=mount<PaneRow>(logic,{CustomDialogController:Dialog,PaneGroupDialog:(o:object)=>o,'$r':(id:string)=>id});
  row.item={id:'chat'};
  row.getUIContext=()=>({getPromptAction:()=>({showToast:()=>log.push('notice')})});
  row.controller={ports:{chats:{get:(id:string)=>id==='chat'}},log:(_area:string,stage:string)=>log.push(stage)};
  return {row,opened,log,reject:(value:boolean)=>{fail=value;}};
}
test('single-row move waits independently for the context menu and group sheet, including window failure and retry',()=>{
  const {row,opened,log,reject}=paneRow();
  const move=()=>row.afterMenu(()=>{row.moving=true;});
  move();row.afterMenu(()=>{throw Error('second command');});
  assert.equal(row.moving,false);row.finishMenu();row.finishMenu();assert.equal(row.moving,true);
  row.createGroup();assert.equal(row.moving,false);assert.deepEqual(opened,[]);
  reject(true);row.finishMove();assert.deepEqual(log,['chat.group.create.open','notice']);
  reject(false);move();row.finishMenu();row.createGroup();row.finishMove();row.finishMove();
  assert.deepEqual(opened,['chat']);
});
test('moving or archiving a row during dismissal does not retarget a delayed confirmation',()=>{
  for(const changed of ['row','archived','disposed','busy']){
    const {row,opened}=paneRow();
    row.afterMenu(()=>{throw Error('wrong destination');});
    if(changed==='row')row.item.id='other';
    if(changed==='archived')row.item.isArchived=true;
    if(changed==='disposed')row.aboutToDisappear();
    if(changed==='busy')row.busy=true;
    row.finishMenu();assert.deepEqual(opened,[]);
  }
  const {row,opened}=paneRow();row.moving=true;row.createGroup();row.item.isActiveRun=true;row.finishMove();
  assert.deepEqual(opened,[]);
});
test('rename callbacks keep draft edits local to the original conversation',async()=>{
  const {previewController}=await import('../../../entry/src/main/ets/core/foundation/previewFixture');
  const c=previewController();await c.initialize();
  const chats=c.ports.chats,id=chats.selectedId;
  await chats.begin(id,'original','示例模型','preview','chat','rename-test');
  await chats.finish(id,'rename-test','completed','completed answer');
  c.requestPaneMutation(id,'rename');
  c.paneRenameInput('renamed',id);
  c.paneRenameInput('wrong row','different');
  assert.equal(c.snapshot().paneMutation?.input,'renamed');
  await c.confirmPaneMutation();await c.flush();
  assert.equal(chats.get(id)?.title,'renamed');
  c.requestPaneMutation(id,'delete');c.paneRenameInput('too late',id);
  assert.equal(c.snapshot().paneMutation?.input,'renamed');
  c.dismissPaneMutation();assert.equal(chats.get(id)?.title,'renamed');
});
interface PaneDialogHost{
  state:{paneMutation:{id:string;kind:string}|null};controller:object;syncDialog():void;
  getUIContext:()=>object;shown:string;
}
test('a rejected rename or delete window releases the action and late cancellation leaves the new request alone',()=>{
  const code=source('eta/components/ConversationPanePanel');
  const logic=code.slice(code.indexOf('  private syncDialog()'),code.indexOf('  @Builder private section('));
  for(const kind of ['delete','rename']){
    let fail=true;
    const windows:{cancel:()=>void}[]=[],seen:string[]=[];
    class Dialog{
      constructor(private config:{cancel:()=>void}){}
      open(){
        if(fail)throw Error('window unavailable');
        windows.push(this.config);
      }
    }
    const pane=mount<PaneDialogHost>(logic,{CustomDialogController:Dialog,ownsPaneMutation:()=>true,
      RenameConversationDialog:(o:object)=>o,DeleteConversationDialog:(o:object)=>o,'$r':(id:string)=>id});
    pane.getUIContext=()=>({getPromptAction:()=>({showToast:()=>seen.push('notice')})});
    pane.state={paneMutation:{id:'first',kind}};
    pane.controller={snapshot:()=>pane.state,log:(_area:string,stage:string)=>seen.push(stage),
      dismissPaneMutation:()=>{pane.state.paneMutation=null;}};
    pane.syncDialog();assert.equal(pane.state.paneMutation,null);assert.equal(pane.shown,'');
    assert.deepEqual(seen,['chat.conversation.dialog.open','notice']);
    fail=false;pane.state.paneMutation={id:'first',kind};pane.syncDialog();pane.syncDialog();assert.equal(windows.length,1);
    pane.state.paneMutation={id:'second',kind};pane.syncDialog();windows[0].cancel();
    assert.equal(pane.state.paneMutation.id,'second');windows[1].cancel();assert.equal(pane.state.paneMutation,null);
  }
});
