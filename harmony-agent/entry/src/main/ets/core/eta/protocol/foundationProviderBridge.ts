import { supportsHostedSearch } from '../../pang/model/providerDeployment';
import { requestBody } from '../../pang/model/customBody';
// Harmony adapter for app/src/main/kotlin/io/github/mangi/eta/agent/model/AgentProvider.kt,
// OpenAiResponsesProvider.kt and ResponsesEphemeralState.kt @ 3b1794d.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import type { HttpTransport, ModelSettings } from '../../model';
import { ContextProvider, compactContext, RetainedArchive } from '../context/agentContextCompactor';
import { pendingSignedContext } from '../context/ephemeralContext';
import { runTextContext } from '../context/textContextRunner';
import { ProviderEventSink, ProviderRequest } from './providerTypes';
import { providerSources } from '../../pang/chat/messageSources';
import { Message, ModelReply, RunControl, ToolCall } from '../../types';
import { ProviderModelConfig, JsonObject, ProviderUsage, string, ReasoningEffort } from './providerTypes';
import { completeOpenAiChatCompletions } from './openAiChatCompletionsProvider';
import { compatibleChatTransport } from './chatTransportCompatibility';
import { completeAnthropicMessages,anthropicContentBlocks,attachAnthropicBlocks } from './anthropicMessagesProvider';
import { completeOpenAiResponses } from './openAiResponsesProvider';
import { attachOutputItems, outputItems } from './responsesRequestBuilder';
import { completeGeminiInteractions } from './geminiInteractionsProvider';
import {attachGeminiSteps,geminiSteps,attachGeminiSuggestions,pendingGeminiSuggestions} from './geminiEphemeralState';
import { parseEffort } from '../storage/conversationCodec';
export function etaModelConfig(settings: ModelSettings, baseUrl: string): ProviderModelConfig {
  const hosted=settings.hostedWebSearchEnabled&&supportsHostedSearch(settings)&&(!settings.purpose||settings.purpose==='chat');
  return { ...(hosted?{hostedWebSearchEnabled:true,supportsSearchSuggestions:settings.protocol==='gemini'}:{}),
    baseUrl, apiKey: settings.apiKey, model: settings.model.trim(), systemPrompt: settings.systemPrompt || '',
    providerId: settings.providerId, providerType:settings.protocol, anthropicVersion:settings.anthropicVersion, providerSourceType: settings.providerSourceType, openAiEndpointMode: settings.protocol==='gemini'||settings.protocol==='anthropic'?'':settings.protocol === 'responses' ? 'responses' : 'chat_completions',
    contextWindow: settings.contextWindow, autoCompactionEnabled: settings.autoCompactionEnabled, thinkingEnabled: settings.thinkingEnabled, reasoningEffort: settings.reasoningEffort ? parseEffort(settings.reasoningEffort) as ReasoningEffort : settings.protocol==='gemini'?'default':null,
    reasoningCapabilities: settings.reasoningCapabilities, customHeaders: Object.entries(settings.extraHeaders || {}).map(([name, value]) => ({ name, value })),
    customBody:[...(settings.protocol==='anthropic'&&settings.maxOutputTokens?[{key:'max_tokens',value:settings.maxOutputTokens}]:[]),...requestBody(settings)],
    extraBodyJson: settings.maxOutputTokens ? JSON.stringify(settings.protocol==='gemini'?{generation_config:{max_output_tokens:settings.maxOutputTokens}}:{ [settings.protocol === 'responses' ? 'max_output_tokens' : 'max_tokens']: settings.maxOutputTokens }) : '' };
}
export function etaRequestMessages(messages: Message[]): JsonObject[] {
  return messages.map(m => { const row: JsonObject = { role: m.role, content: m.content, ...(m._eta_context_summary ? { _eta_context_summary: true, _eta_compacted_users: m._eta_compacted_users, _eta_summary_through_user: m._eta_summary_through_user } : {}), ...(m.tool_calls ? { tool_calls: m.tool_calls } : {}), ...(m.tool_call_id ? { tool_call_id: m.tool_call_id } : {}) };
    if (m.providerProtocol === 'responses' && m.providerParts) attachOutputItems(row, m.providerParts);if(m.providerProtocol==='anthropic'&&m.providerParts)attachAnthropicBlocks(row,m.providerParts);if(m.providerProtocol==='gemini'){if(m.providerParts)attachGeminiSteps(row,m.providerParts);attachGeminiSuggestions(row,m.providerSuggestions||[]);}if(m._eta_observation)row._eta_observation=true;if(m._eta_gemini_run_start)row._eta_gemini_run_start=true;return row; });
}
function providerFor(settings:ModelSettings,transport:HttpTransport,control:RunControl):ContextProvider {
  const responses = settings.protocol === 'responses',anthropic=settings.protocol==='anthropic',gemini=settings.protocol==='gemini',native=responses||anthropic||gemini;
  if (native && !transport.stream) throw Error('当前协议需要流式网络传输');
  const complete = responses ? completeOpenAiResponses : anthropic ? completeAnthropicMessages : gemini ? completeGeminiInteractions : completeOpenAiChatCompletions;
  const wire = native ? { stream: (...args: Parameters<NonNullable<HttpTransport['stream']>>) => transport.stream!(...args) } : compatibleChatTransport(transport, settings.streaming, control);
  return (request,run,sink)=>complete(request,run,wire,sink);
}

/** Compact an already completed batch. Signed tool exchanges must finish before their prefix changes. */
export async function compactFoundationHistory(settings:ModelSettings,baseUrl:string,transport:HttpTransport,
  messages:Message[],control:RunControl,operationId:string,keepRecentTurns=0,onUsage?:(usage:ProviderUsage)=>void,archive?:RetainedArchive):Promise<Message[]>{
  const wire=etaRequestMessages(messages);
  if(pendingSignedContext(wire))return messages;
  const systemCount=wire.findIndex(m=>m.role!=='system');
  if(systemCount<0)throw Error('暂无可压缩的对话');
  const provider=providerFor(settings,transport,control);
  const measured:ContextProvider=(request,run,emit)=>provider(request,run,event=>{
    if(event.type==='Usage')onUsage?.(event.usage);
    return emit(event);
  });
  const candidate=await compactContext(etaModelConfig(settings,baseUrl),measured,
    control,wire,systemCount,new Set(),operationId,false,keepRecentTurns,archive,archive&&!keepRecentTurns?'latest':'auto');
  control.check();
  // Preserve the original live user goal and its image parts; no raw tools are restored from storage.
  return candidate.map(m=>{
    const index=wire.indexOf(m);
    return index>=0?messages[index]:m as unknown as Message;
  });
}
export async function completeFoundationProvider(settings: ModelSettings, baseUrl: string, transport: HttpTransport, tools: JsonObject[], messages: Message[], control: RunControl, onText?: (text: string) => void, onReasoning?: (text: string) => void): Promise<ModelReply> {
  const anthropic=settings.protocol==='anthropic',gemini=settings.protocol==='gemini';
  const complete=providerFor(settings,transport,control);
  const started=settings.elapsedClock?.();
  const text = new Map<number, string>(), reasoning = new Map<number, string>(); let usage: ProviderUsage | undefined;
  let lastText = '', lastReasoning = '';
  let firstDelta:number|undefined;
  const publish = (kind: string): void => { if (kind === 'TEXT') { const next = [...text.values()].join(''); if (next !== lastText) { lastText = next; onText?.(next); } } else if (kind === 'THINKING') { const next = [...reasoning.values()].join(''); if (next !== lastReasoning) { lastReasoning = next; onReasoning?.(next); } } };
  const request: ProviderRequest = { purpose:settings.purpose, config: etaModelConfig(settings, baseUrl), messages: etaRequestMessages(messages), tools, sessionId: settings.sessionId || '' };
  const receive: ProviderEventSink = event => {
    control.check();
    if (settings.purpose==='title_generation'&&(event.type==='HostedToolStarted'||event.type==='BlockStart'&&event.kind==='TOOL_CALL'))throw Error('生成标题时拒绝调用工具');
    if (event.type === 'Usage') usage = event.usage;
    if(firstDelta===undefined&&event.type==='BlockDelta'&&event.delta&&(event.kind==='TEXT'||event.kind==='THINKING'))
      firstDelta=settings.elapsedClock?.();
    if (event.type === 'BlockDelta' || event.type === 'BlockEnd') {
      const target = event.kind === 'TEXT' ? text : event.kind === 'THINKING' ? reasoning : null;
      if (target) { target.set(event.index, event.type === 'BlockDelta' ? (target.get(event.index) || '') + event.delta : event.content); publish(event.kind); }
    }
  };
  const result = settings.contextCompaction ? (await runTextContext(request, control, complete, receive, settings.contextCompaction)).assistant! : await complete(request, control, receive);
  const finalText = string(result.content), finalReasoning = string(result.reasoning_content);
  if (finalText !== lastText) onText?.(finalText); if (finalReasoning !== lastReasoning) onReasoning?.(finalReasoning);
  const parts = gemini?geminiSteps(result):anthropic?anthropicContentBlocks(result):outputItems(result);
  // The legacy durable TokenUsage requires both integer counts. Missing counters
  // cannot be recorded as zero; an explicit provider zero is still a real value.
  // Keep the separate Provider Usage events (including partial context information)
  // for context management. Do not claim a complete durable record from them.
  const validCounter=(value:number|null|undefined):value is number=>typeof value==='number'&&Number.isSafeInteger(value)&&value>=0;
  const input=usage?.inputTokens,output=usage?.outputTokens;
  const total=validCounter(usage?.contextTokens)?usage!.contextTokens:validCounter(input)&&validCounter(output)?input+output:null;
  const end=settings.elapsedClock?.();
  const decodeMs=firstDelta===undefined||end===undefined?0:end-firstDelta;
  const measured=validCounter(output)&&output>0&&Number.isSafeInteger(decodeMs)&&decodeMs>0&&
    (settings.streaming!==false||anthropic||gemini||settings.protocol==='responses')?{decodeMs,decodeTokens:output}:{};
  const elapsed=started===undefined||end===undefined?0:end-started;
  const ttft=started===undefined||firstDelta===undefined?0:firstDelta-started;
  const streaming=settings.streaming!==false||anthropic||gemini||settings.protocol==='responses';
  const durableUsage=validCounter(input)&&validCounter(output)&&validCounter(total)?{input,output,total,...measured,
    ...(elapsed>0&&Number.isSafeInteger(elapsed)?{llmMs:elapsed,stepCount:1}:{}),
    ...(streaming&&ttft>0&&Number.isSafeInteger(ttft)?{ttftMs:ttft,ttftSteps:1}:{}),
    ...(validCounter(usage?.cachedTokens)?{cachedTokens:usage!.cachedTokens!}:{}),
    ...(anthropic&&validCounter(usage?.contextTokens)&&usage!.contextTokens!>input?{promptTokens:usage!.contextTokens!,
      cacheWriteTokens:Math.max(0,usage!.contextTokens!-input-(usage?.cachedTokens||0))}:{}),
    ...(validCounter(usage?.reasoningTokens)?{reasoningTokens:usage!.reasoningTokens!}:{})}:undefined;
  const sources=providerSources(parts||[{type:'message',content:[result]}]);
  return { ...(sources.length?{sources}:{}),message: { role: 'assistant', content: finalText, ...(Array.isArray(result.tool_calls) ? { tool_calls: result.tool_calls as ToolCall[] } : {}), ...(parts ? { providerProtocol: gemini?'gemini':anthropic?'anthropic':'responses', providerParts: parts as JsonObject[],...(gemini?{providerSuggestions:pendingGeminiSuggestions(result) as string[]}:{}) } : {}) },
    finishReason: foundationFinishReason(string(result.finish_reason)), reasoning: finalReasoning,
    ...(durableUsage ? { usage: durableUsage } : {}) };
}
export function implementedProtocol(protocol?: string): boolean { return !protocol || protocol === 'chat_completions' || protocol === 'responses' || protocol === 'anthropic' || protocol === 'gemini'; }

export const completeFoundationResponses = completeFoundationProvider;

// AgentProvider.kt AssistantStopReason adapted to the existing ModelReply spelling.
export function foundationFinishReason(value:string):string {switch(value.trim().toLowerCase()){case 'end_turn':return 'stop';case 'tool_use':return 'tool_calls';case 'max_tokens':return 'length';case 'refusal':return 'content_filter';default:return value;}}
