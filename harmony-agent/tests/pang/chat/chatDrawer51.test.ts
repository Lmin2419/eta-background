// Exercise the actual drawer lifecycle without depending on a device's rendering speed.
import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { ModuleKind, ScriptTarget, transpileModule } from 'typescript';
import * as tokens from '../../../entry/src/main/ets/core/eta/tokens';
import * as motion from '../../../entry/src/main/ets/core/eta/conversationPaneMotion';
import * as pangTokens from '../../../entry/src/main/ets/core/eta/pangTokens';

type Animation = {duration?:number;curve:number[];onFinish:()=>void;finishCallbackType?:number};
interface Drawer {
  isOpen:boolean;paneMounted:boolean;paneOffset:number;viewportWidth:number;dragging:boolean;
  getUIContext:()=>{vp2px:(value:number)=>number;animateTo:(opt:Animation,change:()=>void)=>void};
  aboutToAppear():void;aboutToDisappear():void;openChanged():void;currentChanged():void;
  finishDrag(cancelled:boolean):void;revealed():boolean;
}

// Only the declarative layout requires ArkUI. Keep the lifecycle, watches' handlers,
// navigation and actual framework argument order, including the nested close callback.
const file=new URL('../../../entry/src/main/ets/ui/eta/components/ConversationSidePaneScaffold.ets',import.meta.url);
const scaffold=readFileSync(file,'utf8');
const body=scaffold.slice(0,scaffold.indexOf('  build()')).replace('export struct','export class')
  .replace(/@(Component|Prop|State|BuilderParam|Watch\('[^']+'\))/g,'')+'\n}';
const js=transpileModule(body,{compilerOptions:{target:ScriptTarget.ES2022,module:ModuleKind.CommonJS}}).outputText;
function mounted(width:number,density=1){
  const dependencies:Record<string,unknown>={
    '@kit.ArkUI':{curves:{springCurve:(...params:number[])=>params}},
    '../../../platform/EtaKeyboard':{hideKeyboard:()=>{}},
    '../../../core/eta/tokens':tokens,'../../../core/eta/pangTokens':pangTokens,
    '../../../core/eta/conversationPaneMotion':motion,'./EtaCard':{EmptyEtaSlot:()=>{}},
    '../../../platform/EtaHaptics':{EtaHaptics:{perform:()=>{}}},
    '../../../core/eta/hapticFeedback':{EtaHaptic:{GestureEnd:'end'}}
  };
  const exports={} as {ConversationSidePaneScaffold:new()=>Drawer};
  const finish={LOGICALLY:1,REMOVED:0};
  new Function('exports','require','FinishCallbackType',js)(exports,(key:string)=>dependencies[key],finish);
  const pane=new exports.ConversationSidePaneScaffold(),requests:Animation[]=[];
  pane.getUIContext=()=>({vp2px:v=>density*v,animateTo:(opt,change)=>{requests.push(opt);change();}});
  pane.viewportWidth=width;
  pane.aboutToAppear();
  const setOpen=(show:boolean)=>{pane.isOpen=show;pane.openChanged();return requests.at(-1)!;};
  return {pane,setOpen,requests};
}

test('the model title drawer in the 632vp workspace closes inside the detail viewport',()=>{
  const {pane,setOpen}=mounted(320);
  const open=setOpen(true);
  assert.equal(pane.paneOffset,320*.84);open.onFinish();
  assert.equal(pane.paneMounted,true);
  const close=setOpen(false);
  assert.equal(pane.revealed(),false);
  // Keep the panel drawn through the slide, then unmount even if the SDK
  // delivers its completion twice, as in the device's late-finish recovery.
  assert.equal(pane.paneMounted,true);
  const [v,m,k,c]=close.curve;
  assert.deepEqual([v,m,k],[0,1,420]);
  assert.ok(Math.abs(c-2*.86*Math.sqrt(420))<1e-8);
  assert.equal(close.finishCallbackType,1);
  const duration=close.duration??1000;
  assert.ok(duration>0);
  const remaining=320*.84*Math.exp(-.86*Math.sqrt(k)*duration/1000)/Math.sqrt(1-.86**2);
  assert.ok(remaining<=.5);
  assert.ok(duration*2<1400,'the late completion must still precede the original 1.4s check');
  close.onFinish();close.onFinish();
  assert.equal(pane.paneMounted,false);
});

test('late close cannot remove a reopened drawer, a drag, or a panel on the next route',()=>{
  const {pane,setOpen,requests}=mounted(411,3);
  setOpen(true).onFinish();
  const first=setOpen(false);
  setOpen(true);first.onFinish();
  assert.equal(pane.paneMounted,true);
  const second=setOpen(false);
  pane.dragging=true;second.onFinish();
  assert.equal(pane.paneMounted,true);
  pane.paneOffset=.25;
  assert.equal(pane.revealed(),true,'the visibility threshold is in pixels');
  pane.finishDrag(true);
  const drag=requests.at(-1)!;
  assert.ok(drag.duration!<second.duration!);
  pane.currentChanged();
  assert.equal(pane.paneMounted,false);
  setOpen(true);drag.onFinish();
  assert.equal(pane.paneMounted,true);
  const last=setOpen(false);
  pane.aboutToDisappear();last.onFinish();
  assert.equal(pane.paneMounted,true);
});

test('a cancelled subpixel drag unmounts without relying on a no-op animation',()=>{
  const {pane,requests}=mounted(320,2);
  pane.paneMounted=true;pane.dragging=true;pane.paneOffset=.25;
  assert.equal(pane.revealed(),false);
  pane.finishDrag(true);
  assert.equal(pane.paneOffset,0);
  assert.equal(pane.paneMounted,false);
  assert.equal(requests.length,0);
});
