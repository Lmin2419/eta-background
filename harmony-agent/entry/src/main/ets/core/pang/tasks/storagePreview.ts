// DeviceModeScreensTest.storageCleanup @ bc970716. Used only by previewController.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { CleanupKind,cleanupKinds,StorageUsage,StorageCleanup } from './taskStorage';
export function previewCleanup():StorageCleanup{
  const usages=new Map<CleanupKind,StorageUsage>();
  cleanupKinds.forEach((kind,index)=>usages.set(kind,{items:index+1,bytes:1024*300*index+256}));
  return new StorageCleanup({
    usage:async (kind:CleanupKind):Promise<StorageUsage>=>usages.get(kind)!,
    clear:async (kind:CleanupKind):Promise<void>=>{usages.set(kind,{items:0,bytes:0});}
  });
}
