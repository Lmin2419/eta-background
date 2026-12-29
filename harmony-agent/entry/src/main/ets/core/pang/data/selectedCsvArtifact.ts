// Android Artifact.read / ArtifactViewer @ bc970716, explicit selected local CSV/TSV only.
// No filesystem, URL, interpreted content, formula execution, model or export capability.
import type { Conversation, ConversationDocument } from '../../conversations';
import { ArtifactReference, CatalogEntry, selectedLibraryCards } from '../../eta/presentation/localArtifactCatalog';
import { fenceMarker, sourceLines } from '../../eta/markdown/sourceLines';
export interface SelectedCsvArtifact {id:string;reference:ArtifactReference;title:string;body:string;format:'csv'|'tsv';}

/** Re-read only the user's selected existing conversation and exact catalog reference.
 * The existing catalog admission validates the entire closed table (not just its sample).
 * Raw source is sliced, never reconstructed from the deliberately truncated card preview. */
export function openSelectedCsvArtifact(conversation:Conversation|null,selected:CatalogEntry):SelectedCsvArtifact|null {
  if(!conversation||!selected||!selected.reference||selected.reference.kind!=='table'||conversation.id!==selected.reference.conversationId)return null;
  const reference=selected.reference;
  if(!Number.isSafeInteger(reference.offset)||reference.offset<0)return null;
  const exactId=JSON.stringify([reference.conversationId,reference.turnId,reference.offset,reference.kind]);
  if(selected.id!==exactId)return null;
  const turns=conversation.turns.filter(t=>t.id===reference.turnId);
  if(turns.length!==1||turns[0].status!=='completed')return null;
  const turn=turns[0];
  const doc:ConversationDocument={version:1,selectedId:conversation.id,conversations:[{...conversation,turns:[turn]}]};
  const current=selectedLibraryCards(doc);
  const entry=current.entries.find(e=>e.id===exactId);
  // Do not open a disappeared/replaced reference, nor use an obsolete catalog title/time.
  if(!current.complete||!entry||entry.title!==selected.title||entry.time!==selected.time)return null;
  const lines=sourceLines(turn.reply),index=lines.findIndex(line=>line.start===reference.offset);
  if(index<0||index+1>=lines.length)return null;
  const opening=lines[index],marker=fenceMarker(opening.text);
  if(!marker||opening.text!==opening.text.trimStart())return null;
  const language=opening.text.slice(marker.length).trim().split(/\s+/,1)[0].toLowerCase();
  if(language!=='csv'&&language!=='tsv')return null;
  for(let i=index+1;i<lines.length;i++){
    const closing=fenceMarker(lines[i].text);
    if(!closing||!closing.isClosing||closing.marker!==marker.marker||closing.length<marker.length)continue;
    const body=turn.reply.slice(lines[index+1].start,lines[i].start);
    if(!body.trim())return null;
    // Android Artifact.read titles CSV with the first original line, retaining the raw body.
    const title=body.replace(/^[\r\n]+|[\r\n]+$/g,'').split(/\r\n|\n|\r/,1)[0].slice(0,64);
    return {id:exactId,reference:{...reference},title,body,format:language};
  }
  return null;
}
