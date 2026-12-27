// 随身助手原创代码：当前可见回答、仅明确点击触发本机朗读的纯逻辑候选。
// No native service, network, microphone, files, audio capture or background job.
import { AgentChatMessageUi } from '../eta/model/conversation';

export const MAX_READ_ALOUD_LENGTH = 10000;
export type ReadAloudStatus = 'unavailable' | 'idle' | 'preparing' | 'playing' |
  'stopping' | 'stopped' | 'completed' | 'failed' | 'cleanup-failed';
export type ReadAloudEvent = 'started' | 'synthesis-complete' | 'playback-complete' | 'stopped' | 'failed';

export interface ReadAloudTarget {
  conversationId: string;
  messageId: string;
  text: string;
}

/** Only an actually revealed non-streaming assistant answer. Never reasoning, prompt, tools,
 * hidden messages or notices; do not infer a missing message or truncate it silently. */
// Android SpeechText.readable omits links, HTML, code, tables and images. The
// current Harmony parser has no complete speech projection; only literal answer
// text is eligible here. Do not mistake hidden Markdown source for spoken text.
function isLiteralAnswer(text: string): boolean {
  if(!text.trim() || text.length > MAX_READ_ALOUD_LENGTH ||
    /[<>`*_[\]\\|$~]|(?:^|[\r\n])(?: {4}|\t|[ \t]*(?:#|[+-]\s|\d+[.)]\s|[-=]{2,}[ \t]*(?:$|[\r\n])))/.test(text) ||
    /&(?:#[0-9]+|#x[0-9a-f]+|[a-z]+);/i.test(text) ||
    /(?:https?:\/\/|www\.|mailto:)/i.test(text) ||
    /[\u0000-\u0008\u000b\u000c\u000e-\u001f\u007f-\u009f\u202a-\u202e\u2066-\u2069]/.test(text)) return false;
  for(let i=0;i<text.length;i++){
    const unit=text.charCodeAt(i);
    if(unit>=0xd800&&unit<=0xdbff){const next=text.charCodeAt(++i);if(!(next>=0xdc00&&next<=0xdfff))return false;}
    else if(unit>=0xdc00&&unit<=0xdfff)return false;
  }
  return true;
}

export function readAloudTarget(conversationId: string, message: AgentChatMessageUi | undefined,
  revealed: boolean): ReadAloudTarget | undefined {
  if (!conversationId || !message?.id || message.kind !== 'assistant' || message.isStreaming ||
    !revealed || !isLiteralAnswer(message.content)) return undefined;
  return { conversationId, messageId: message.id, text: message.content };
}

/** Synthetic tests only until a native offline playback engine is independently verified. */
export interface LocalReadAloudEngine {
  play(text: string, requestId: string, event: (requestId: string, event: ReadAloudEvent) => void): void;
  stop(): void;
  shutdown(): void;
}

export interface LocalReadAloudPort {
  available(): boolean;
  createOffline(): Promise<LocalReadAloudEngine>;
}

/** Explicitly unavailable across both products until real offline capability can be verified. */
export class UnavailableReadAloudPort implements LocalReadAloudPort {
  available(): boolean { return false; }
  async createOffline(): Promise<LocalReadAloudEngine> { throw Error('offline-unavailable'); }
}

function equalTarget(a: ReadAloudTarget | undefined, b: ReadAloudTarget | undefined): boolean {
  return !!a && !!b && a.conversationId === b.conversationId && a.messageId === b.messageId && a.text === b.text;
}

export class LocalReadAloud {
  status: ReadAloudStatus;
  private foreground = false;
  private target: ReadAloudTarget | undefined;
  private current: ReadAloudTarget | undefined;
  private engine: LocalReadAloudEngine | undefined;
  private creating = false;
  private releasing = false;
  private generation = 0;
  private requestId = '';

  constructor(private port: LocalReadAloudPort, private changed: () => void = () => {}) {
    this.status = port.available() ? 'idle' : 'unavailable';
  }

  get canStart(): boolean {
    return this.foreground && !!this.target && !this.current && !this.creating && !this.releasing &&
      !this.engine && this.status !== 'unavailable' && this.status !== 'cleanup-failed';
  }

  foregroundChanged(value: boolean): void {
    this.foreground = value;
    if (!value) {
      this.target = undefined;
      this.stop();
    }
    this.changed();
  }

  /** Caller must synchronously update on leaving, hiding, changing/editing the selected answer,
   * or switching to another conversation. No observation initiates playback. */
  observe(target: ReadAloudTarget | undefined, visible: boolean): void {
    this.target = visible && this.foreground && this.status !== 'unavailable' && target && isLiteralAnswer(target.text) ? { ...target } : undefined;
    if (this.current && !equalTarget(this.current, this.target)) this.stop();
    this.changed();
  }

  /** A stale UI click cannot speak another answer, and two rapid taps cannot create two engines. */
  start(target: ReadAloudTarget): boolean {
    if (!this.canStart || !equalTarget(target, this.target) || !target.conversationId || !target.messageId || !isLiteralAnswer(target.text)) return false;
    this.current = { ...target };
    this.creating = true;
    const generation = ++this.generation;
    // No conversation/message id ever goes to the port.
    this.requestId = 'PangRead' + generation;
    this.setStatus('preparing');
    void this.prepare(generation);
    return true;
  }

  private async prepare(generation: number): Promise<void> {
    if (generation !== this.generation || !this.current || !this.foreground) {
      this.creating = false;
      this.setStatus('stopped');
      return;
    }
    let engine: LocalReadAloudEngine;
    try { engine = await this.port.createOffline(); }
    catch (_) {
      this.creating = false;
      if (generation === this.generation) this.finish('failed', false);
      else this.setStatus('stopped');
      return;
    }
    this.creating = false;
    if (generation !== this.generation || !this.current || !this.foreground ||
      !equalTarget(this.current, this.target)) {
      this.release(engine, false, 'stopped');
      return;
    }
    this.engine = engine;
    try {
      engine.play(this.current.text, this.requestId, (requestId, event) => {
        if (generation !== this.generation || requestId !== this.requestId || this.engine !== engine) return;
        if (event === 'started') this.setStatus('playing');
        else if (event === 'playback-complete') this.finish('completed', false);
        else if (event === 'stopped') this.finish('stopped', false);
        else if (event === 'failed') this.finish('failed', true);
        // Synthesis complete is not playback complete. Do not release prematurely.
      });
    } catch (_) {
      if (generation === this.generation) this.finish('failed', true);
    }
  }

  stop(): void {
    if (!this.current && !this.engine && !this.creating) return;
    this.finish('stopped', true);
  }

  private finish(status: ReadAloudStatus, stopPlayback: boolean): void {
    this.generation++;
    this.current = undefined;
    this.requestId = '';
    const engine = this.engine;
    this.engine = undefined;
    if (engine) this.release(engine, stopPlayback, status);
    else this.setStatus(this.creating ? 'stopping' : status);
  }

  private release(engine: LocalReadAloudEngine, stopPlayback: boolean, status: ReadAloudStatus): void {
    this.releasing = true;
    this.setStatus('stopping');
    let cleanupFailed = false;
    // Independently attempt shutdown even if stop rejects; no callback from this generation can
    // mutate the new state. An uncertain cleanup prevents starting another engine.
    if (stopPlayback) try { engine.stop(); } catch (_) { cleanupFailed = true; }
    try { engine.shutdown(); } catch (_) { cleanupFailed = true; }
    this.releasing = false;
    this.setStatus(cleanupFailed ? 'cleanup-failed' : status);
  }

  private setStatus(status: ReadAloudStatus): void {
    this.status = status;
    this.changed();
  }
}
