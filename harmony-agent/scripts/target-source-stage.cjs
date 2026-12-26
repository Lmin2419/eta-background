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
  copyTree(path.join(entry,'src',target),main);
  return {project:destination,moduleDir:stagedEntry,src:path.join(main,'ets')};
}
module.exports={stageTargetSources};
