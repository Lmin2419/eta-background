// Harmony-specific read-only preflight for the plan 40 storage transition.
// This is NOT a storage switch or a migration; the normalized DAO must become
// the active controller's authority before it can replace the legacy store.
import { parseConversationDocument } from '../../conversations';
import { decodeLegacySnapshot } from './legacyConversationMigration';

export type LegacyShellProjectionAssessment =
  'compatible_snapshot' | 'invalid_source' | 'current_shell_rejects' | 'current_shell_would_drop_fields';

function retainsSource(source: unknown, projected: unknown, depth = 0): boolean {
  if (depth > 64) return false; // never claim deep, unexamined fields were retained
  if (source === null || typeof source !== 'object') return Object.is(source, projected);
  if (Array.isArray(source)) {
    return Array.isArray(projected) && source.length === projected.length &&
      source.every((value, index) => retainsSource(value, projected[index], depth + 1));
  }
  if (projected === null || typeof projected !== 'object' || Array.isArray(projected)) return false;
  const before = source as Record<string, unknown>, after = projected as Record<string, unknown>;
  // Added defaults are allowed. Every present original value, including unknown
  // fields and array order/length, must survive without being guessed or clipped.
  return Object.keys(before).every(key => Object.prototype.hasOwnProperty.call(after, key) &&
    retainsSource(before[key], after[key], depth + 1));
}

/** Return only a fixed diagnostic code; never return raw data, field names or
 * exception text. A compatible snapshot is not approval to activate the new DB.
 */
export function assessLegacyShellProjection(raw: string): LegacyShellProjectionAssessment {
  let source: ReturnType<typeof decodeLegacySnapshot>;
  try { source = decodeLegacySnapshot(raw); } catch (_) { return 'invalid_source'; }
  // The live FoundationController opts into the empty-conversation filter on
  // every subsequent durable write. A stored empty conversation must not be
  // silently dropped when the first post-migration write happens.
  if (source.conversations.some(c => c.turns.length === 0)) return 'current_shell_would_drop_fields';
  let projected: ReturnType<typeof parseConversationDocument>;
  try { projected = parseConversationDocument(raw); } catch (_) { return 'current_shell_rejects'; }
  return retainsSource(source, projected) ? 'compatible_snapshot' : 'current_shell_would_drop_fields';
}
