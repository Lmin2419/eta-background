import test from 'node:test';
import assert from 'node:assert/strict';
import { PANG_ANDROID_ROUTE_NAMES,PANG_UNREGISTERED_ANDROID_ROUTES,
  PANG_SETTINGS_CATEGORY_KEYS,isPangSettingsCategoryKey } from '../../../entry/src/main/ets/core/pang/base/routeContract';
import { PANG_ROUTE_DECLARATIONS,validPangRouteDeclarations,existingPangLocalRoute } from '../../../entry/src/main/ets/core/pang/base/routeRegistry';

test('fixed Android metadata covers each eligible route once, with explicit excluded system/action names',()=>{
  assert.equal(PANG_ANDROID_ROUTE_NAMES.length,49);
  assert.equal(PANG_UNREGISTERED_ANDROID_ROUTES.length,12);
  assert.equal(validPangRouteDeclarations(PANG_ROUTE_DECLARATIONS),true);
  for(const name of PANG_UNREGISTERED_ANDROID_ROUTES)assert.equal(existingPangLocalRoute(name),undefined);
  assert.equal(validPangRouteDeclarations(PANG_ROUTE_DECLARATIONS.slice(1)),false);
  assert.equal(validPangRouteDeclarations([...PANG_ROUTE_DECLARATIONS,PANG_ROUTE_DECLARATIONS[0]]),false);
  assert.equal(validPangRouteDeclarations(PANG_ROUTE_DECLARATIONS.map(item=>
    item.name==='CommunityCatalog'?{...item,available:true,existingLocalCallback:'home'}:item)),false);
  assert.equal(PANG_ROUTE_DECLARATIONS.find(item=>item.name==='DesktopSessions')?.linePage,true);
  // 说能打开却没有页面，或者一页登记两种打开办法，都不算数。
  assert.equal(validPangRouteDeclarations(PANG_ROUTE_DECLARATIONS.map(item=>item.name==='DesktopSessions'?{...item,available:true,linePage:undefined}:item)),false);
  assert.equal(validPangRouteDeclarations(PANG_ROUTE_DECLARATIONS.map(item=>item.name==='Home'?{...item,linePage:true as const}:item)),false);
  assert.equal(validPangRouteDeclarations(PANG_ROUTE_DECLARATIONS.map(item=>item.name==='DesktopSessions'?{...item,available:true,linePage:true as const}:item)),true);
});
test('fixed nine settings category keys reject unknown or untyped data',()=>{
  assert.equal(PANG_SETTINGS_CATEGORY_KEYS.length,9);
  for(const k of PANG_SETTINGS_CATEGORY_KEYS)assert.equal(isPangSettingsCategoryKey(k),true);
  for(const bad of ['','General/other','Devices',null,1,{}])assert.equal(isPangSettingsCategoryKey(bad),false);
});
test('existing local metadata maps only implemented native local screen callbacks',()=>{
  assert.deepEqual(PANG_ROUTE_DECLARATIONS.filter(x=>x.available&&!x.linePage).map(x=>x.name).sort(),
    ['Home','Settings','AppearanceSettings','Memory','ModelProviders','ModelProviderDetail'].sort());
  assert.equal(PANG_ROUTE_DECLARATIONS.find(x=>x.name==='LocalDiagnostics')?.linePage,true);
  assert.equal(existingPangLocalRoute('LocalDiagnostics'),undefined);
  assert.equal(PANG_ROUTE_DECLARATIONS.find(x=>x.name==='ArtifactLibrary')?.linePage,true);
  assert.equal(existingPangLocalRoute('Usage'),undefined);
  assert.deepEqual(PANG_ROUTE_DECLARATIONS.find(x=>x.name==='Usage'),
    {name:'Usage',line:'model',presentation:'window',argument:'none',available:true,linePage:true,existingLocalCallback:null});
  assert.equal(existingPangLocalRoute('Home')?.existingLocalCallback,'home');
  assert.equal(existingPangLocalRoute('ModelProviderDetail')?.argument,'local-id');
  for(const name of ['SettingsCategory','DesktopChat','DesktopSessions','Tools','Browser','McpServers','SpeechSettings','ArtifactLibrary','Unknown',null,{}]){
    assert.equal(existingPangLocalRoute(name),undefined);
  }
  assert.equal(PANG_ROUTE_DECLARATIONS.find(x=>x.name==='SettingsCategory')?.argument,'category');
});

import { PANG_REFERENCE_PAGE_KEYS,PANG_REFERENCE_SCREEN_COUNTS,PANG_REGISTERED_WITHOUT_EXACT_PAGE_REFERENCE } from '../../../entry/src/main/ets/core/pang/base/routeReferenceScreens';
test('exact Android reference page filenames classify evidence without equating metadata to implemented UI',()=>{
  assert.deepEqual(PANG_REFERENCE_SCREEN_COUNTS,{routeNames:61,registeredMetadata:49,excludedMetadata:12,exactPageReferences:56,registeredExactPageReferences:44,excludedExactPageReferences:12});
  assert.equal(new Set(PANG_REFERENCE_PAGE_KEYS).size,56);
  assert.deepEqual([...PANG_REGISTERED_WITHOUT_EXACT_PAGE_REFERENCE].sort(),['ArtifactLibrary','DesktopChat','Home','McpServerCalls','McpServerHost']);
});
