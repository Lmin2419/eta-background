import test from 'node:test';
import assert from 'node:assert/strict';
import { LocalReadAloud, LocalReadAloudEngine, LocalReadAloudPort, ReadAloudEvent, readAloudTarget,
  UnavailableReadAloudPort, MAX_READ_ALOUD_LENGTH } from '../../entry/src/main/ets/core/speech/localReadAloud';
import { agentMessage, userMessage, thinkingMessage } from '../../entry/src/main/ets/core/eta/model/conversation';

class Engine implements LocalReadAloudEngine {
  listens: ((id: string, event: ReadAloudEvent) => void) | undefined;
  plays: Array<{ text: string; requestId: string }> = [];
  stops = 0;
  releases = 0;
  failStop = false;
  failRelease = false;
  failPlay = false;
  play(text: string, requestId: string, cb: (id: string, event: ReadAloudEvent) => void): void {
    this.plays.push({ text, requestId }); this.listens = cb;
    if (this.failPlay) throw Error('synthetic-private-error');
  }
  stop(): void { this.stops++; if (this.failStop) throw Error('synthetic-private-stop'); }
  shutdown(): void { this.releases++; if (this.failRelease) throw Error('synthetic-private-release'); }
  emit(event: ReadAloudEvent, id?: string): void {
    this.listens?.(id || this.plays.at(-1)?.requestId || 'missing', event);
  }
}
class Port implements LocalReadAloudPort {
  creates = 0;
  engine = new Engine();
  available(): boolean { return true; }
  async createOffline(): Promise<LocalReadAloudEngine> { this.creates++; return this.engine; }
}
const target = { conversationId: 'private-chat', messageId: 'private-message', text: 'synthetic answer' };
const drain = async () => { for (let i = 0; i < 8; i++) await Promise.resolve(); };
function visible(player: LocalReadAloud): void { player.foregroundChanged(true); player.observe(target, true); }

test('only revealed bounded non-streaming assistant content; no user or reasoning target', () => {
  const answer = agentMessage('answer','synthetic');
  assert.deepEqual(readAloudTarget('chat', answer, true),
    { conversationId:'chat', messageId:'answer', text:'synthetic' });
  assert.equal(readAloudTarget('chat', answer, false), undefined);
  assert.equal(readAloudTarget('chat', {...answer,isStreaming:true}, true), undefined);
  assert.equal(readAloudTarget('chat', userMessage('user','synthetic prompt'), true), undefined);
  assert.equal(readAloudTarget('chat',thinkingMessage('why','synthetic thought'),true), undefined);
  assert.equal(readAloudTarget('chat', {...answer,content:' '.repeat(3)}, true), undefined);
  assert.equal(readAloudTarget('chat', {...answer,content:'x'.repeat(MAX_READ_ALOUD_LENGTH+1)}, true), undefined);
});

test('unavailable production placeholder never creates or retries an engine', async () => {
  const player = new LocalReadAloud(new UnavailableReadAloudPort());
  visible(player);
  assert.equal(player.status,'unavailable'); assert.equal(player.canStart,false);
  assert.equal(player.start(target),false);
  player.foregroundChanged(false); player.foregroundChanged(true);
  await drain(); assert.equal(player.status,'unavailable');
});

test('explicit same visible answer only, no double start or identity identifiers to port', async () => {
  const port = new Port(), player = new LocalReadAloud(port);
  player.observe(target,true);
  assert.equal(player.start(target),false);
  visible(player);
  assert.equal(port.creates,0);
  assert.equal(player.start({...target,messageId:'other'}),false);
  assert.equal(player.start(target),true);
  assert.equal(player.start(target),false);
  await drain();
  assert.equal(port.creates,1); assert.deepEqual(port.engine.plays,[{text:'synthetic answer',requestId:'PangRead1'}]);
  assert.equal(player.status,'preparing');
  port.engine.emit('started','stale');
  assert.equal(player.status,'preparing');
  port.engine.emit('started'); assert.equal(player.status,'playing');
  port.engine.emit('synthesis-complete');
  assert.equal(player.status,'playing'); assert.equal(port.engine.releases,0);
  port.engine.emit('playback-complete');
  assert.equal(player.status,'completed'); assert.equal(port.engine.releases,1);
  assert.equal(port.engine.stops,0); assert.equal(player.canStart,true);
  port.engine.emit('failed'); assert.equal(player.status,'completed');
});

test('background during deferred initialization shuts late engine without playback or automatic resume', async () => {
  const port = new Port(), player = new LocalReadAloud(port);
  let resolve!: (engine: LocalReadAloudEngine) => void;
  port.createOffline = () => new Promise(r => { port.creates++; resolve = r; });
  visible(player); player.start(target);
  player.foregroundChanged(false);
  assert.equal(player.status,'stopping');
  visible(player);
  assert.equal(player.start(target),false);
  resolve(port.engine); await drain();
  assert.equal(port.engine.plays.length,0);
  assert.equal(port.engine.releases,1); assert.equal(player.status,'stopped');
  assert.equal(port.creates,1);
});

test('switch, edit and navigation stop current playback and no old callbacks or auto restart', async () => {
  const port = new Port(), player = new LocalReadAloud(port);
  visible(player); player.start(target); await drain();
  port.engine.emit('started');
  player.observe({...target,text:'changed'},true);
  assert.equal(port.engine.stops,1); assert.equal(port.engine.releases,1);
  assert.equal(player.status,'stopped');
  port.engine.emit('playback-complete'); assert.equal(player.status,'stopped');
  player.observe({...target,conversationId:'other'},true);
  player.observe(undefined,false);
  assert.equal(port.creates,1); assert.equal(player.canStart,false);
});

test('explicit stop attempts shutdown even if stop fails and gates new playback on uncertain cleanup', async () => {
  const port = new Port(), player = new LocalReadAloud(port);
  visible(player); player.start(target); await drain();
  port.engine.failStop = true;
  player.stop();
  assert.equal(port.engine.stops,1); assert.equal(port.engine.releases,1);
  assert.equal(player.status,'cleanup-failed'); assert.equal(player.start(target),false);
});

test('create and play exceptions yield fixed status without publishing or retrying error data', async () => {
  const port = new Port(), player = new LocalReadAloud(port);
  port.createOffline = async () => { port.creates++; throw Error('synthetic-private-content'); };
  visible(player); player.start(target); await drain();
  assert.equal(player.status,'failed'); assert.equal(port.creates,1);
  player.observe(target,true); await drain();
  assert.equal(port.creates,1);

  const other = new Port(), another = new LocalReadAloud(other);
  other.engine.failPlay=true;
  visible(another); another.start(target); await drain();
  assert.equal(another.status,'failed'); assert.equal(other.engine.releases,1);
  assert.equal(other.engine.stops,1);
});

// Conservative completed literal reply subset: the Android SpeechTextTest omits
// code, link destinations, HTML and tables. Until comparable Markdown projection
// is available, omit those responses altogether, never read their hidden source.
test('no raw markdown, hidden destinations, markup or malformed Unicode enters a target', () => {
  const fixtures=['```\ncode\n```','    code','前文 [帮助](https://example.invalid) 后文',
    '<div>hidden</div>','&lt;hidden&gt;','www.example.invalid/help','| A | B |\n|---|---|',
    '![image](local.png)','~~hidden~~','标题\n===','\uD800','\uDC00','Bad\u202e'];
  for(const text of fixtures)assert.equal(readAloudTarget('chat',agentMessage('answer',text),true),undefined,text);
  assert.deepEqual(readAloudTarget('chat',agentMessage('answer','阅读中文 😀。'),true),
    {conversationId:'chat',messageId:'answer',text:'阅读中文 😀。'});
});

test('direct target observation and start cannot bypass the literal-answer restriction', async () => {
  const port=new Port(),player=new LocalReadAloud(port);player.foregroundChanged(true);
  const raw={...target,text:'[help](https://example.invalid)'};
  player.observe(raw,true);assert.equal(player.canStart,false);assert.equal(player.start(raw),false);
  await drain();assert.equal(port.creates,0);assert.equal(port.engine.plays.length,0);
  visible(player);assert.equal(player.start(target),true);await drain();player.observe(raw,true);
  assert.equal(player.status,'stopped');assert.equal(port.engine.stops,1);assert.equal(port.engine.releases,1);
  assert.equal(player.start(raw),false);assert.equal(port.creates,1);
});
