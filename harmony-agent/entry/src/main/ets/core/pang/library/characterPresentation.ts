// Display-only ports from Android CharacterLibraryScreen.kt, CharacterAvatar.kt and EtaArtworkColors.kt @ bc970716.
import type {LocalRole} from '../../role/localRoleLibrary';
import {array,object} from '../../eta/protocol/providerTypes';
import {renderKey} from '../../eta/renderKey';
export const CHARACTER_PORTRAIT_ASPECT=2/3;
const PALETTE=['#AB4CBF','#6267DE','#347E93','#BD5634','#6C63C9','#3C8262'];
export interface CharacterTile{ key:string;kind:'role'|'create'|'blank';record:LocalRole|null }
export interface CharacterTileRow{key:string;tiles:CharacterTile[]}
export function characterColumns(width:number,fontScale:number):number{
 if(!Number.isFinite(width)||width<=0)return 2;
 const scale=Number.isFinite(fontScale)?Math.max(1,fontScale):1;
 return Math.min(4,Math.max(1,Math.floor((width+12)/(160*scale+12))));
}
export function characterJavaNameHash(name:string):number{const trim=name.trim();let hash=0;for(let i=0;i<trim.length;i++)hash=(Math.imul(31,hash)+trim.charCodeAt(i))|0;return hash;}
export function characterMonogramColor(name:string,dark:boolean):string{
 const hash=characterJavaNameHash(name),color=PALETTE[((hash%PALETTE.length)+PALETTE.length)%PALETTE.length];
 if(!dark)return color;
 // Android mediaShade = black .12 on ordinary dark presentation.
 let shaded='#';for(let i=1;i<7;i+=2){shaded+=Math.round(parseInt(color.slice(i,i+2),16)*0.88).toString(16).padStart(2,'0');}return shaded.toUpperCase();
}
export function characterMonogram(name:string):string{const initial=Array.from(name.trim())[0];return initial?initial.toUpperCase():'?';}
export function characterMonogramFont(cardWidth:number,fontScale:number):number{return Math.max(12,cardWidth*0.86*0.42/Math.max(1,fontScale));}
// CharacterPortraitCard.kt shows the first two. Search still matches every tag.
export function characterTags(record:LocalRole):string[]{
 if(!record.cardJson)return [];
 try{
   const raw=object(JSON.parse(record.cardJson)),data=object(raw?.data)||raw;
   return array(data?.tags).filter((tag):tag is string=>typeof tag==='string').map(tag=>tag.trim()).filter(Boolean);
 }catch{return [];}
}
export function filteredLocalCharacters(roles:LocalRole[],query:string):LocalRole[]{
 const q=query.trim().toLowerCase(),matching=roles.filter(r=>{
   if(!q||r.name.toLowerCase().includes(q))return true;
   return characterTags(r).some(tag=>tag.toLowerCase().includes(q));
 });
 // The library view already carries the order of committed updates.
 // A stable partition also keeps untouched legacy records in their supplied order.
 return matching.filter(r=>r.favorite===true).concat(matching.filter(r=>r.favorite!==true));
}
export function characterTileRows(roles:LocalRole[],query:string,columns:number):CharacterTileRow[]{
 const count=Math.max(1,Math.min(4,Math.floor(columns))),matching=filteredLocalCharacters(roles,query);
 const tiles:CharacterTile[]=matching.map((r):CharacterTile=>({key:renderKey('role:'+r.id,r),kind:'role',record:r}));
 if(!query.trim()&&roles.length>0)tiles.push({key:'create',kind:'create',record:null});
 const rows:CharacterTileRow[]=[];for(let i=0;i<tiles.length;i+=count){const row=tiles.slice(i,i+count),key=row.map(t=>t.key).join('|');while(row.length<count)row.push({key:'blank:'+String(i+row.length),kind:'blank',record:null});rows.push({key,tiles:row});}return rows;
}

/** Fixed Android character_duplicate_name resources @ bc970716. Native resource
 * APIs may return the raw template or no value. Only use an exact supported
 * template and confirmed locale; an unavailable/unknown locale fails closed. */
const CHARACTER_COPY_HANS='%1$s 副本';
const CHARACTER_COPY_HANT='%1$s 副本';
const CHARACTER_COPY_EN='%1$s Copy';
function formatCharacterCopyName(name:string,template:string):string {
 return template.replace('%1$s',()=>name);
}
export function characterDuplicateCopyName(name:string,locale:string,resourceValue:string):string|null{
 const templates=[CHARACTER_COPY_HANS,CHARACTER_COPY_HANT,CHARACTER_COPY_EN];
 const matching=templates.find(template=>resourceValue===template||resourceValue===formatCharacterCopyName(name,template));
 if(matching)return formatCharacterCopyName(name,matching);
 const tag=locale.trim().toLowerCase().replace(/_/g,'-');
 if(tag==='en'||tag.startsWith('en-'))return formatCharacterCopyName(name,CHARACTER_COPY_EN);
 if(tag==='zh'||tag==='zh-hans'||tag.startsWith('zh-hans-')||tag==='zh-cn'||tag==='zh-sg')return formatCharacterCopyName(name,CHARACTER_COPY_HANS);
 if(tag==='zh-hant'||tag.startsWith('zh-hant-')||tag==='zh-tw'||tag==='zh-hk'||tag==='zh-mo')return formatCharacterCopyName(name,CHARACTER_COPY_HANT);
 return null;
}

// The scaffold measures the header before the asynchronous role load has
// selected a card. Keep the same height on first load, refusal and retry.
export function characterCompactTitle(route:string,selected:boolean,editing:boolean):boolean{
  return route==='CharacterEditor'||route==='CharacterDetail'||selected||editing;
}
