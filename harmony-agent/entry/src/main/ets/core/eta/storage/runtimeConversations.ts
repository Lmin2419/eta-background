import { durableChatRows, separateTrash } from '../../pang/chat/conversationManagement';
// PANG adapter for ConversationDao.kt and AgentConversationStore.kt @ 3b1794d.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { ChatTurn, Conversation, ConversationDocument, parseConversationDocument, parseConversationValue } from '../../conversations';
import { AgentConversationStore, MESSAGE_PAGE_SIZE, putConversation, putMessage } from './agentConversationStore';
import { conversationRow, MessageRow } from './conversationDao';
import { valueEqual } from './conversationCodec';
import { storeText, restoreText, extendMessageText, CHUNK_CHARS, REFERENCE_PREFIX } from './chunkedText';
import { decodeLegacySnapshot, validateLegacySnapshot, legacyRows, readMigrationRecord } from './legacyConversationMigration';
import { MigrationDao } from './migrationPorts';
import { ConversationSqlConnection, SqlConversationDatabase, SqlValue, SqlRow, withConversationDao } from './sqlConversationDatabase';
import { EtaMessageDefaults } from '../tokens';
import { RuntimeMessagePages, prepareTurnBodies } from './runtimeMessagePages';
import { SystemNoticeCode } from '../model/conversation';

interface RetainedRange { first:number; end:number; turns:number }
const ACTIVE = 'pang_eta_active_v1';
const PROJECTS = 'pang_projects_v1';
const TABLES = ['eta_conversations', 'conversation_messages', 'conversation_context_checkpoints',
  'agent_text_chunks', 'conversation_selection', 'migration_records', 'pang_chat_headers', 'pang_turns'];

/** 0.9 already owns a table named conversations in assistant.db. Keep it intact.
 * Only identifiers in DAO-generated statements change. Bound values and the
 * logical chunk owner name in the deletion trigger stay untouched. */
class NamespacedSql implements ConversationSqlConnection {
  constructor(private raw: ConversationSqlConnection) {}
  private rewrite(sql: string): string { return sql.replace(/\bconversations\b(?!')/g, 'eta_conversations'); }
  execute(sql: string, args?: SqlValue[]): Promise<void> { return this.raw.execute(this.rewrite(sql), args); }
  query(sql: string, args?: SqlValue[]): Promise<SqlRow[]> { return this.raw.query(this.rewrite(sql), args); }
  begin(): Promise<void> { return this.raw.begin(); }
  commit(): Promise<void> { return this.raw.commit(); }
  rollback(): Promise<void> { return this.raw.rollback(); }
}

function header(c: Conversation): Omit<Conversation,'turns'|'modelCheckpoint'> {
  const { turns, modelCheckpoint, ...fields } = c;
  return fields;
}
function turnRows(c: Conversation,turn: ChatTurn): MessageRow[] {
  const rows=legacyRows({...c,turns:[turn]});
  // The one-shot 0.9 importer marks an abandoned run as interrupted. A live
  // run gets that notice only if the repository actually recovers it.
  if (turn.status==='running' && rows[rows.length-1].type==='system_notice') rows.pop();
  return rows;
}
function turnMetadata(turn: ChatTurn): string {
  // Bodies and attachment references have exactly one owner, the Eta message rows.
  // The sidecar keeps lossless PANG step IDs/times, supplements and usage.
  return JSON.stringify({ ...turn, request: '', reply: '', reasoning: turn.reasoning === undefined ? undefined : '',
    attachments: turn.attachments === undefined ? undefined : [] });
}
const empty = (): ConversationDocument => ({version:1, selectedId:'', conversations:[]});
function verify(condition: boolean): void { if (!condition) throw Error('会话迁移核验失败，原记录已保留'); }

/** Check even the old backup rows through bounded cursor cells. The caller
 * supplies a SELECT id,payload statement from the restore adapter. SQLite
 * counts Unicode characters, so a chunk never splits an emoji. */
export async function readBackupPayloads(sql: ConversationSqlConnection, statement: string, bindings: SqlValue[] = []): Promise<Map<string,string>> {
  const entries=new Map<string,string>();
  for(let offset=1;;offset+=CHUNK_CHARS){
    const rows=await sql.query('SELECT id,substr(payload,?,?) AS part,length(payload) AS size FROM ('+statement+') WHERE length(payload)>=?',
      [offset,CHUNK_CHARS,...bindings,offset-1]);
    let more=false;
    for(const row of rows){
      verify(typeof row.id==='string'&&typeof row.part==='string'&&typeof row.size==='number');
      const id=String(row.id);
      entries.set(id,(entries.get(id)||'')+row.part);
      if(offset+CHUNK_CHARS<=Number(row.size))more=true;
    }
    if(!more)return entries;
  }
}

export class RuntimeConversations {
  private sql: NamespacedSql;
  private database: SqlConversationDatabase;
  private store: AgentConversationStore;
  private legacy = false;
  constructor(private raw: ConversationSqlConnection) {
    this.sql = new NamespacedSql(raw);
    this.database = new SqlConversationDatabase(this.sql);
    this.store = new AgentConversationStore(this.database);
  }

  /** Must run outside the backup transaction. Schema setup enables foreign keys. */
  async prepare(): Promise<void> {
    await this.database.transaction(async () => {
      await this.sql.execute('CREATE TABLE IF NOT EXISTS pang_chat_headers (id TEXT PRIMARY KEY REFERENCES eta_conversations(id) ON DELETE CASCADE, metadata TEXT NOT NULL)');
      await this.sql.execute('CREATE TABLE IF NOT EXISTS pang_turns (id TEXT PRIMARY KEY REFERENCES conversation_messages(id) ON DELETE CASCADE, metadata TEXT NOT NULL)');
      // RdbStore.createTransaction() may lease a fresh connection. FK enforcement
      // is per connection and cannot be enabled after BEGIN. Retain cascades
      // even on a new lease with the SQLite default foreign_keys=OFF.
      await this.sql.execute('CREATE TRIGGER IF NOT EXISTS pang_delete_turn AFTER DELETE ON conversation_messages BEGIN DELETE FROM pang_turns WHERE id=OLD.id; END');
      await this.sql.execute('CREATE TRIGGER IF NOT EXISTS pang_delete_messages AFTER DELETE ON eta_conversations BEGIN DELETE FROM conversation_messages WHERE conversationId=OLD.id; END');
      await this.sql.execute('CREATE TRIGGER IF NOT EXISTS pang_delete_checkpoint AFTER DELETE ON eta_conversations BEGIN DELETE FROM conversation_context_checkpoints WHERE conversationId=OLD.id; END');
      await this.sql.execute('CREATE TRIGGER IF NOT EXISTS pang_delete_header AFTER DELETE ON eta_conversations BEGIN DELETE FROM pang_chat_headers WHERE id=OLD.id; END');
    });
  }
  private async active(): Promise<boolean> {
    const rows = await this.raw.query('SELECT payload FROM documents WHERE id=?', [ACTIVE]);
    if (!rows.length) return false;
    verify(rows[0].payload === '1');
    return true;
  }
  /** The installed 0.9 database already has one row per chat. Hold only one
   * raw JSON payload at a time and keep the snapshot pinned until verification.
   * No full JSON document, duplicate parse or second full-store read. */
  private async migrateRows():Promise<ConversationDocument>{
    await this.prepare();
    return this.database.migrationTransaction(async dao=>{
      verify((await dao.conversationIdentities()).length===0);
      const meta=await readBackupPayloads(this.raw,'SELECT id,payload FROM documents WHERE id=?',['conversation_meta']);
      const fields=JSON.parse(meta.get('conversation_meta')||'null') as ConversationDocument;
      const doc=parseConversationValue({...fields,conversations:[]});
      doc.selectedId=fields.selectedId;
      for(let offset=0;;offset+=MESSAGE_PAGE_SIZE){
        const ids=await this.raw.query('SELECT id FROM conversations ORDER BY rowid LIMIT ? OFFSET ?',[MESSAGE_PAGE_SIZE,offset]);
        for(const row of ids){
          const id=String(row.id);
          const parts=await readBackupPayloads(this.raw,'SELECT id,payload FROM conversations WHERE id=?',[id]);
          const chat=JSON.parse(parts.get(id)||'null') as Conversation;
          const single=validateLegacySnapshot({version:1,selectedId:id,conversations:[chat]});
          const source=parseConversationValue({...single,projects:doc.projects}).conversations[0];
          if(this.raw.queryCommitted){
            // Release this legacy JSON and its decoded bodies before reading
            // the next chat. Keep the header for the final cross-check only.
            await this.writeChanges(dao,empty(),{version:1,selectedId:'',conversations:[source]});
            await this.verifyMigratedChat(dao,source);
            doc.conversations.push({...source,turns:[]});
          }else doc.conversations.push(source);
        }
        if(ids.length<MESSAGE_PAGE_SIZE)break;
      }
      verify(doc.conversations.length?doc.conversations.some(c=>c.id===doc.selectedId):doc.selectedId==='');
      if(!this.raw.queryCommitted){
        await this.install(dao,doc);
        return doc;
      }
      await this.writeChanges(dao,empty(),{...doc,conversations:[]});
      const indexed=await this.read(dao);
      verify(indexed.selectedId===doc.selectedId&&valueEqual(indexed.projects,doc.projects));
      verify(indexed.conversations.length===doc.conversations.length);
      for(const [i,c] of indexed.conversations.entries())verify(valueEqual({...c,turns:[]},doc.conversations[i]));
      await this.raw.execute('INSERT OR REPLACE INTO documents(id,payload) VALUES(?,?)',[ACTIVE,'1']);
      return indexed;
    });
  }

  private async verifyMigratedChat(dao:MigrationDao,source:Conversation):Promise<void>{
    const loaded:Conversation={...source,turns:[]};
    const byId=new Map([[source.id,loaded]]);
    let next=0;
    for(let offset=0;;offset+=MESSAGE_PAGE_SIZE){
      const page=await dao.messageRowsPage(source.id,MESSAGE_PAGE_SIZE,offset);
      await this.readPage(dao,byId,page);
      // A message page can end between a user's request and the answer.
      const keep=page.length===MESSAGE_PAGE_SIZE?1:0;
      const ready=loaded.turns.splice(0,Math.max(0,loaded.turns.length-keep));
      for(const turn of ready)verify(valueEqual(source.turns[next++],turn));
      if(!keep)break;
    }
    verify(next===source.turns.length);
  }

  /** Called by the same serial owner as legacy writes. Never fall back to stale
   * data if a previously activated store is unavailable. */
  async open(readLegacy: () => Promise<string>): Promise<ConversationDocument> {
    if (await this.active()) {
      await this.prepare();
      return this.database.migrationTransaction(dao => this.read(dao));
    }
    if((await this.raw.query('SELECT id FROM documents WHERE id=?',['conversation_meta'])).length){
      try{
        const source=await this.migrateRows();
        this.legacy=false;
        return source;
      }catch(error){
        if(await this.active())throw error;
        this.legacy=true;
        return parseConversationDocument(await readLegacy());
      }
    }
    const raw = await readLegacy();
    const source = raw ? parseConversationDocument(raw) : empty();
    try {
      if (raw) decodeLegacySnapshot(raw);
      await this.prepare();
      const installed=await this.database.migrationTransaction(async dao => {
        verify((await dao.conversationIdentities()).length === 0);
        await this.install(dao, source);
        if (raw !== await readLegacy()) throw Error('旧会话已变化');
        return this.raw.queryCommitted&&source.conversations.length?this.read(dao):source;
      });
      this.legacy = false;
      return installed;
    } catch (error) {
      if (await this.active()) throw error;
      this.legacy = true;
    }
    return source;
  }

  async save(before: ConversationDocument, after: ConversationDocument, fallback: (raw: string) => Promise<void>): Promise<void> {
    if (this.legacy) {
      if (!await this.active()) return fallback(JSON.stringify(after));
      this.legacy = false;
    }
    await this.database.migrationTransaction(dao => this.writeChanges(dao, before, after));
  }
  recent(id: string) { return this.store.loadRecentMessages(id); }
  earlier(id: string, before: number) { return this.store.loadEarlierMessages(id,before); }
  search(query: string, codes: SystemNoticeCode[], check: () => void): Promise<Set<string> | null> {
    if (this.legacy) return Promise.resolve(null);
    return this.store.searchConversationIds(query, codes, check);
  }

  /** Participates in the outer backup transaction. Even the retained previous
   * snapshot is replaced atomically. No row payload travels through a cursor. */
  async replaceInTransaction(doc: ConversationDocument): Promise<void> {
    for (const table of TABLES) {
      const previous = 'backup_previous_' + table;
      await this.sql.execute('DROP TABLE IF EXISTS ' + previous);
      await this.sql.execute('CREATE TABLE ' + previous + ' AS SELECT * FROM ' + table);
      const mismatch = await this.sql.query('SELECT * FROM ' + table + ' EXCEPT SELECT * FROM ' + previous + ' LIMIT 1');
      verify(mismatch.length === 0);
    }
    await this.sql.execute('DELETE FROM eta_conversations');
    await this.sql.execute('DELETE FROM migration_records');
    await this.sql.execute('DELETE FROM agent_text_chunks');
    await this.sql.execute('DELETE FROM conversation_selection');
    await withConversationDao(this.sql, dao => this.install(dao, doc));
  }

  /** Called after verification but before the outer COMMIT. Do not publish
   * this view (or read a deferred body) until the commit succeeds. */
  stagedView(doc:ConversationDocument):Promise<ConversationDocument>{
    return this.raw.queryCommitted?withConversationDao(this.sql,dao=>this.read(dao)):Promise.resolve(doc);
  }

  private async install(dao: MigrationDao, doc: ConversationDocument): Promise<void> {
    await this.writeChanges(dao, empty(), doc);
    // Validate with at most one page plus a split turn in memory. A large
    // restore must not build a second complete copy of the backup.
    await this.read(dao,doc);
    await this.raw.execute('INSERT OR REPLACE INTO documents(id,payload) VALUES(?,?)', [ACTIVE, '1']);
  }

  private async writeChanges(dao: MigrationDao, before: ConversationDocument, after: ConversationDocument): Promise<void> {
    const prior = new Map(durableChatRows(before).map(c => [c.id,c]));
    for (const c of durableChatRows(after)) {
      const old = prior.get(c.id);
      prior.delete(c.id);
      if (old === c) continue;
      if (!old || !valueEqual(header(old),header(c))) {
        const title=await storeText(dao,'conversations',c.id,'title',c.title);
        await putConversation(dao,{...conversationRow(c.id,title,c.updatedAt), createdAt:c.createdAt,
          modelId:c.preferredModel || null, reasoningEffort:c.reasoningOverride || 'default'});
        const payload = await storeText(dao,'conversations',c.id,'header',JSON.stringify(header(c)));
        await this.sql.execute('INSERT INTO pang_chat_headers(id,metadata) VALUES(?,?) ON CONFLICT(id) DO UPDATE SET metadata=excluded.metadata',[c.id,payload]);
      }
      if (old?.modelCheckpoint !== c.modelCheckpoint) {
        const historyJson = await storeText(dao,'conversation_context_checkpoints',c.id,'history',JSON.stringify(c.modelCheckpoint || null));
        await dao.putCheckpoint({conversationId:c.id, historyJson, journalJson:'[]'});
      }
      if (old?.turns === c.turns) continue;
      const previous = old?.turns || [];
      let prefix = 0;
      while (prefix < previous.length && previous[prefix] === c.turns[prefix]) prefix++;
      if (prefix === previous.length && prefix === c.turns.length) continue;
      let index = 0;
      let retained:Map<number,RetainedRange>|undefined;
      if (prefix < previous.length) {
        const key = JSON.stringify([c.id, previous[prefix].id, 'user']);
        const row = await this.sql.query('SELECT sortIndex FROM conversation_messages WHERE id=? AND conversationId=?',[key,c.id]);
        verify(row.length === 1);
        index = Number(row[0].sortIndex);
        if (old && previous.length===c.turns.length && c.turns[prefix].id===previous[prefix].id &&
            c.turns.slice(prefix+1).every((turn,i)=>turn===previous[prefix+1+i]) &&
            await this.patchTurn(dao,c,previous[prefix],c.turns[prefix],index,prefix===c.turns.length-1)) continue;
        retained=await this.retainedRanges(dao,c,previous,prefix);
        if(retained.size){
          // Preserve lazy bodies and their chunks. Negative ordinals are
          // transaction-local scratch space, disjoint from every final row.
          await this.sql.execute('UPDATE conversation_messages SET sortIndex=-sortIndex-1 WHERE conversationId=? AND sortIndex>=?',[c.id,index]);
        }else await dao.deleteMessagesFrom(c.id,index);
      } else if (prefix) index = await dao.nextMessageIndex(c.id);
      for (let i = prefix; i < c.turns.length; i++) {
        const range=retained?.get(i);
        if(range){
          await this.sql.execute('UPDATE conversation_messages SET sortIndex=-sortIndex-1+? WHERE conversationId=? AND sortIndex BETWEEN ? AND ?',
            [index-range.first,c.id,-range.end,-range.first-1]);
          index+=range.end-range.first;
          i+=range.turns-1;
          continue;
        }
        const turn = c.turns[i];
        for (const row of turnRows(c,turn)) {
          row.sortIndex = index++;
          await this.putRow(dao,row);
          if (row.type === 'user') await this.putTurn(dao,row.id,turn);
        }
      }
      if(retained?.size)await this.sql.execute('DELETE FROM conversation_messages WHERE conversationId=? AND sortIndex<0',[c.id]);
    }
    for (const id of prior.keys()) await dao.deleteConversation(id);
    if (before.selectedId !== after.selectedId) await dao.setSelectedId(after.selectedId || null);
    if (!valueEqual(before.projects,after.projects)) {
      const projects = JSON.stringify(after.projects ?? null);
      await dao.putMigrationRecord(PROJECTS,await storeText(dao,'migration_records',PROJECTS,'value',projects));
    }
  }

  /** A middle edit may retain thousands of later turns. Locate only the
   * boundaries of unchanged runs, by the same stable user IDs as putTurn.
   * Never compute a row count by expanding the retained message bodies. */
  private async retainedRanges(dao:MigrationDao,c:Conversation,previous:ChatTurn[],prefix:number):Promise<Map<number,RetainedRange>>{
    const ranges=new Map<number,RetainedRange>();
    if(prefix>=c.turns.length)return ranges;
    const positions=new Map<ChatTurn,number>();
    for(let i=prefix;i<previous.length;i++)positions.set(previous[i],i);
    const anchors=new Set<number>();
    for(let i=prefix;i<c.turns.length;){
      const first=positions.get(c.turns[i]);
      if(first===undefined){i++;continue;}
      let turns=1;
      while(i+turns<c.turns.length&&c.turns[i+turns]===previous[first+turns])turns++;
      const end=first+turns;
      ranges.set(i,{first,end,turns});
      anchors.add(first);anchors.add(end);
      i+=turns;
    }
    if(!ranges.size)return ranges;
    const ordinals=new Map<number,number>(),ids=new Map<string,number>();
    for(const i of anchors){
      if(i===previous.length)ordinals.set(i,await dao.nextMessageIndex(c.id));
      else ids.set(JSON.stringify([c.id,previous[i].id,'user']),i);
    }
    const keys=Array.from(ids.keys());
    for(let i=0;i<keys.length;i+=MESSAGE_PAGE_SIZE){
      const page=keys.slice(i,i+MESSAGE_PAGE_SIZE);
      const rows=await this.sql.query('SELECT id,sortIndex FROM conversation_messages WHERE conversationId=? AND id IN ('+page.map(()=>'?').join(',')+')',
        [c.id,...page]);
      verify(rows.length===page.length);
      for(const row of rows)ordinals.set(ids.get(String(row.id))!,Number(row.sortIndex));
    }
    for(const range of ranges.values()){
      range.first=ordinals.get(range.first)!;
      range.end=ordinals.get(range.end)!;
      verify(Number.isSafeInteger(range.first)&&Number.isSafeInteger(range.end)&&range.first>=0&&range.end>range.first);
    }
    return ranges;
  }

  private async putRow(dao: MigrationDao,row: MessageRow): Promise<void> {
    const value=row.resultSummary;
    if (value!==null && (value.length>CHUNK_CHARS || value.startsWith(REFERENCE_PREFIX))) {
      const resultSummary=await storeText(dao,'conversation_messages',row.id,'result',value);
      await putMessage(dao,{...row,resultSummary});
    } else {
      if (row.type==='tool'||row.type==='system_notice') await dao.deleteTextChunks('conversation_messages',row.id,'result');
      await putMessage(dao,row);
    }
  }

  private async putTurn(dao: MigrationDao, id: string, turn: ChatTurn): Promise<void> {
    const metadata = await storeText(dao,'conversation_messages',id,'turn',turnMetadata(turn));
    await this.sql.execute('INSERT INTO pang_turns(id,metadata) VALUES(?,?) ON CONFLICT(id) DO UPDATE SET metadata=excluded.metadata',[id,metadata]);
  }

  /** These rows belong to the running turn and their previous strings were
   * committed by this owner. Inspect only the reference and chunk indices.
   * Missing chunks, unexpected layouts and corrections use the full writer. */
  private async extendProgress(dao: MigrationDao, row: MessageRow, previous: MessageRow): Promise<boolean> {
    if ((row.type !== 'assistant' && row.type !== 'thinking') || row.imagesJson !== '[]' ||
        previous.content.length <= CHUNK_CHARS || row.content.length <= previous.content.length) return false;
    const [info] = await this.sql.query(
      "SELECT m.content AS reference,COUNT(k.chunkIndex) AS n,MIN(k.chunkIndex) AS first,MAX(k.chunkIndex) AS last " +
      "FROM conversation_messages m JOIN agent_text_chunks k ON k.ownerTable='conversation_messages' " +
      "AND k.ownerId=m.id AND k.field='content' WHERE m.id=? GROUP BY m.id", [row.id]);
    if (!info || info.first !== 0 || info.last !== Number(info.n) - 1) return false;
    const content = await extendMessageText(dao,row.id,previous.content,row.content,String(info.reference),Number(info.n));
    if (content === null) return false;
    await dao.putMessage({...row,content});
    return true;
  }

  /** Avoid rewriting even the user message when a streaming reply is updated.
   * A new step can displace the previous answer in the active tail. */
  private async patchTurn(dao: MigrationDao,c: Conversation,before: ChatTurn,after: ChatTurn,start: number,last: boolean): Promise<boolean> {
    const oldRows=turnRows(c,before),rows=turnRows(c,after);
    let aligned=0;
    while (aligned<oldRows.length && oldRows[aligned].id===rows[aligned]?.id) aligned++;
    if (!last && (aligned!==oldRows.length || aligned!==rows.length)) return false;
    if (aligned<oldRows.length) await dao.deleteMessagesFrom(c.id,start+aligned);
    let extended=false;
    for (let i=0;i<rows.length;i++) {
      const row=rows[i];
      if (i<aligned && (Object.keys(row) as (keyof MessageRow)[]).every(k=>row[k]===oldRows[i][k])) continue;
      row.sortIndex=start+i;
      if (i<aligned && before.status==='running' && await this.extendProgress(dao,row,oldRows[i])) {
        extended=true;
        continue;
      }
      await this.putRow(dao,row);
    }
    // Only a verified chunk append can reuse the earlier checkpoint. A
    // replacement retains the normal full turn write, including its sidecar.
    if (!extended || turnMetadata(before)!==turnMetadata(after)) await this.putTurn(dao,rows[0].id,after);
    return true;
  }

  private async read(dao: MigrationDao, expected?: ConversationDocument): Promise<ConversationDocument> {
    const selectedId = await dao.selectedId() || '';
    const projects = JSON.parse(await readMigrationRecord(dao,PROJECTS) || 'null');
    if (expected) verify(selectedId===expected.selectedId && valueEqual(projects ?? undefined,expected.projects));
    const expectedRows=expected?durableChatRows(expected):[];
    const byId = new Map<string,Conversation>();
    const checking = new Map<string,{source: Conversation; index: number}>();
    for (let offset = 0;; offset += MESSAGE_PAGE_SIZE) {
      const page = await this.sql.query(
        'SELECT c.id,c.title,c.createdAt,c.updatedAt,h.metadata,k.historyJson FROM eta_conversations c ' +
        'LEFT JOIN pang_chat_headers h ON h.id=c.id LEFT JOIN conversation_context_checkpoints k ON k.conversationId=c.id ' +
        'ORDER BY c.rowid LIMIT ? OFFSET ?',[MESSAGE_PAGE_SIZE,offset]);
      for (const row of page) {
        const id = String(row.id);
        const header = JSON.parse(await restoreText(dao,'conversations',id,'header',String(row.metadata)));
        const title = await restoreText(dao,'conversations',id,'title',String(row.title));
        verify(header && header.id===id && header.title===title && header.createdAt===row.createdAt && header.updatedAt===row.updatedAt);
        const c: Conversation = {...header,turns:[]};
        if (row.historyJson) {
          const cp = JSON.parse(await restoreText(dao,'conversation_context_checkpoints',id,'history',String(row.historyJson)));
          if (cp) c.modelCheckpoint = cp;
        }
        if (expected) {
          const source = expectedRows[byId.size];
          verify(!!source && valueEqual({...source,turns:[]},c));
          checking.set(c.id,{source,index:0});
        }
        byId.set(c.id,c);
      }
      if (page.length < MESSAGE_PAGE_SIZE) break;
    }
    if (expected) verify(expectedRows.length === byId.size);
    const rows=separateTrash([...byId.values()]);
    verify(selectedId ? rows.conversations.some(c=>c.id===selectedId) : rows.conversations.length===0);
    const drain = (id:string,keepLast:boolean):void => {
      const c = byId.get(id)!, cursor = checking.get(id)!;
      const ready = c.turns.splice(0,Math.max(0,c.turns.length-(keepLast?1:0)));
      for (const t of ready) verify(valueEqual(cursor.source.turns[cursor.index++],t));
    };
    // Migration and restore verify every byte against the source. On normal
    // opens load only the index, reading actual text as a page is consumed.
    const pages=!expected&&this.raw.queryCommitted
      ?new RuntimeMessagePages((sql,args)=>{
        const result=this.raw.queryCommitted!(sql,args);
        if(!Array.isArray(result))throw Error('请使用异步消息分页');
        return result;
      },this.raw.backgroundReads?async(sql,args)=>this.raw.queryCommitted!(sql,args):undefined):undefined;
    let pending='',cursor:MessageRow|undefined;
    for (let offset = 0;; offset += MESSAGE_PAGE_SIZE) {
      const page:MessageRow[]=pages?await this.indexPage(cursor):await dao.searchRowsPage(MESSAGE_PAGE_SIZE,offset);
      cursor=page[page.length-1];
      if (expected && pending && pending!==page[0]?.conversationId) drain(pending,false);
      await this.readPage(dao,byId,page,pages);
      if (expected) {
        const ids = new Set(page.map(row=>row.conversationId));
        pending=page[page.length-1]?.conversationId || '';
        for (const id of ids) drain(id,pending===id);
      }
      if (page.length < MESSAGE_PAGE_SIZE) break;
    }
    if (expected) {
      for (const [id,cursor] of checking) {
        drain(id,false);
        verify(cursor.index===cursor.source.turns.length);
      }
      return expected;
    }
    if(this.raw.backgroundReads&&pages){
      // During migration or restore the index can still belong to an open
      // transaction. Prime its selected tail through that same connection.
      const needed:ChatTurn[]=[];
      for(const c of byId.values()){
        if(c.id===selectedId)needed.push(...c.turns.slice(-EtaMessageDefaults.PageSize));
        const live=c.turns.filter(t=>t.status==='running');
        for(const t of live){
          const old=t.rewriteTarget?c.turns.find(other=>other.id===t.rewriteTarget):undefined;
          if(old&&!needed.includes(old))needed.push(old);
          if(!needed.includes(t))needed.push(t);
        }
      }
      await prepareTurnBodies(needed,(sql,args)=>this.raw.query(sql,args));
    }
    return {version:1,selectedId,...rows,...(projects ? {projects} : {})};
  }

  private async indexPage(cursor?:MessageRow):Promise<MessageRow[]>{
    // No message content in an index cursor except the drawer's 100-character
    // preview. For an indirect request take it from chunk zero, not its marker.
    const rows=await this.raw.query(
      "SELECT id,conversationId,sortIndex,type,toolName,resultSummary,imagesJson,CASE WHEN type IN ('user','assistant','system_notice') THEN "+
      "CASE WHEN substr(content,1,?)=? THEN (SELECT substr(k.content,1,100) FROM agent_text_chunks k "+
      "WHERE k.ownerTable='conversation_messages' AND k.ownerId=m.id AND k.field='content' AND k.chunkIndex=0) "+
      "ELSE substr(content,1,100) END ELSE '' END AS content FROM conversation_messages m "+
      (cursor?"WHERE (conversationId,sortIndex)>(?,?) ":"")+
      "ORDER BY conversationId,sortIndex LIMIT ?",[REFERENCE_PREFIX.length,REFERENCE_PREFIX,
        ...(cursor?[cursor.conversationId,cursor.sortIndex]:[]),MESSAGE_PAGE_SIZE]);
    return rows.map(row=>{
      verify(typeof row.content==='string');
      return row as unknown as MessageRow;
    });
  }

  private async readPage(dao: MigrationDao, byId: Map<string,Conversation>, page: MessageRow[],pages?:RuntimeMessagePages): Promise<void> {
    const ids = page.filter(row => row.type === 'user').map(row => row.id);
    const metadata = new Map<string,string>();
    if (ids.length) {
      const rows = await this.sql.query('SELECT id,metadata FROM pang_turns WHERE id IN (' + ids.map(() => '?').join(',') + ')',ids);
      for (const row of rows) metadata.set(String(row.id),String(row.metadata));
      verify(metadata.size === ids.length);
    }
    for (const row of page) {
      const c = byId.get(row.conversationId);
      if (!c) throw Error('消息缺少所属会话');
      const text = (field:string,raw:string):Promise<string> => restoreText(dao,'conversation_messages',row.id,field,raw);
      if (row.type === 'user') {
        const turn: ChatTurn = JSON.parse(await text('turn',metadata.get(row.id)!));
        verify(row.id === JSON.stringify([c.id,turn.id,'user']));
        turn.request = pages?row.content:await text('content',row.content);
        const images = JSON.parse(await text('images',row.imagesJson));
        if (turn.attachments !== undefined || images.length) turn.attachments = images;
        if(pages)pages.add(turn,'request',c.id,row.sortIndex,row.id);
        c.turns.push(turn);
      } else {
        const turn = c.turns[c.turns.length-1];
        const key = JSON.parse(row.id);
        verify(!!turn && key[0] === c.id && key[1] === turn.id);
        if (row.resultSummary) row.resultSummary=await text('result',row.resultSummary);
        if(row.type==='assistant'||row.type==='thinking'){
          const field=row.type==='assistant'?'reply':'reasoning';
          if(pages)pages.add(turn,field,c.id,row.sortIndex,row.id,this.raw.backgroundReads?row.content:undefined);
          else turn[field]=await text('content',row.content);
        }
        else if (row.type === 'tool') {
          const step = turn.steps.find(step => 'step:' + step.id === key[2]);
          verify(!!step && step.tool === row.toolName && (step.detail || null) === row.resultSummary);
        }else if(row.type==='system_notice'&&row.content==='model_retry'){
          verify(row.resultSummary===null&&turn.retryRounds?.some(round=>'retry:'+round===key[2])===true);
        }else verify(row.type === 'system_notice' && (turn.notice || null) === row.resultSummary);
      }
    }
  }
}
