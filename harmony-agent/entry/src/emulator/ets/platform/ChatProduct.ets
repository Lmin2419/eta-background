// Public OpenHarmony emulator product only: no real HTTP fallback.
import { HttpTransport } from '../../../main/ets/core/model';
import { ProfileRepository } from '../../../main/ets/core/profiles';
import { ConversationRepository } from '../../../main/ets/core/conversations';
import { SyntheticChatFixture, prepareSyntheticChat } from './SyntheticChatFixture';
export function createProductChatTransport():HttpTransport {return new SyntheticChatFixture();}
export async function prepareProductChat(profiles:ProfileRepository,chats:ConversationRepository):Promise<void>{await prepareSyntheticChat(profiles,chats);}
