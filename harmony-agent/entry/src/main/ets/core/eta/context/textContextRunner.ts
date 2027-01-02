import { pendingSignedContext } from './ephemeralContext';
// Ported text-only execution seam from app/src/main/kotlin/io/github/mangi/eta/agent/model/AgentLoop.kt,
// AgentModelClient.kt @ 3b1794d. Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
// 不执行工具：请求带了工具时把模型要的调用原样交回给 AgentLoop，没带工具时照旧拒绝。
import { JsonObject, ProviderRequest, ProviderRunControl, ProviderEventSink, string } from '../protocol/providerTypes';
import { ConversationMessage, AgentContextSnapshot, contextSnapshot } from '../model/conversation';
import { AgentContextSession, ContextCompactionEvent } from './agentContextSession';
import { ContextProvider } from './agentContextCompactor';
import { transcript, toWire, toolCallIds } from './conversationWireCodec';
import { AgentModelFailure } from '../protocol/agentModelFailure';
export interface TextContextOptions { operationId: string; onSnapshot: (snapshot: AgentContextSnapshot) => Promise<void>; onCompaction?: (event: ContextCompactionEvent) => void; compactOnly?: boolean; afterFirstRequest?:boolean; carriedToolSummary?:boolean; }
export interface TextContextResult { assistant: JsonObject | null; transcript: ConversationMessage[]; contextSnapshot: AgentContextSnapshot | null; }
export class ContextExecutionFailure extends Error { constructor(readonly cause: unknown, readonly transcript: ConversationMessage[]) { super(cause instanceof Error ? cause.message : '模型请求未完成'); } }
export async function runTextContext(request: ProviderRequest, control: ProviderRunControl, provider: ContextProvider, emit: ProviderEventSink, options: TextContextOptions): Promise<TextContextResult> {
  const messages = request.messages.slice(); let systemCount = 0; while (messages[systemCount]?.role === 'system') systemCount++;
  // 工具来回的中间几轮只在内存里整理，不存成会话的上下文检查点；下一句话开始时再从已保存的对话整理。
  const continuing = messages[messages.length - 1]?.role !== 'user' || messages.some(m => m.role === 'tool');
  const persist = continuing ? async (): Promise<void> => {} : options.onSnapshot;
  const incremental: ConversationMessage[] = [], session = new AgentContextSession(request.config, messages, systemCount, options.operationId, provider, control, () => new Set(), options.onCompaction || (() => {}), persist, () => incremental.length);
  if (options.compactOnly) { await session.compact(true); return { assistant: null, transcript: [], contextSnapshot: session.snapshot() }; }
  try {
    await session.compact(); let inputTokens: number | null = null;
    // A context rejection before generation is the only safe replay here.
    // Counts, reasoning, hosted tools and empty block starts all consume it.
    let eligible=!options.afterFirstRequest&&(!request.purpose||request.purpose==='chat')&&
      request.config.autoCompactionEnabled!==false&&!!request.config.contextWindow&&!pendingSignedContext(messages);
    const ask=()=>provider({...request,messages},control,event=>{
      if(event.type!=='RequestStarted'&&event.type!=='ResponseHeaders')eligible=false;
      if(event.type==='Usage')inputTokens=event.contextInputTokens??event.usage.inputTokens??inputTokens;
      emit(event);
    });
    let assistant:JsonObject;
    try{assistant=await ask();}
    catch(error){
      if(!eligible||!(error instanceof AgentModelFailure)||!error.rejectedBeforeGeneration)throw error;
      control.check();
      await session.compact(true,false,false);
      control.check();
      assistant=await ask();
    }
    control.check(); const calls = toolCallIds(assistant).length;
    if (calls && request.tools.length && ['tool_calls', 'tool_use'].includes(string(assistant.finish_reason))) return { assistant, transcript: [], contextSnapshot: null };
    if (calls) throw new AgentModelFailure('TEXT_MODE_TOOL_CALL', false, '当前聊天未启用工具，返回的工具调用未执行');
    if (!['stop', 'end_turn'].includes(string(assistant.finish_reason)) || !string(assistant.content).trim()) throw new AgentModelFailure('TEXT_RESPONSE_INCOMPLETE', false, '模型回复未完整结束，请检查模型配置或输出长度');
    session.observeInputTokens(inputTokens); const durable = transcript([assistant])[0]; incremental.push(durable); messages.push(toWire(durable));
    await session.compact(false, true);
    if(options.carriedToolSummary&&!session.snapshot()){
      // A summary prepared between tool rounds becomes durable only once a
      // terminal answer exists. Never save protocol frames, tools or images.
      const retained=messages.slice(systemCount,-1).filter(m=>m._eta_context_summary||m.role==='user'&&typeof m.content==='string');
      if(retained.some(m=>m._eta_context_summary)){
        const clean=transcript(retained.concat({role:'assistant',content:string(assistant.content)}));
        const saved=contextSnapshot(options.operationId,clean);
        saved.coveredUserTurns=clean.reduce((n,m)=>n+m.compactedUserTurns,0);
        saved.consumedUserTurns=saved.coveredUserTurns+clean.filter(m=>m.role==='user').length;
        try{await options.onSnapshot(saved);control.check();return {assistant,transcript:incremental,contextSnapshot:saved};}
        catch(_){control.check();options.onCompaction?.({operationId:options.operationId,phase:'failed',before:inputTokens,reasonCode:'CONTEXT_CHECKPOINT_FAILED'});}
      }
    }
    return { assistant, transcript: incremental, contextSnapshot: session.snapshot() };
  } catch (failure) { control.check(); throw new ContextExecutionFailure(failure, incremental); }
}
