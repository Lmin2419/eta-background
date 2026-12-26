// Public OpenHarmony emulator product only: no real HTTP fallback.
import { HttpTransport } from '../../../main/ets/core/model';
import { ProfileRepository } from '../../../main/ets/core/profiles';
import { ConversationRepository } from '../../../main/ets/core/conversations';
import { hilog } from '@kit.PerformanceAnalysisKit';
import { ShellState } from '../../../main/ets/core/foundation/controller';
import { SyntheticChatFixture, prepareSyntheticChat, syntheticFixtureReady, FIXTURE_LABEL } from './SyntheticChatFixture';
export function createProductChatTransport():HttpTransport {return new SyntheticChatFixture();}
export async function prepareProductChat(profiles:ProfileRepository,chats:ConversationRepository):Promise<void>{await prepareSyntheticChat(profiles,chats);}
export type ProductChatStage='LOAD_START'|'DIAGNOSTICS_READY'|'PREFERENCES_READY'|'PROFILES_READY'|'CATALOG_READY'|'CONVERSATIONS_READY'|'FIXTURE_PREPARED'|'DRAFTS_READY'|'LEDGER_READY'|'LOAD_OK'|'LOAD_FAILED';
export function recordProductChatStage(stage:ProductChatStage):void{try{hilog.info(0x0D40,'PangFixture','%{public}s',stage);}catch(_){}}
export function productChatModelId(state:ShellState):string{
  if(syntheticFixtureReady(state))return 'eta-current-model-pang-synthetic-only';
  return state.busy?'eta-model-busy':!state.ready?'eta-model-unready':'eta-model-unselected';
}
export function productChatFixtureBadge(state:ShellState):string{return syntheticFixtureReady(state)?FIXTURE_LABEL:'';}
