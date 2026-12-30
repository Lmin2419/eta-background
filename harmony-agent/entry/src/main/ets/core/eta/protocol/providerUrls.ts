// Ported from app/src/main/kotlin/io/github/mangi/eta/agent/model/ProviderUrls.kt @ 3b1794d.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
export function normalizeBaseUrl(url: string): string {
  const value = url.trim();
  let end = value.length;
  while (end > 0 && value[end - 1] === '/') end--;
  return value.slice(0, end);
}
const append = (url: string, path: string): string => normalizeBaseUrl(url) + '/' + path.replace(/^\/+/, '');
export const ProviderUrls = {
  openAiChatCompletionsUrl: (url: string): string => append(url, 'chat/completions'),
  openAiResponsesUrl: (url: string): string => append(url, 'responses'), openAiModelsUrl: (url: string): string => append(url, 'models'),
  anthropicMessagesUrl: (url: string): string => append(url, 'v1/messages'), anthropicModelsUrl: (url: string): string => append(url, 'v1/models'),
  geminiInteractionsUrl: (url: string): string => append(url, 'interactions'), geminiModelsUrl: (url: string): string => append(url, 'models'),
};
