// GlobalSearch.kt @ bc97071646536047e93e2c1f2ca8a19f68e89816.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { ConversationSummary } from '../../conversations';

/** User-entered local search of existing conversation summary records only.
 * No remote queries, no tool/task dispatch, no model request. No empty-query dump.
 */
export function localConversationSearch(conversations: readonly ConversationSummary[],query:string):ConversationSummary[]{
  const term=query.trim().toLocaleLowerCase();
  if(!term)return [];
  return conversations.filter(item=>item.title.toLocaleLowerCase().includes(term)||item.preview.toLocaleLowerCase().includes(term))
    .slice().sort((a,b)=>b.updatedAt-a.updatedAt||a.id.localeCompare(b.id));
}
export function visibleLocalSearchRows(rows:readonly ConversationSummary[],expanded:boolean):ConversationSummary[]{
  return expanded?rows.slice():rows.slice(0,3);
}

/** Existing controller full-text matches are authoritative for the exact manual query.
 * Do not display a stale result or re-filter it by title/summary.
 */
export function authoritativeLocalSearchRows(conversations:readonly ConversationSummary[],query:string,resultQuery:string,ready:boolean):ConversationSummary[]{
  if(!ready||!query.trim()||query!==resultQuery)return [];
  return conversations.slice().sort((a,b)=>b.updatedAt-a.updatedAt||a.id.localeCompare(b.id));
}
