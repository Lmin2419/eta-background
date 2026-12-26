// Device product: unchanged real HTTP transport and no seeded model/profile data.
import { HarmonyHttpTransport } from './ModelHttp';
import { HttpTransport } from '../core/model';
import { ProfileRepository } from '../core/profiles';
import { ConversationRepository } from '../core/conversations';
export function createProductChatTransport():HttpTransport {return new HarmonyHttpTransport();}
export async function prepareProductChat(_profiles:ProfileRepository,_chats:ConversationRepository):Promise<void>{}
