// DataBackupScreen.kt defaultBackupFileName and encryptedLauncher @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).

/** Earlier Harmony exports may be encrypted despite a .json suffix.
 * The picker only narrows the list. The signature determines how to read it. */
export function backupFileSuffixes(): string[] {
  return ['.json', '.enc', '.eta-backup'];
}

export function backupFileName(at: Date, encrypted: boolean): string {
  const two = (part: number): string => String(part).padStart(2, '0');
  const day = String(at.getFullYear()) + two(at.getMonth() + 1) + two(at.getDate());
  const time = two(at.getHours()) + two(at.getMinutes());
  return 'Eta-backup-' + day + '-' + time + '.eta-backup.' + (encrypted ? 'enc' : 'json');
}
