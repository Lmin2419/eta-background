// Device product: unchanged real HTTP transport and no seeded model/profile data.
import { HarmonyHttpTransport } from './ModelHttp';
import { HttpTransport } from '../core/model';
import { ProfileRepository } from '../core/profiles';
import { ConversationRepository } from '../core/conversations';
import { ShellState } from '../core/foundation/controller';
export function createProductChatTransport():HttpTransport {return new HarmonyHttpTransport();}
export async function prepareProductChat(_profiles:ProfileRepository,_chats:ConversationRepository):Promise<void>{}
export type ProductChatStage='LOAD_START'|'DIAGNOSTICS_READY'|'PREFERENCES_READY'|'PROFILES_READY'|'CATALOG_READY'|'CONVERSATIONS_READY'|'FIXTURE_PREPARED'|'DRAFTS_READY'|'LEDGER_READY'|'LOAD_OK'|'LOAD_FAILED';
export function recordProductChatStage(_stage:ProductChatStage):void{}
export function productProvidesModel(_state:ShellState):boolean{return false;}
export function productChatModelId(_state:ShellState):string{return 'eta-model-switch';}
export function productChatFixtureBadge(_state:ShellState):string{return '';}
export function productChatProcessWitness(_state:ShellState):string{return '';}
