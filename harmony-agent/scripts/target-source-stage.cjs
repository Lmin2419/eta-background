'use strict';
// Standalone SDK tools do not receive Hvigor's target sourceRoots. Materialize only the
// chosen target's exact sources into an isolated project; never modify or mix the source tree.
const fs=require('node:fs');
const path=require('node:path');
function copyTree(from,to){
  const info=fs.lstatSync(from);
  if(info.isSymbolicLink())throw Error('Unexpected symbolic link in target sources: '+from);
  if(info.isDirectory()){
    if(fs.existsSync(to)&&!fs.lstatSync(to).isDirectory())throw Error('Target source collision: '+to);
    fs.mkdirSync(to,{recursive:true});
    for(const name of fs.readdirSync(from))copyTree(path.join(from,name),path.join(to,name));
  }else if(info.isFile()){
    if(fs.existsSync(to))throw Error('Target source collision: '+to);
    fs.copyFileSync(from,to);
  }else throw Error('Unsupported target source type: '+from);
}

// The real HAP Rollup resolver cannot resolve a relative import across sourceRoots.
// The main shim is always the real device implementation. Only these two fixture
// files may replace/augment it in a disposable emulator build.
const CHAT_MAIN='entry/src/main/ets/platform/ChatProduct.ets';
const CHAT_TARGET='entry/src/emulator/ets/platform/ChatProduct.ets';
const FIXTURE_TARGET='entry/src/emulator/ets/platform/SyntheticChatFixture.ts';
const FIXTURE_MAIN='entry/src/main/ets/platform/SyntheticChatFixture.ts';
const REAL_SHIM="// Device product: unchanged real HTTP transport and no seeded model/profile data.\nimport { HarmonyHttpTransport } from './ModelHttp';\nimport { HttpTransport } from '../core/model';\nimport { ProfileRepository } from '../core/profiles';\nimport { ConversationRepository } from '../core/conversations';\nimport { ShellState } from '../core/foundation/controller';\nexport function createProductChatTransport():HttpTransport {return new HarmonyHttpTransport();}\nexport async function prepareProductChat(_profiles:ProfileRepository,_chats:ConversationRepository):Promise<void>{}\nexport type ProductChatStage='LOAD_START'|'DIAGNOSTICS_READY'|'PREFERENCES_READY'|'PROFILES_READY'|'CATALOG_READY'|'CONVERSATIONS_READY'|'FIXTURE_PREPARED'|'DRAFTS_READY'|'LEDGER_READY'|'LOAD_OK'|'LOAD_FAILED';\nexport function recordProductChatStage(_stage:ProductChatStage):void{}\nexport function productProvidesModel(_state:ShellState):boolean{return false;}\nexport function productChatModelId(_state:ShellState):string{return 'eta-model-switch';}\nexport function productChatFixtureBadge(_state:ShellState):string{return '';}\nexport function productChatProcessWitness(_state:ShellState):string{return '';}\n";
function checkedBytes(p){
  if(!fs.lstatSync(p).isFile()||fs.realpathSync(p)!==path.resolve(p))throw Error('Expected regular non-linked source file: '+p);
  return fs.readFileSync(p);
}
function replaceFixture(source,destination){
  const paths=[CHAT_MAIN,CHAT_TARGET,FIXTURE_TARGET];
  const bytes=paths.map(p=>checkedBytes(path.join(source,p)));
  if(bytes[0].toString('utf8')!==REAL_SHIM)throw Error('Unexpected real chat shim; review explicit emulator replacement');
  for(let i=0;i<paths.length;i++)if(!checkedBytes(path.join(destination,paths[i])).equals(bytes[i]))throw Error('Emulator archive differs from source: '+paths[i]);
  if(fs.existsSync(path.join(destination,FIXTURE_MAIN))||fs.existsSync(path.join(source,FIXTURE_MAIN)))throw Error('Synthetic fixture already exists in main sources');
  // All validation preceded writes; the original checkout remains untouched.
  fs.writeFileSync(path.join(destination,CHAT_MAIN),bytes[1]);
  fs.writeFileSync(path.join(destination,FIXTURE_MAIN),bytes[2],{flag:'wx'});
  fs.unlinkSync(path.join(destination,CHAT_TARGET));fs.unlinkSync(path.join(destination,FIXTURE_TARGET));
  if(!checkedBytes(path.join(destination,CHAT_MAIN)).equals(bytes[1])||!checkedBytes(path.join(destination,FIXTURE_MAIN)).equals(bytes[2]))throw Error('Emulator fixture staging verification failed');
  for(let i=0;i<paths.length;i++)if(!checkedBytes(path.join(source,paths[i])).equals(bytes[i]))throw Error('Original source changed during fixture staging');
}
// Some cloud sandboxes reserve an empty .git directory as a protected path.
// Check metadata existence only, never read or modify that marker. A real/ambiguous
// worktree file, linked marker or repository structure still fails closed.
function gitMarker(directory){
  const marker=path.join(directory,'.git');let info;
  try{info=fs.lstatSync(marker);}catch(error){if(error.code==='ENOENT')return false;throw error;}
  if(info.isSymbolicLink())return true;
  if(info.isFile())return info.size>0;
  if(!info.isDirectory())return true;
  return ['HEAD','config','objects','refs','commondir','gitdir'].some(name=>{
    try{fs.lstatSync(path.join(marker,name));return true;}catch(error){if(error.code==='ENOENT')return false;throw error;}
  });
}
// Standalone SDK checks flatten source roots. Rollup instead needs a physical
// path to the selected target. Rewrite only the adapter import in disposable copies.
function stagePlatformImport(destination,adapter,service,targetPath){
  const file=path.join(destination,'entry/src/main/ets/platform/'+adapter+'.ets');
  const before=checkedBytes(file).toString('utf8');
  const real="from '../../../default/ets/platform/"+service+"'";
  if(before.split(real).length!==2)throw Error('Unexpected platform target import: '+service);
  fs.writeFileSync(file,before.replace(real,"from '"+targetPath+"'"));
}
function stageEmulatorChatProduct(source,destination){
  source=fs.realpathSync(source);destination=fs.realpathSync(destination);
  const rel=path.relative(source,destination);
  if(!rel||(!rel.startsWith('..'+path.sep)&&rel!=='..'&&!path.isAbsolute(rel)))throw Error('Emulator fixture requires a separate disposable archive outside input project');
  for(let directory=destination;;directory=path.dirname(directory)){
    if(gitMarker(directory))throw Error('Emulator fixture must not modify a Git checkout');
    if(path.dirname(directory)===directory)break;
  }
  const profile=JSON.parse(fs.readFileSync(path.join(destination,'build-profile.json5'),'utf8'));
  if(profile.app.products.find(p=>p.name==='emulator')?.runtimeOS!=='OpenHarmony'||profile.app.products.find(p=>p.name==='default')?.runtimeOS!=='HarmonyOS'||profile.app.signingConfigs.length!==0)throw Error('Unexpected emulator product configuration');
  replaceFixture(source,destination);
  stagePlatformImport(destination,'VoiceDevice','SpeechService','../../../emulator/ets/platform/SpeechService');
  stagePlatformImport(destination,'PdfDevice','PdfService','../../../emulator/ets/platform/PdfService');
  stagePlatformImport(destination,'IncomingShare','ShareInput','../../../emulator/ets/platform/ShareInput');
  stagePlatformImport(destination,'ShareDevice','ShareService','../../../emulator/ets/platform/ShareService');
  console.log('Emulator-only chat fixture staged in disposable archive; original real default shim unchanged.');
}

function stageTargetSources(project,destination,target){
  if(!['default','emulator'].includes(target))throw Error('Unknown source target: '+target);
  project=path.resolve(project);destination=path.resolve(destination);
  const entry=path.join(project,'entry'),stagedEntry=path.join(destination,'entry');
  const profile=JSON.parse(fs.readFileSync(path.join(entry,'build-profile.json5'),'utf8'));
  const selection=profile.targets.filter(t=>t.name===target);
  if(selection.length!==1||!Array.isArray(selection[0].source?.sourceRoots)||selection[0].source.sourceRoots.length!==1||selection[0].source.sourceRoots[0]!=='./src/'+target)
    throw Error('Unexpected sourceRoots for '+target+'; update standalone staging explicitly');
  if(fs.existsSync(destination))throw Error('Target staging requires a fresh directory: '+destination);
  fs.mkdirSync(destination,{recursive:true});
  for(const name of ['AppScope','oh-package.json5','build-profile.json5','hvigorfile.ts'])copyTree(path.join(project,name),path.join(destination,name));
  fs.mkdirSync(stagedEntry);
  for(const name of ['oh-package.json5','oh-package-lock.json5','build-profile.json5','hvigorfile.ts','libs'])copyTree(path.join(entry,name),path.join(stagedEntry,name));
  const main=path.join(stagedEntry,'src/main');copyTree(path.join(entry,'src/main'),main);
  // Source root overlays follow the real target mapping. Only this target can contribute files.
  if(target==='emulator'){
    const overlay=path.join(stagedEntry,'src/emulator');copyTree(path.join(entry,'src/emulator'),overlay);
    replaceFixture(project,destination);copyTree(overlay,main);fs.rmSync(overlay,{recursive:true,force:true});
  }else copyTree(path.join(entry,'src',target),main);
  stagePlatformImport(destination,'VoiceDevice','SpeechService','./SpeechService');
  stagePlatformImport(destination,'PdfDevice','PdfService','./PdfService');
  stagePlatformImport(destination,'IncomingShare','ShareInput','./ShareInput');
  stagePlatformImport(destination,'ShareDevice','ShareService','./ShareService');
  return {project:destination,moduleDir:stagedEntry,src:path.join(main,'ets')};
}
module.exports={stageTargetSources,stageEmulatorChatProduct};
