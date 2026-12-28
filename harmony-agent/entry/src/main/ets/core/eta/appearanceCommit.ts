// Adapter contract for Harmony Preferences. A put mutates the shared cache
// before flush has durably written the change.
export async function commitAppearance(previous:string, next:string,
  put:(value:string)=>Promise<void>, flush:()=>Promise<void>, onRecoveryFailure:()=>void):Promise<void> {
  try {
    await put(next);
    await flush();
  } catch (failure) {
    // A later unrelated flush must never persist a rejected selection.
    try {
      await put(previous);
      await flush();
    } catch (_) {
      onRecoveryFailure();
    }
    throw failure as Error;
  }
}
