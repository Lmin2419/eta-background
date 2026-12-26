// Device product: unchanged real HTTP transport and no seeded model/profile data.
import { HarmonyHttpTransport } from '../../../main/ets/platform/ModelHttp';
import { HttpTransport } from '../../../main/ets/core/model';
import { ProfileRepository } from '../../../main/ets/core/profiles';
import { ConversationRepository } from '../../../main/ets/core/conversations';
export function createProductChatTransport():HttpTransport {return new HarmonyHttpTransport();}
export async function prepareProductChat(_profiles:ProfileRepository,_chats:ConversationRepository):Promise<void>{}
