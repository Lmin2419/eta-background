// Synthetic own-app preference fixture; requests fail before any transport.
import { ConversationRepository } from '../conversations';
import { DraftRepository } from '../drafts';
import { ProfileRepository } from '../profiles';
import { RuntimePreferencesRepository } from '../eta/runtimePreferences';
import { FoundationController } from './controller';
import { HttpTransport } from '../model';
class PreferencePreviewStorage{writes=0;private raw='';async read():Promise<string>{return this.raw;}async write(value:string):Promise<void>{this.raw=value;this.writes++;}}
export interface CompactionSettingsFixture{controller:FoundationController;receipt:()=>string}
export function localCompactionSettingsPreviewController():CompactionSettingsFixture{
 let sequence=0,requests=0;const id=()=> 'compaction-preview-'+String(++sequence);let controller:FoundationController;
 const storage=new PreferencePreviewStorage(),preferences=new RuntimePreferencesRepository(storage,()=>controller?.changed());
 const drafts=new DraftRepository(new PreferencePreviewStorage());
 const profiles=new ProfileRepository(new PreferencePreviewStorage(),{put:async()=>{},get:async()=>'',remove:async()=>{}},id);
 const chats=new ConversationRepository(new PreferencePreviewStorage(),id,Date.now,()=>controller?.changed(),2);
 const transport=():HttpTransport=>({cancel:()=>{},post:async()=>{requests++;throw Error('Fixture: model requests disabled');},get:async()=>{requests++;throw Error('Fixture: model requests disabled');},stream:async()=>{requests++;throw Error('Fixture: model requests disabled');}});
 controller=new FoundationController({chats,profiles,drafts,runtimePreferences:preferences,uuid:id,transport,load:async()=>{await profiles.load();await chats.load();await drafts.load();await preferences.load();}});
 return {controller,receipt:()=> 'auto='+String(preferences.snapshot().autoCompactionEnabled)+';writes='+String(storage.writes)+';requests='+String(requests)};
}
