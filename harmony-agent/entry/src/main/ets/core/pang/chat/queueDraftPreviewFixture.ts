// Dedicated test-only helper for a Previewer text-input corruption workaround.
// It changes only an explicitly requested synthetic draft, not sending it.
import { ShellState } from '../../foundation/controller';
import { QueuePreviewFixture, QUEUE_PREVIEW_TRIGGER, QUEUE_PREVIEW_PARTIAL } from './queuePreviewFixture';
export const QUEUE_SECOND_FIXTURE_DRAFT='second queued fixture';
const FIRST_SYNTHETIC_QUEUE_TEXT='sk-'+'fixture1'.repeat(4);

/** Fail closed except in the exact isolated first-request queue test state. */
export function canFillSecondQueueFixture(state:ShellState,requests:number):boolean {
  const chat=state.chat;
  if(!state.ready||state.busy||state.screen!=='chat'||state.drawer||state.sheet!=='none'||
    state.localPanel!==null||state.mutation!==null||state.paneMutation!==null||
    requests!==1||!chat.active||chat.profileId!=='queue-preview-profile'||!chat.id||
    chat.messageEdit!==null||chat.input!==''||chat.rows.length!==1||chat.queuedMessages.length!==1)return false;
  const row=chat.rows[0],queued=chat.queuedMessages[0];
  return row.active&&row.request===QUEUE_PREVIEW_TRIGGER&&row.reply===QUEUE_PREVIEW_PARTIAL&&
    queued.content===FIRST_SYNTHETIC_QUEUE_TEXT&&!queued.immediateInterrupt&&
    queued.pendingImages.length===0&&queued.pendingFileReferences.length===0;
}

/** Called only from the dedicated wrapper's explicit user button.
 * Re-check current state and request counter; preserve original Send action.
 * reuse() updates the draft/inputVersion, never submits a request. */
export function fillSecondQueueFixtureDraft(fixture:QueuePreviewFixture):boolean{
  if(!canFillSecondQueueFixture(fixture.controller.snapshot(),fixture.requestCount()))return false;
  fixture.controller.reuse(QUEUE_SECOND_FIXTURE_DRAFT);
  return true;
}
