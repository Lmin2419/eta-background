// Local, inert text preview only. The caller must supply a user-selected JSON document.
// Android PANG schema reference: bc97071646536047e93e2c1f2ca8a19f68e89816,
// EtaBackupRepository.kt / ConversationEntities.kt. No runtime or storage imports.
import { EXTERNAL_LIMITS } from './externalChatReader';
import { exceedsLocalJsonByteLimit, parseBoundedLocalJson } from './boundedLocalJson';
export type ConversationImportSource = 'chatgpt' | 'claude' | 'pang';
export type ImportedTextRole = 'user' | 'assistant';
export interface ImportTextMessage { readonly role: ImportedTextRole; readonly text: string; readonly sourceOrder: number }
export interface ImportTextConversation {
  readonly externalId?:string;
  readonly externalSource?:'chatgpt'|'claude'; readonly createdAt?:number; readonly updatedAt?:number; readonly candidateId: string; readonly title: string; readonly messages: readonly ImportTextMessage[] }
export interface ImportTextPreview {
  readonly unreadable?:number;
  readonly source: ConversationImportSource;
  readonly conversations: readonly ImportTextConversation[];
  readonly counts: { readonly conversations: number; readonly messages: number; readonly omitted: number };
  readonly limitations: readonly string[];
}
const MAX_DOCUMENT = 8_000_000;
const MAX_CONVERSATIONS = 1000;
const MAX_JSON_VALUES = 1_000_000;
const MAX_MESSAGES = 20000;
const MAX_TEXT = 200_000;
const MAX_TOTAL_TEXT = 6_000_000;
type JsonObject = Record<string, unknown>;
function fail(): never { throw new Error('所选记录格式、版本或大小不受支持；没有修改本地数据。'); }
function obj(value: unknown): JsonObject {
  if (value === null || typeof value !== 'object' || Array.isArray(value)) return fail();
  return value as JsonObject;
}
function list(value: unknown, max: number): unknown[] {
  if (!Array.isArray(value) || value.length > max) return fail();
  return value;
}
function identifier(value: unknown,max=200): string {
  if (typeof value !== 'string' || value.length < 1 || value.length > max) return fail();
  return value;
}
function title(value: unknown,max=1000): string {
  if (value === null || value === undefined || value === '') return '未命名会话';
  if (typeof value !== 'string' || value.length > max) return fail();
  return value;
}
function text(value: unknown,max=MAX_TEXT): string {
  if (typeof value !== 'string' || value.length > max) return fail();
  return value;
}
class PreviewBuilder {
  readonly conversations: ImportTextConversation[] = [];
  private totalChars = 0;
  private totalMessages = 0;
  private inspected = 0;
  private omitted = 0;
  constructor(private readonly source: ConversationImportSource,readonly framed=false) {}
  get fromBackupStream():boolean {return this.framed&&this.source==='pang';}
  get maxText():number {return this.fromBackupStream?Number.MAX_SAFE_INTEGER:this.framed?EXTERNAL_LIMITS.textChars:MAX_TEXT;}
  get maxMessages():number {return this.fromBackupStream?Number.MAX_SAFE_INTEGER:this.framed?EXTERNAL_LIMITS.messages:MAX_MESSAGES;}
  get maxParts():number {return this.framed?Number.MAX_SAFE_INTEGER:300;}
  inspect(n = 1): void { this.inspected += n; if (this.inspected > this.maxMessages) fail(); }
  skip(n = 1): void { this.omitted += n; }
  message(role: ImportedTextRole, value: string, order: number): ImportTextMessage | undefined {
    if (!value.trim()) { this.skip(); return undefined; }
    this.totalChars += value.length; this.totalMessages++;
    if (value.length > this.maxText || (!this.framed && this.totalChars > MAX_TOTAL_TEXT) || this.totalMessages > this.maxMessages) return fail();
    return Object.freeze({role, text: value, sourceOrder: order});
  }
  add(name: string, messages: ImportTextMessage[]): void {
    if (messages.length === 0) { this.skip(); return; }
    this.conversations.push(Object.freeze({candidateId: 'preview-' + (this.conversations.length + 1), title: name,
      messages: Object.freeze(messages.slice())}));
  }
  finish(): ImportTextPreview {
    return Object.freeze({source: this.source, conversations: Object.freeze(this.conversations.slice()),
      counts: Object.freeze({conversations: this.conversations.length, messages: this.totalMessages, omitted: this.omitted}),
      limitations: Object.freeze(['只读文字预览；尚未写入会话库。', '附件、工具、系统消息、配置、凭据和其他非文字内容不导入。', '不恢复任务、不执行文本、不自动联网；需另行明确确认和接线。'])});
  }
}
function unique(ids: Set<string>, value: unknown,max=200): string {
  const id = identifier(value,max); if (ids.has(id)) return fail(); ids.add(id); return id;
}
function chatgpt(raw: unknown, b: PreviewBuilder): void {
  const ids = new Set<string>();
  for (const value of list(raw, MAX_CONVERSATIONS)) {
    const conversation = obj(value);
    if(Array.isArray(conversation.chat_messages))return fail();
    unique(ids, conversation.id ?? conversation.conversation_id,b.framed?EXTERNAL_LIMITS.id:200);
    const name = title(conversation.title,b.framed?EXTERNAL_LIMITS.title:1000);
    const mapping = obj(conversation.mapping);
    const keys = Object.keys(mapping); if(!b.framed)b.inspect(keys.length);
    const chain: JsonObject[] = [], visited = new Set<string>();
    let next: unknown = conversation.current_node;
    if (typeof next !== 'string') return fail();
    while (next !== null) {
      const id = identifier(next,b.framed?Number.MAX_SAFE_INTEGER:200);
      if (visited.has(id) || !Object.prototype.hasOwnProperty.call(mapping, id)) return fail();
      visited.add(id);
      const node = obj(mapping[id]);
      if (node.id !== undefined && node.id !== id) return fail();
      chain.push(node);
      next = node.parent ?? null;
      if (chain.length > b.maxMessages) return fail();
    }
    b.skip(keys.length - visited.size);
    const messages: ImportTextMessage[] = [];
    for (const [order,node] of chain.reverse().entries()) {
      if (node.message === null || node.message === undefined) continue;
      const message = obj(node.message);
      const role = obj(message.author).role;
      if (role !== 'user' && role !== 'assistant') { b.skip(); continue; }
      const content = obj(message.content);
      if (content.content_type !== 'text' && content.content_type !== 'multimodal_text') { b.skip(); continue; }
      const parts: string[] = [];
      for (const part of list(content.parts,b.maxParts)) {
        if (typeof part === 'string') parts.push(text(part,b.maxText)); else b.skip();
      }
      const m = b.message(role, parts.join('\n'), order); if (m) messages.push(m);
    }
    b.add(name, messages);
  }
}
function claude(raw: unknown, b: PreviewBuilder): void {
  const ids = new Set<string>();
  for (const value of list(raw, MAX_CONVERSATIONS)) {
    const conversation = obj(value);
    if(conversation.mapping !== null && conversation.mapping !== undefined)return fail();
    unique(ids, conversation.uuid,b.framed?EXTERNAL_LIMITS.id:200);
    const name = title(conversation.name,b.framed?EXTERNAL_LIMITS.title:1000);
    const rows = list(conversation.chat_messages,b.maxMessages); b.inspect(rows.length);
    const messages: ImportTextMessage[] = [], messageIds = new Set<string>();
    for (const [order,row] of rows.entries()) {
      const message = obj(row);
      if(message.uuid !== undefined && message.uuid !== null)unique(messageIds, message.uuid,b.framed?Number.MAX_SAFE_INTEGER:200);
      const role = message.sender === 'human' ? 'user' : message.sender === 'assistant' ? 'assistant' : undefined;
      if (!role) { b.skip(); continue; }
      const parts: string[] = [];
      if (message.content !== undefined && message.content !== null) {
        for (const value of list(message.content,b.maxParts)) {
          const block = obj(value);
          if (block.type === 'text') parts.push(text(block.text,b.maxText)); else b.skip();
        }
      }
      if (!parts.length && typeof message.text === 'string') parts.push(text(message.text,b.maxText));
      const m = b.message(role, parts.join('\n'), order); if (m) messages.push(m);
    }
    b.add(name, messages);
  }
}
interface PangMessage { id: string; order: number; role: string; content: unknown }
function pang(raw: unknown, b: PreviewBuilder): void {
  const doc = obj(raw);
  if (doc.format !== 'eta-backup' || doc.schemaVersion !== 6) return fail();
  const ids = new Set<string>(), messageIds = new Set<string>();
  const idLimit=b.fromBackupStream?Number.MAX_SAFE_INTEGER:200;
  const conversations = new Map<string, { name: string; deleted: boolean; rows: PangMessage[]; orders: Set<number> }>();
  for (const value of list(doc.conversations, b.fromBackupStream?Number.MAX_SAFE_INTEGER:MAX_CONVERSATIONS)) {
    const row = obj(value), id = unique(ids, row.id,idLimit);
    if (row.deleted_at !== undefined && row.deleted_at !== null &&
      (typeof row.deleted_at !== 'number' || !Number.isSafeInteger(row.deleted_at) || row.deleted_at < 0)) return fail();
    conversations.set(id, {name: title(row.title,b.fromBackupStream?Number.MAX_SAFE_INTEGER:1000), deleted: row.deleted_at !== null && row.deleted_at !== undefined, rows: [], orders: new Set<number>()});
  }
  const rows = list(doc.messages, b.maxMessages); b.inspect(rows.length);
  for (const value of rows) {
    const row = obj(value), id = unique(messageIds, row.id,idLimit), owner = conversations.get(identifier(row.conversationId,idLimit));
    if (!owner || typeof row.sortIndex !== 'number' || !Number.isSafeInteger(row.sortIndex) ||
      row.sortIndex < 0 || owner.orders.has(row.sortIndex) || typeof row.type !== 'string') return fail();
    owner.orders.add(row.sortIndex);
    if (owner.deleted || (row.type !== 'user' && row.type !== 'assistant')) { b.skip(); continue; }
    owner.rows.push({id, order: row.sortIndex, role: row.type, content: text(row.content,b.maxText)});
  }
  for (const c of conversations.values()) {
    if (c.deleted) { b.skip(); continue; }
    const messages: ImportTextMessage[] = [];
    c.rows.sort((a,z) => a.order-z.order);
    for (const row of c.rows) {
      const m = b.message(row.role === 'user' ? 'user' : 'assistant', text(row.content,b.maxText), row.order);
      if (m) messages.push(m);
    }
    b.add(c.name, messages);
  }
}
export function previewSelectedConversationJson(raw: string, source: ConversationImportSource): ImportTextPreview {
  if (typeof raw !== 'string' || !raw.trim() || exceedsLocalJsonByteLimit(raw,MAX_DOCUMENT)) return fail();
  let value: unknown;
  try { value = parseBoundedLocalJson(raw,MAX_JSON_VALUES); } catch (_) { return fail(); }
  const b = new PreviewBuilder(source);
  if (source === 'chatgpt') chatgpt(value, b);
  else if (source === 'claude') claude(value, b);
  else if (source === 'pang') pang(value, b);
  else return fail();
  return b.finish();
}

/** Called only after ExternalChatFrames has bounded and parsed a single row. */
export function previewExternalChat(value:unknown,source:'chatgpt'|'claude'):ImportTextPreview {
  const builder=new PreviewBuilder(source,true);
  if(source==='chatgpt')chatgpt([value],builder);else claude([value],builder);
  return builder.finish();
}

/** Metadata and text only, after the Android backup stream framed each row. */
export function previewPangRows(format:unknown,schemaVersion:unknown,conversations:JsonObject[],messages:JsonObject[]):ImportTextPreview {
  const builder=new PreviewBuilder('pang',true);
  pang({format,schemaVersion,conversations,messages},builder);
  return builder.finish();
}
