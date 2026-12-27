// Own-app transient navigation only. No device, external route or network.
import test from 'node:test';
import assert from 'node:assert/strict';
import { EtaShellNavigation } from '../../../entry/src/main/ets/core/eta/etaShellNavigation';
import { PangSettingsCategoryKey } from '../../../entry/src/main/ets/core/pang/base/routeContract';
import { FoundationController } from '../../../entry/src/main/ets/core/foundation/controller';
import { ConversationRepository } from '../../../entry/src/main/ets/core/conversations';
import { ProfileRepository } from '../../../entry/src/main/ets/core/profiles';
import { DraftRepository } from '../../../entry/src/main/ets/core/drafts';
import { PangLocalRoleRepository } from '../../../entry/src/main/ets/core/role/localRoleLibrary';

class Storage {raw='';async read(){return this.raw;}async write(value:string){this.raw=value;}}
async function fixture(withRoles=false){
  let next=0,calls=0;const id=()=>`local-${++next}`;
  const chats=new ConversationRepository(new Storage(),id);
  const profiles=new ProfileRepository(new Storage(),{get:async()=>'',put:async()=>{},remove:async()=>{}},id);
  const drafts=new DraftRepository(new Storage());
  const roles=withRoles?new PangLocalRoleRepository(new Storage(),id):undefined;
  const reject=async()=>{calls++;throw new Error('unexpected synthetic request');};
  const c=new FoundationController({chats,profiles,drafts,localRoles:roles,load:async()=>{await profiles.load();await chats.load();await drafts.load();},transport:()=>({get:reject,post:reject,cancel:()=>{}}),uuid:id});
  await c.initialize();return {c,chats,roles,requests:()=>calls};
}
test('History/archive returns to original pane or home without adding serialized routes',()=>{
  for(const origin of [false,true]){
    const n=new EtaShellNavigation();n.drawer=origin;const before=n.eta.saveStack();
    assert.equal(n.openArchive(),false);assert.equal(n.openHistory(),true);assert.equal(n.drawer,false);
    assert.deepEqual(n.localPanel,{kind:'history'});assert.equal(n.openLocalSearch(),false);
    assert.equal(n.openArchive(),true);assert.deepEqual(n.localPanel,{kind:'archive'});
    n.sheet='models';assert.equal(n.back(),true);assert.equal(n.sheet,'none');assert.deepEqual(n.localPanel,{kind:'archive'});
    assert.equal(n.back(),true);assert.deepEqual(n.localPanel,{kind:'history'});
    assert.equal(n.back(),true);assert.equal(n.localPanel,null);assert.equal(n.drawer,origin);assert.equal(n.eta.saveStack(),before);
    if(origin)assert.equal(n.back(),true);assert.equal(n.back(),false);
  }
});
test('Typed own Settings category and local Search reject unknown keys and restore only existing stack',()=>{
  const n=new EtaShellNavigation();assert.equal(n.openSettingsCategory('General'),false);
  assert.equal(n.openLocalSearch(),true);assert.deepEqual(n.localPanel,{kind:'localSearch'});
  assert.equal(n.openSettingsCategory('file:///not-a-category' as PangSettingsCategoryKey),false);
  assert.equal(n.openSettingsCategory('Models'),true);assert.equal(n.screen,'settings');assert.deepEqual(n.localPanel,{kind:'settingsCategory',category:'Models'});
  assert.equal(n.openHistory(),false);assert.equal(n.openSettingsCategory('General'),false);
  const saved=n.eta.saveStack();assert.equal(saved.includes('settingsCategory'),false);assert.equal(saved.includes('Models'),false);
  assert.equal(n.back(),true);assert.equal(n.screen,'settings');assert.equal(n.localPanel,null);
  assert.equal(n.openSettingsCategory('General'),true);assert.equal(n.restore(saved),true);assert.equal(n.localPanel,null);assert.equal(n.screen,'settings');
  assert.equal(n.back(),true);assert.equal(n.screen,'chat');n.drawer=true;assert.equal(n.openLocalSearch(),true);assert.equal(n.back(),true);assert.equal(n.drawer,true);
});
test('Existing native route transitions close transient panel without changing old route or sheet back',()=>{
  const n=new EtaShellNavigation();n.openHistory();n.push('providers');assert.equal(n.localPanel,null);assert.equal(n.screen,'providers');
  n.provider('local-test');n.sheet='catalog';assert.equal(n.back(),true);assert.equal(n.screen,'provider');assert.equal(n.back(),true);assert.equal(n.screen,'providers');assert.equal(n.back(),true);assert.equal(n.screen,'chat');
});
test('Controller cancels owning confirmation before History/Archive and never commits delete',async()=>{
  const {c,chats,requests}=await fixture();const id=c.snapshot().chat.id;
  c.drawer(true);assert.equal(c.openHistory(),true);assert.equal(c.openArchive(),true);
  c.requestPaneMutation(id,'delete');assert.equal(c.openSettingsCategory('General'),false);assert.ok(c.snapshot().paneMutation);
  assert.equal(c.back(),true);assert.equal(c.snapshot().paneMutation,null);assert.deepEqual(c.snapshot().localPanel,{kind:'archive'});assert.ok(chats.get(id));
  assert.equal(c.back(),true);assert.deepEqual(c.snapshot().localPanel,{kind:'history'});assert.equal(c.back(),true);assert.equal(c.snapshot().drawer,true);assert.equal(requests(),0);
});
test('Controller selection and explicit new conversation clear transient panel, failed selection stays put',async()=>{
  const {c,chats,requests}=await fixture();const first=c.snapshot().chat.id;
  c.drawer(true);c.openHistory();await c.selectConversation('missing-local');assert.deepEqual(c.snapshot().localPanel,{kind:'history'});assert.equal(c.snapshot().chat.id,first);
  await c.selectConversation(first);assert.equal(c.snapshot().localPanel,null);assert.equal(c.snapshot().drawer,false);assert.equal(c.snapshot().screen,'chat');
  c.openLocalSearch();await c.newConversation();assert.equal(c.snapshot().localPanel,null);assert.ok(chats.get(first));assert.equal(requests(),0);
  c.navigate('settings');assert.equal(c.openSettingsCategory('General'),true);assert.equal(c.snapshot().screen,'settings');assert.equal(c.back(),true);assert.equal(c.snapshot().localPanel,null);assert.equal(c.snapshot().screen,'settings');
});

test('Reviewed local settings children restore the typed category only after actual parent returns',()=>{
  const n=new EtaShellNavigation();n.push('settings');assert.equal(n.openSettingsCategory('Models'),true);
  n.push('providers');assert.equal(n.localPanel,null);n.provider('local-test');n.sheet='catalog';assert.equal(n.back(),true);assert.equal(n.screen,'provider');assert.equal(n.localPanel,null);
  assert.equal(n.back(),true);assert.equal(n.screen,'providers');assert.equal(n.localPanel,null);
  assert.equal(n.back(),true);assert.equal(n.screen,'settings');assert.deepEqual(n.localPanel,{kind:'settingsCategory',category:'Models'});
  for(const child of ['localImport','backupInventory','localDiagnostics','localRoles','localUsage'] as const){
    n.back();n.openSettingsCategory('About');n.push(child);assert.equal(n.localPanel,null);assert.equal(n.screen,child);
    assert.equal(n.back(),true);assert.equal(n.screen,'settings');assert.deepEqual(n.localPanel,{kind:'settingsCategory',category:'About'});
  }
  n.back();n.openSettingsCategory('General');n.appearance();assert.equal(n.localPanel,null);n.back();assert.deepEqual(n.localPanel,{kind:'settingsCategory',category:'General'});
  n.back();n.openSettingsCategory('Conversation');n.memory();assert.equal(n.localPanel,null);n.back();assert.deepEqual(n.localPanel,{kind:'settingsCategory',category:'Conversation'});
  n.push('chat');assert.equal(n.localPanel,null);assert.equal(n.screen,'chat');n.push('settings');assert.equal(n.localPanel,null);
});
test('Real typed search/archive query clears on own Back/selection but not failed selection or dialog dismissal',async()=>{
  const {c,requests}=await fixture();const id=c.snapshot().chat.id;
  c.searchConversations('stale');assert.equal(c.openLocalSearch(),true);assert.equal(c.snapshot().search,'');
  c.searchConversations('user local');await c.selectConversation('missing-local');assert.equal(c.snapshot().search,'user local');assert.deepEqual(c.snapshot().localPanel,{kind:'localSearch'});
  assert.equal(c.back(),true);assert.equal(c.snapshot().search,'');c.drawer(true);c.openHistory();c.searchConversations('history query');
  c.requestPaneMutation(id,'delete');c.back();assert.equal(c.snapshot().search,'history query');assert.deepEqual(c.snapshot().localPanel,{kind:'history'});
  c.openArchive();assert.equal(c.snapshot().search,'');c.searchConversations('archive query');c.back();assert.equal(c.snapshot().search,'');assert.deepEqual(c.snapshot().localPanel,{kind:'history'});
  c.searchConversations('selection');await c.selectConversation(id);assert.equal(c.snapshot().search,'');assert.equal(c.snapshot().localPanel,null);assert.equal(requests(),0);
});

test('A valid typed search setting opens only its category and clears query without mutating preferences',async()=>{
  const {c,requests}=await fixture();const before=c.snapshot().runtimePreferences;
  assert.equal(c.openLocalSearch(),true);c.searchConversations('appearance');
  assert.equal(c.openSettingsCategory('not-a-category' as PangSettingsCategoryKey),false);assert.equal(c.snapshot().search,'appearance');
  assert.equal(c.openSettingsCategory('General'),true);assert.deepEqual(c.snapshot().localPanel,{kind:'settingsCategory',category:'General'});assert.equal(c.snapshot().search,'');
  assert.deepEqual(c.snapshot().runtimePreferences,before);assert.equal(requests(),0);
});


test('Fixed local settings leaf routes require the actual typed category and do not mutate data',async()=>{
  const {c,chats,roles,requests}=await fixture(true);const before=chats.snapshot();
  assert.equal(c.openLocalImportFromSettings(),false);assert.equal(c.openBackupInventoryFromSettings(),false);
  assert.equal(c.openLocalDiagnosticsFromSettings(),false);assert.equal(c.openLocalRolesFromSettings(),false);
  c.navigate('settings');c.openSettingsCategory('General');assert.equal(c.openLocalImportFromSettings(),false);assert.equal(c.openLocalRolesFromSettings(),false);c.back();
  c.openSettingsCategory('About');assert.equal(c.openLocalRolesFromSettings(),false);
  assert.equal(c.openLocalImportFromSettings(),true);assert.equal(c.snapshot().screen,'localImport');c.back();assert.deepEqual(c.snapshot().localPanel,{kind:'settingsCategory',category:'About'});
  assert.equal(c.openBackupInventoryFromSettings(),true);assert.equal(c.snapshot().screen,'backupInventory');c.back();assert.deepEqual(c.snapshot().localPanel,{kind:'settingsCategory',category:'About'});
  assert.equal(c.openLocalDiagnosticsFromSettings(),true);assert.equal(c.snapshot().screen,'localDiagnostics');c.back();c.back();
  c.openSettingsCategory('Tools');assert.equal(c.openBackupInventoryFromSettings(),false);assert.equal(c.openLocalRolesFromSettings(),true);assert.equal(c.snapshot().screen,'localRoles');c.back();assert.deepEqual(c.snapshot().localPanel,{kind:'settingsCategory',category:'Tools'});
  assert.deepEqual(chats.snapshot(),before);assert.deepEqual(await roles!.list(),[]);assert.equal(requests(),0);
});
test('Phone operation, trial and run diagnostics open only from their own settings category and return to it',async()=>{
  const {c,requests}=await fixture();c.navigate('settings');assert.equal(c.openHarmonyEntryFromSettings('pang_probe_title'),false);
  c.openSettingsCategory('PhoneTasks');assert.equal(c.openHarmonyEntryFromSettings('background_diagnostics_title'),false);assert.equal(c.openHarmonyEntryFromSettings('unknown'),false);
  for(const [row,screen] of [['pang_probe_title','probe'],['phone_ops_title','phoneOps']]){
    assert.equal(c.openHarmonyEntryFromSettings(row),true);assert.equal(c.snapshot().screen,screen);c.back();assert.deepEqual(c.snapshot().localPanel,{kind:'settingsCategory',category:'PhoneTasks'});
  }
  c.back();c.openSettingsCategory('About');assert.equal(c.openHarmonyEntryFromSettings('phone_ops_title'),false);
  assert.equal(c.openHarmonyEntryFromSettings('background_diagnostics_title'),true);assert.equal(c.snapshot().screen,'diagnostics');c.back();
  assert.deepEqual(c.snapshot().localPanel,{kind:'settingsCategory',category:'About'});assert.equal(requests(),0);
});
test('Missing actual role repository and a pending sheet or local mutation cannot open a settings leaf',async()=>{
  const {c,requests}=await fixture();c.navigate('settings');c.openSettingsCategory('Tools');assert.equal(c.openLocalRolesFromSettings(),false);c.back();c.openSettingsCategory('About');
  c.navigation.sheet='catalog';assert.equal(c.openLocalImportFromSettings(),false);c.back();
  c.requestPaneMutation(c.snapshot().chat.id,'delete');assert.equal(c.openBackupInventoryFromSettings(),false);c.back();assert.deepEqual(c.snapshot().localPanel,{kind:'settingsCategory',category:'About'});assert.equal(c.openLocalDiagnosticsFromSettings(),true);assert.equal(requests(),0);
});

test('History query publishes only a changed live value, rejects stale echoes after Back/archive',async()=>{
  const {c,requests}=await fixture();let publications=0;const unsubscribe=c.subscribe(()=>publications++);
  c.searchConversations('legacy');const legacy=publications;
  c.searchHistoryConversations('closed');assert.equal(c.snapshot().search,'legacy');assert.equal(publications,legacy);
  c.drawer(true);assert.equal(c.openHistory(),true);assert.equal(c.snapshot().search,'');const opened=publications;
  c.searchHistoryConversations('zzz');assert.equal(c.snapshot().search,'zzz');assert.equal(publications,opened+1);
  c.searchHistoryConversations('zzz');assert.equal(publications,opened+1);
  c.searchHistoryConversations('');assert.equal(c.snapshot().search,'');assert.equal(publications,opened+2);
  c.searchHistoryConversations('active');assert.equal(c.openArchive(),true);assert.equal(c.snapshot().search,'');const archived=publications;
  c.searchHistoryConversations('late history');assert.equal(c.snapshot().search,'');assert.equal(publications,archived);
  assert.equal(c.back(),true);assert.deepEqual(c.snapshot().localPanel,{kind:'history'});const restored=publications;
  c.searchHistoryConversations('');assert.equal(publications,restored);
  c.searchHistoryConversations('active after return');assert.equal(c.snapshot().search,'active after return');
  assert.equal(c.back(),true);assert.equal(c.snapshot().localPanel,null);assert.equal(c.snapshot().search,'');const closed=publications;
  c.searchHistoryConversations('late closed');assert.equal(c.snapshot().search,'');assert.equal(publications,closed);
  assert.equal(c.openLocalSearch(),true);c.searchConversations('ordinary global');const global=publications;
  c.searchHistoryConversations('late history global');assert.equal(c.snapshot().search,'ordinary global');assert.equal(publications,global);
  c.searchConversations('ordinary global');assert.equal(publications,global+1); // old generic behavior unchanged
  unsubscribe();assert.equal(requests(),0);
});

test('actual diagnostics line page independently requires About and returns to the same category',async()=>{
  const {c,chats,requests}=await fixture();const before=chats.snapshot();
  assert.equal(c.openLocalDiagnosticsLinePageFromSettings(),false);
  c.navigate('settings');c.openSettingsCategory('General');
  assert.equal(c.openLocalDiagnosticsLinePageFromSettings(),false);c.back();
  c.openSettingsCategory('About');
  assert.equal(c.openLocalDiagnosticsLinePageFromSettings(),true);
  assert.deepEqual(c.snapshot().linePages,[{name:'LocalDiagnostics',argument:''}]);
  assert.equal(c.snapshot().screen,'settings');
  assert.deepEqual(c.snapshot().localPanel,{kind:'settingsCategory',category:'About'});
  assert.equal(c.openLocalDiagnosticsLinePageFromSettings(),false);
  c.back();assert.deepEqual(c.snapshot().linePages,[]);
  assert.deepEqual(c.snapshot().localPanel,{kind:'settingsCategory',category:'About'});
  assert.equal(requests(),0);assert.deepEqual(chats.snapshot(),before);
});

test('actual backup page is the registered parent for two existing safe actions; route itself does not mutate data',async()=>{
  const {c,chats,requests}=await fixture();const before=chats.snapshot();
  c.navigate('settings');c.openSettingsCategory('About');
  assert.equal(c.openLinePage('DataBackup','unexpected'),false);assert.equal(c.openLinePage('DataBackup'),true);
  assert.deepEqual(c.snapshot().linePages,[{name:'DataBackup',argument:''}]);
  let child=true;c.navigation.linePages.onBack(()=>{if(!child)return false;child=false;return true;});
  c.back();assert.deepEqual(c.snapshot().linePages,[{name:'DataBackup',argument:''}]);
  c.back();assert.deepEqual(c.snapshot().linePages,[]);
  assert.deepEqual(c.snapshot().localPanel,{kind:'settingsCategory',category:'About'});
  assert.equal(requests(),0);assert.deepEqual(chats.snapshot(),before);
});
