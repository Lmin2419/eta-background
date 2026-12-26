// Ported from app/src/main/kotlin/io/github/mangi/eta/ui/pages/providers/ModelProviderListScreen.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import type { ModelProfile } from '../../profiles';

export interface ProviderSections {
  enabled: ModelProfile[];
  disabled: ModelProfile[];
  searching: boolean;
  disabledExpanded: boolean;
}
const protocolNames: Record<string, string> = {
  chat_completions: 'OpenAI Chat Completions Chat',
  responses: 'OpenAI Responses',
  anthropic: 'Anthropic Messages',
  gemini: 'Gemini Interactions'
};
/** Stable order, no profile reads beyond the supplied metadata and no credential projection. */
export function providerSections(
  providers: readonly ModelProfile[], query: string, showDisabled: boolean
): ProviderSections {
  const normalized = query.trim().toLowerCase();
  const matching = providers.filter(provider => !normalized || [
    provider.name, provider.baseUrl, protocolNames[provider.protocol || 'chat_completions'] || ''
  ].some(value => value.toLowerCase().includes(normalized)));
  return {
    enabled: matching.filter(provider => provider.isEnabled !== false),
    disabled: matching.filter(provider => provider.isEnabled === false),
    searching: !!normalized,
    disabledExpanded: showDisabled || !!normalized
  };
}
/** Rebuild a captured section body when its ordered member identities change.
 * The identity includes no provider name, endpoint, secret, model metadata or selected state. */
export function providerMembershipKey(providers: readonly ModelProfile[]): string {
  return 'providers-enabled:'+JSON.stringify(providers.map(provider=>provider.id));
}
/** A reorder operation consumes the complete unfiltered list and returns a new stable-ID permutation. */
export function moveProviderOrder(ids: readonly string[], from: number, to: number): string[] {
  if (!Number.isInteger(from) || !Number.isInteger(to) || from < 0 || to < 0 ||
    from >= ids.length || to >= ids.length || from === to || new Set(ids).size !== ids.length) return ids.slice();
  const next = ids.slice();
  next.splice(to, 0, next.splice(from, 1)[0]);
  return next;
}
/** Android shows only the custom host; never expose username, URL path, query or fragment. */
export function providerCustomHost(provider: ModelProfile): string {
  if (provider.isBuiltIn) return '';
  // Match the authority alone. Do not rely on browser URL globals in ArkTS.
  const m = /^https?:\/\/((?:[a-zA-Z0-9.-]+|\[[0-9a-fA-F:]+\]))(?::[0-9]{1,5})?(?:[/?#]|$)/i.exec(provider.baseUrl.trim());
  return m ? m[1].toLowerCase() : '';
}

/** Determine the target from crossed neighbouring row midpoints. Unknown geometry cancels the move. */
export function providerDragTarget(heights: readonly number[], from: number, offset: number): number {
  if (!Number.isInteger(from) || from < 0 || from >= heights.length || !Number.isFinite(offset) ||
      heights.some(height => !Number.isFinite(height) || height <= 0)) return from;
  let target = from;
  let remaining = Math.abs(offset);
  const direction = offset > 0 ? 1 : -1;
  while (target + direction >= 0 && target + direction < heights.length) {
    const adjacent = heights[target + direction];
    if (remaining <= adjacent / 2) break;
    target += direction;
    remaining -= adjacent;
  }
  return target;
}
