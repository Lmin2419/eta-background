// DesktopLinkSettingsSections.kt @ bc970716. Exercise the actual ArkUI route
// projection with an in-memory NavPathStack. No app state is serialized here.
import assert from 'node:assert/strict';
import {readFileSync} from 'node:fs';
import test from 'node:test';
import {runInNewContext} from 'node:vm';
import {ScriptTarget,transpileModule} from 'typescript';
import {EtaShellNavigation,localPanelDestination} from '../../../entry/src/main/ets/core/eta/etaShellNavigation';
import {AppRouteName,encodeRoute} from '../../../entry/src/main/ets/core/eta/routes';
import {linePageIdentity} from '../../../entry/src/main/ets/core/pang/base/linePages';

const source=readFileSync('entry/src/main/ets/ui/eta/navigation/AgentAppShell.ets','utf8');
const start=source.indexOf('    const routes = this.state.routes.slice(1);');
const end=source.indexOf('  private nativePop(',start);
assert.ok(start>=0&&end>start);
const script=transpileModule('class Shell {sync(){'+source.slice(start,end)+'} new Shell()',
  {compilerOptions:{target:ScriptTarget.ES2022}}).outputText;
class Path {
  constructor(readonly name:string,readonly param:string){}
}
function projection(nav:EtaShellNavigation){
  let paths:Path[]=[];
  const shell=Object.assign(runInNewContext(script,{NavPathInfo:Path,AppRouteName,encodeRoute,
    linePageIdentity,SPECIAL_SCREENS:{},localPanelDestination}),{
    controller:{navigation:nav},localPanelIdentity:()=>'',pathKey:'',syncing:false,
    pathStack:{getPathStack:()=>paths,setPathStack:(next:Path[])=>{paths=Array.from(next);}}
  });
  return ()=>{
    shell.state={routes:nav.routes,screen:nav.screen,localPanel:nav.localPanel,linePages:nav.linePages.snapshot()};
    shell.sync();
    return paths;
  };
}

for(const home of [true,false]){
  test('native back preserves both parent entries across repeated visits from '+(home?'home':'settings'),()=>{
    const nav=new EtaShellNavigation(),show=projection(nav);
    if(home){
      assert.ok(nav.linePages.open('DesktopSessions'));
      assert.ok(nav.linePages.open('DesktopBridgeSettings'));
    }else{
      nav.push('settings');
      assert.ok(nav.selectWorkspaceSettingsCategory('Computer',['Computer']));
    }
    const parents=show();
    assert.equal(parents.length,2);
    for(let i=0;i<2;i++){
      nav.appearance();
      const opened=show();
      assert.equal(opened.length,3);
      assert.equal(opened[0],parents[0]);
      assert.equal(opened[1],parents[1]);
      assert.equal(opened[2].name,AppRouteName.AppearanceSettings);
      assert.ok(nav.back());
      const restored=show();
      assert.equal(restored.length,2);
      assert.equal(restored[0],parents[0]);
      assert.equal(restored[1],parents[1]);
    }
    assert.ok(nav.back());
    assert.equal(show().length,1);
    assert.equal(show()[0],parents[0]);
    assert.ok(nav.back());
    assert.deepEqual(show(),[]);
  });
}
test('restoring the same appearance route drops retained desktop entries even if the visible page did not change',()=>{
  const nav=new EtaShellNavigation(),show=projection(nav);
  assert.ok(nav.linePages.open('DesktopBridgeSettings'));
  show();
  nav.appearance();
  assert.equal(show().length,2);
  const encoded=nav.eta.saveStack();
  assert.ok(!encoded.includes('DesktopBridgeSettings'));
  assert.ok(nav.restore(encoded));
  assert.deepEqual(show().map(p=>p.name),[AppRouteName.AppearanceSettings]);
  assert.ok(nav.back());
  assert.deepEqual(show(),[]);
});
