// Ported from core/Cancellation.kt @ 263f2bc56.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).

/** The RunControl sentinel and structured aborts only. A transport failure
 * mentioning cancellation, a timeout or a permission refusal remains an error. */
export function operationCancelled(error:unknown):boolean{
  if(!error||typeof error!=='object')return false;
  const cause=error as {message?:string;name?:string;code?:string|number};
  return cause.message==='CANCELLED'||cause.name==='AbortError'||cause.name==='CancellationException'||
    cause.code==='ABORT_ERR'||cause.code==='ERR_CANCELED';
}
export function propagateCancellation(error:unknown):void{
  if(operationCancelled(error))throw error;
}
