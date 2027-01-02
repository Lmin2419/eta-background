import { operationCancelled } from '../operationCancellation';
import { OversizedSummary } from '../eta/context/agentContextCompactor';
import { AgentModelFailure } from '../eta/protocol/agentModelFailure';
import { decodeReferences,encodeReferences,typedReferences,withinReferenceLimit,shiftedReferences } from '../pang/chat/referenceTokens53';
import { ReferenceIndex,loadReferences,validateReferences } from '../pang/chat/referenceCatalog53';
import { projectReader } from '../pang/chat/referenceProjectFiles53';
import { prepareReferenceTurn,ReferenceSubmission } from '../pang/chat/referenceTurn53';
import { VisibleTaskClock } from '../pang/tasks/visibleTaskClock';
import { GlobalMatches,GlobalRow,SearchReturn,emptyMatches,matchingCreations,searchCommands,resolveSearchCommand } from '../pang/shell/globalSearch';
import { CatalogResult,localArtifactCatalog } from '../eta/presentation/localArtifactCatalog';
import { schedulePreset } from '../pang/tasks/schedulePresets';
import type { SpeechBinding } from '../speech/boundSpeech';
import type { ProbeResult } from '../speech/systemSpeechProbe';
import { SpeechRefinement } from '../speech/speechRefinement';
import { auxiliaryModels,auxiliarySettings } from '../pang/chat/conversationTitle';
import { realtime } from '../speech/realtimeAsr';
import { SpeechRenderer, TtsConnection, validTts } from '../speech/providerTts';
import { detailedUsage } from '../usage';
import { ConversationChange, ConversationChangeResult, TrashIdentity, TrashRow, TRASH_RETENTION_MS } from '../pang/chat/conversationManagement';
import { ChatFindSession,ChatFindView } from '../pang/chat/chatFind';
import { LocalProjectDeletionTarget,LocalProjectOrderTarget,LocalProjectMoveDirection } from '../eta/presentation/localProjects';
import { ProjectDirectory, editProjectDirectory } from '../pang/library/projectDirectory';
import type { CardEncoding } from '../pang/library/characterCodec';
import { cloudReady, CloudAccount, CloudSpeechStore, SpeechEngine } from '../speech/cloudSpeech';
import { LauncherIntent } from '../pang/shell/chatWidget';
import { storyGreeting } from '../pang/library/story';
import { roleThumbnail } from '../role/rolePortrait';
import { AskSession49, AskState, AskEdit, AskInput, Asked } from '../pang/shell/askSession49';
import { assistantChoice49 } from '../pang/shell/assistantOverlay49';
import { answerQuestion, quotedText, shareQuestion } from '../pang/shell/askActivity49';
import { normalizeSharedContent,ShareRecord } from '../pang/shell/incomingShare';
import { voiceReply } from '../speech/voiceConversation';
import { VoicePreferencesRepository, VoicePreferences } from '../speech/voicePreferences';
import { readableAnswer } from '../speech/readableAnswer';
import { ChatSentenceReader } from '../speech/spokenSentences';
import { VoiceDevice, VoiceSession, VoiceState, VoiceTurn, canDictate, emptyVoice } from '../speech/voiceSession';
// Harmony adapter for app/src/main/kotlin/io/github/mangi/eta/ui/app/AgentAppState.kt @ 3b1794d.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import {McpUiStore,McpUiState,emptyMcpState} from '../eta/mcp/mcpUiStore';
import {McpServerRepository} from '../eta/mcp/mcpRepository';
import {McpTransport} from '../eta/mcp/mcpHttpClient';
import {AgentMemoryUiStore,MemoryUiState,emptyMemoryState} from '../eta/memory/agentMemoryStore';
import { prepareMemory } from '../eta/memory/memoryChat';
import {AgentMemoryRepository} from '../eta/memory/agentMemoryRepository';
import { LocalRole, PangLocalRoleRepository } from '../role/localRoleLibrary';
import { turnPerformance,TurnPerformance } from '../pang/chat/chatStats';
import { ChatCompactions,CompactionPhase,savedSummary } from '../pang/chat/contextCompaction';
import { ConversationTitles } from '../pang/chat/conversationTitle';
import { RuntimePreferences, RuntimePreferencesRepository, defaultRuntimePreferences } from '../eta/runtimePreferences';
// Ported interaction adapter from app/src/main/kotlin/io/github/mangi/eta/ui/app/AgentAppState.kt, AgentAppRoot.kt @ 3b1794d.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { CommunityCatalogRepository, CommunityCatalogStore, CommunityCatalogState, emptyCatalogState } from '../eta/communityCatalog';
import { AppearanceSettings, AppearanceSettingsRepository, defaultAppearance } from '../eta/appearanceSettings';
import { ConversationSummaryUi, ConversationDrawerGroup, PaneDateContext, groupForDrawer, conversationTimeLabel, conversationCaseFold, messageMatchesQuery } from '../eta/conversationDrawer';
import { ConversationMarkdownExporter, ExportLabels } from '../eta/conversationMarkdownExporter';
import { AgentMessageQueueReducer as Queue } from '../eta/agentMessageQueueReducer';
import { AgentConversationRevisionReducer as Revision } from '../eta/agentConversationRevisionReducer';
import { foundationChatMessages } from '../eta/foundationChatMessages';
import { EtaMessageDefaults } from '../eta/tokens';
import { chatToolSteps } from '../pang/chat/chatToolSteps';
import { failedNoticeRetryAllowed, failedNoticeRetryEligible, ordinaryFailedRetryHistory, ordinaryFailedRetryNoticeIds } from '../pang/chat/failedNoticeRetry';
import { AgentChatMessageUi, AgentChatUiState, TokenUsageUi, QueuedMessageUi, MessageEditUiState, noticeMessage, emptyChatState, queuedMessage, conversationMessage } from '../eta/model/conversation';
import { ConversationRepository, ConversationSummary, Conversation, ChatTurn, TurnStatus, statusLabel } from '../conversations';
import { ImportTextPreview } from '../import/conversationPreview';
import { BackupPort, BackupPlan } from '../pang/data/androidBackup';
import { DraftRepository } from '../drafts';
import { ProfileRepository, ModelProfile, modelCatalog } from '../profiles';
import { HttpTransport } from '../model';
import { foundationReasoningChoices, foundationReasoningConfig } from '../eta/foundationReasoningConfig';
import { ReasoningEffort, REASONING_EFFORTS } from '../eta/protocol/providerTypes';
import { FoundationChatRuntime } from './chatRuntime';
import { ProviderEditor, ProviderEditorState } from './providerEditor';
import { EtaShellNavigation, Screen, Sheet, PangLocalPanel } from '../eta/etaShellNavigation';
import { AppRoute, AppRouteName } from '../eta/routes';
import { PangAndroidRouteName, PangSettingsCategoryKey } from '../pang/base/routeContract';
import { PangLinePage } from '../pang/base/linePages';
import { ModelPreset, ModelPresetRepository, PresetTarget, availablePresetModel } from '../pang/model/modelPresets';
import { DocumentQuery } from '../pang/media/tableReader';
import { AttachmentKind,AttachmentPage,AttachmentShelf,prepareAttachments } from '../pang/media/chatAttachments';
import { attachmentExt,validAttachment,attachmentLabel,isChatImage,checkAttachmentKeys } from '../pang/media/attachmentKeys';
import { savedTaskLimit,savedTaskInstructionLength } from '../pang/tasks/savedTasks';
import { ChatTools } from './chatTools';
import { PresentedChatSelection, ChatMessageSelectionView, emptyChatMessageSelection } from '../pang/data/presentedChatSelection';
import type { DeleteSelectedResult } from '../pang/data/selectedMessageDeletion';
import type { LocalMessageSelectionContext } from '../pang/data/localMessageSelection';
import type { ExplicitLongImageSelection } from '../pang/data/selectedLongImageText';
import { AgentModelPickerUiState, AgentModelProviderGroupUi, AgentModelOptionUi, AgentContextUsageUi, ModelPickerSession, projectModelPicker, filterModelGroups, modelCount } from '../eta/modelPicker';
import { FinishedUnseen,UnseenLevel } from '../pang/chat/finishedUnseen';
import { chatFallback, ChatFeedback, historyPreview, revisionWasCompacted } from '../pang/chat/appState';
import { NetworkAvailability,requiresNetwork,waitingMarker,waitingHost } from '../pang/chat/network';
import { branchPoint,canRecheck } from '../pang/chat/replyActions';
import { foundationPickerProviders } from '../eta/foundationModelPicker';
import { DiagnosticArea, DiagnosticEnvironment, DiagnosticFact, DiagnosticLog, diagnosticReport, emptyEnvironment, environmentFacts, formatEvent } from '../diagnostics';

export interface ReferenceSelection { id:string; text:string; start:number; end:number }
export interface MessageRow {
  references?:string;
  waitingNetwork?:boolean;reviewFailures?:number;retryRounds?:number[];
  candidateCount?:number;selectedCandidate?:number;roleReply?:boolean;rewriteInterrupted?:boolean;
  savingsModelName?:string;savingsDefaultModelId?:string;
  recheck?:boolean;
  deletedUser?:boolean;deletedAssistant?:boolean;
  supplements?:import('../conversations').ChatSupplement[];
  attachments?:string[];
  id: string; request: string; reply: string; reasoning: string; reasoningSeconds?:number; model: string; status: string; notice: string;
  active: boolean; resultStatus?: TurnStatus; performance?:TurnPerformance;usage?: TokenUsageUi|null; elapsedMs?: number|null; decodeMs?:number; decodeTokens?:number;
}
/** Use only committed per-turn counters and wall-clock start/end where both are known.
 * An interrupted row's end time is the later recovery time, NOT the actual run end.
 */
function turnUsage(turn:ChatTurn):TokenUsageUi|null {
  const value=turn.usage;
  if(!value||!Number.isSafeInteger(value.input)||!Number.isSafeInteger(value.output)||value.input<0||value.output<0)return null;
  return {contextTokens:null,inputTokens:value.input,outputTokens:value.output,reasoningTokens:value.reasoningTokens??null,cachedTokens:value.cachedTokens??null};
}
function turnElapsedMs(turn:ChatTurn):number|null {
  if(turn.status==='running'||turn.status==='interrupted'||turn.endedAt===undefined)return null;
  const elapsed=turn.endedAt-turn.startedAt;
  return Number.isSafeInteger(elapsed)&&elapsed>=0?elapsed:null;
}
export interface ModelChoice { key: string; profileId: string; provider: string; model: string }
export interface PaneMutation {id:string;kind:'rename'|'delete';title:string;input:string;active:boolean;}
export interface MessageMutation { conversationId:string; messageId:string; turnId:string; laterTurns:number; kind:'delete'|'regenerate'; modelKey?:string }
type CompactionProblem='stopped'|'failed';
interface ManualCompaction {id:string;turnId:string;cancelled:boolean;interrupted?:boolean;problem?:CompactionProblem;reason?:string;size?:number;limit?:number}
export interface ChatView {
  historyLoadState?:'Idle'|'Loading'|'Failed';
  earlierTurns?:number;find?:ChatFindView;explicitBlank?:boolean;
  portrait?:string; characterName?:string; projectId?:string; projectName?:string;
  canCompact?:boolean;
  compaction?:CompactionPhase;
  compactionProblem?:CompactionProblem;compactionReason?:string;summarySize?:number;summaryLimit?:number;
  attachments?:string[];
  queuedMessages:QueuedMessageUi[]; messageEdit:MessageEditUiState|null; messageSelection:ChatMessageSelectionView;
  id: string; title: string; input: string; inputReferences?:string; inputVersion: number; rows: MessageRow[]; messages: AgentChatMessageUi[]; failedRetryNoticeIds:string[];
  model: string; provider: string; profileId: string; active: boolean; nextTurnPreset?:boolean; nextTurnModel?:boolean; queuedModel?:boolean; changedModel?:string; phase: string; error: string;
  followBottom: boolean; scroll: number;
}
export interface DiagnosticView { facts: DiagnosticFact[]; lines: string[]; total: number }
export interface ShellState {
  ask?:AskState;
  runningCount?:number; pendingDesktopCount?:number; greetingHour?:number;
  browserOpen?:boolean;
  browserToolsEnabled?:boolean;
  voice:VoiceState;
  mcp:McpUiState;
  memory:MemoryUiState;
  runtimePreferences:RuntimePreferences;
  catalog:CommunityCatalogState;selectedProviderId:string;language:string; appearance:AppearanceSettings; paneMutation:PaneMutation|null; paneGroups:ConversationDrawerGroup[]; mutation:MessageMutation|null; routes: AppRoute[]; ready: boolean; initialLoadFailed:boolean; busy: boolean; error: string; screen: Screen; drawer: boolean; sheet: Sheet; localPanel:PangLocalPanel|null; linePages:PangLinePage[];
  paneSelected?:string[];paneArchived?:boolean;
  conversations: ConversationSummary[]; search: string; providers: ModelProfile[]; providerSearch: string;
  chat: ChatView; editor: ProviderEditorState; choices: ModelChoice[]; modelQuery: string;
  picker: AgentModelPickerUiState; pickerGroups: AgentModelProviderGroupUi[]; pickerFilter: string | null; pickerPending: string | null; contextUsage: AgentContextUsageUi;
  appVersion: string; diagnostics: DiagnosticView;
}
export interface DesktopIntroStore {
  prepare?():Promise<void>;
  seen():boolean|undefined;
  markSeen():Promise<void>;
}

export interface FoundationDependencies {
  usageLedger?:import('../pang/model/usageLedger').UsageLedger;
  phone?:import('../pang/phone/phoneWork').PhoneWork;
  renderFactory?:import('../diagnostic/renderMetrics').RenderFactory;
  selectionLabels?:{user:string;app:string};
  copySelectionText?:(text:string)=>Promise<void>;
  shareSelectionText?:(text:string)=>Promise<void>;
  voice?:VoiceDevice;
  cloudSpeech?:CloudSpeechStore;
  projectDirectory?:ProjectDirectory;
  characterEncoding?:CardEncoding;
  pickCharacterFile?:()=>Promise<Uint8Array|string|undefined>;
  voicePreferences?:VoicePreferencesRepository;
  images?:import('../pang/media/imageGen').ImageStudio;
  reminders?:import('../pang/tasks/personalReminders').PersonalReminders;
  evidence?:import('../pang/tasks/taskEvidence').TaskEvidence;
  savedTasks?:import('../pang/tasks/savedTasks').SavedTasks;
  storageCleanup?:import('../pang/tasks/taskStorage').StorageCleanup;
  taskScreen?:import('../pang/tasks/taskScreen').TaskScreen;
  scheduled?:import('../pang/tasks/scheduledTasks').ScheduledTasks;
  desktop?:import('../pang/desktop/desktopClient').DesktopClient;
  desktopIntro?:DesktopIntroStore;
  localMcp?:import('../pang/tools/localMcp').LocalMcp;
  subagents?:import('../pang/tools/subagents').Subagents;
  userSkills?:import('../pang/tools/userSkills').UserSkills;
  activeSkills?:import('../pang/tools/activeSkills').ActiveSkills;
  workspace?:import('../pang/tools/workspaceFiles').WorkspaceFiles;
  appUpdates?:import('../pang/shell/appUpdate').AppUpdateSource;
  toolSettings?:import('../pang/tools/toolSettings').ToolSettingsStore;
  settingsAccess?:import('../pang/shell/permissionStatus').SettingsAccessPort;
  chatNotifications?:import('../notices/chatNotifications').ChatNotifications;
  network?:NetworkAvailability;
  chatText?:(name:string)=>string;
  attachments?:AttachmentShelf;
  chats: ConversationRepository; profiles: ProfileRepository; drafts: DraftRepository;
  load(): Promise<void>; transport(): HttpTransport; titleTransport?():HttpTransport; uuid(): string;
  /** Dedicated Previewer fixture only. Production uses the system-selected
   * document; the default FoundationPreview does not install this input. */
  testOnlyLocalImportInput?:(source:import('../import/conversationPreview').ConversationImportSource,stillCurrent:()=>boolean)=>Promise<string|null>;
  /** Optional so tests and the preview can run without a persistent log. */
  modelPresets?:ModelPresetRepository;
  claimStartupCrash?:()=>boolean;
  /** 这一轮聊天能用的工具；没有就是纯文字聊天。每轮开始时问一次。 */
  backup?:BackupPort;
  chatTools?:(conversationId:string)=>ChatTools|undefined|Promise<ChatTools|undefined>;
  mcp?:McpServerRepository;mcpTransport?:()=>McpTransport;
  approveMemory?:(id:string,label:string,args:Record<string,unknown>)=>Promise<boolean>;
  memory?:AgentMemoryRepository;localRoles?:PangLocalRoleRepository;runtimePreferences?:RuntimePreferencesRepository;communityCatalog?:CommunityCatalogRepository;language?:()=>string; setLanguage?:(language:string)=>void; appearance?:AppearanceSettingsRepository;
  paneDate?:()=>PaneDateContext; exportLabels?:()=>ExportLabels; exportName?:(title:string)=>string; shareMarkdown?:(fileName:string,markdown:string)=>Promise<void>; exportMarkdown?:(fileName:string,markdown:string)=>Promise<boolean>; noticeSearch?:(query:string)=>import('../eta/model/conversation').SystemNoticeCode[];
  elapsed?:()=>number; diagnostics?: DiagnosticLog; environment?: () => Promise<DiagnosticEnvironment>;
  /** Foreground lifecycle may let only an already-issued text request finish. */
  continueCurrentTextInBackground?: boolean;
}
export function emptyShellState(): ShellState {
  return {voice:emptyVoice(),mcp:emptyMcpState(),memory:emptyMemoryState(),runtimePreferences:defaultRuntimePreferences(),catalog:emptyCatalogState(),selectedProviderId:'',language:'default',appearance:defaultAppearance(),paneMutation:null,paneGroups:[], mutation:null,routes: [], ready: false, initialLoadFailed:false, busy: false, error: '', screen: 'chat', drawer: false, sheet: 'none', localPanel:null, linePages:[], conversations: [], search: '', providers: [], providerSearch: '', choices: [], modelQuery: '', picker: {providerGroups: [],selectedModel:null,isChanging:false},pickerGroups:[],pickerFilter:null,pickerPending:null,contextUsage:{contextTokens:null,contextWindow:null},appVersion: '', diagnostics: { facts: [], lines: [], total: 0 },
    chat: { queuedMessages:[],messageEdit:null,messageSelection:emptyChatMessageSelection(),id: '', title: '新对话', input: '', inputVersion: 0, rows: [], messages: [], failedRetryNoticeIds:[], model: '', provider: '', profileId: '', active: false, phase: '', error: '', followBottom: true, scroll: 0 },
    editor: { headersExpanded:false,modelQuery:'',selectionMode:false,modelSelection:[],draft: { id: '', name: '我的模型', baseUrl: '', apiKey: '', model: '', models: [], rememberKey: false, screenshots: false, allowInsecureHttp: false, streaming: true, protocol: 'chat_completions' }, busy: false, working: '', error: '', message: '', connection: '', catalog: [], selected: [], query: '', tab: 'config' } };
}

/** All user actions cross this boundary. ArkUI only renders snapshots and sends intents. */
export class FoundationController {
  readonly navigation = new EtaShellNavigation();
  readonly editor: ProviderEditor;
  readonly community:CommunityCatalogStore|undefined;
  readonly runtime: FoundationChatRuntime;
  readonly taskClock: VisibleTaskClock;
  readonly voice:VoiceSession;
  private chatReader?:ChatSentenceReader;
  readonly mcp:McpUiStore|undefined;
  private mcpRouteActive=false;
  readonly memory:AgentMemoryUiStore|undefined;
  private ready = false;
  private initialLoadStarted = false;
  private explicitLaunch=false;
  private pendingRecentMissing=false;
  private startupNoticeChecked=false;
  takeStartupNotice():'missing'|'crash'|''{
    if(!this.ready||this.busy)return '';
    if(this.pendingRecentMissing){this.pendingRecentMissing=false;return 'missing';}
    if(!this.startupNoticeChecked){
      this.startupNoticeChecked=true;
      if(this.ports.claimStartupCrash?.())return 'crash';
    }
    return '';
  }
  preserveStartupConversation():void{if(!this.ready)this.explicitLaunch=true;}
  private busy = false;
  private error = '';
  private search = '';
  private searchReturn?:SearchReturn;
  private searchRestore?:SearchReturn;
  private readingCreations?:Promise<void>;
  private creationSearch?:{revision:number;catalog:CatalogResult};
  private searchLanding?:{screen:'chat'|'gallery'|'settings';id:string;category?:PangSettingsCategoryKey};
  private libraryFocus?:{query:string;id:string};
  private providerSearch = '';
  private switchedModel?:{chat:string;key:string;run?:string};
  private desktopVisited=false;
  private pickerSession = new ModelPickerSession();
  private modelQuery = '';
  private inputVersion = 0;
  private missingReference?:ReferenceSelection;
  takeReferenceSelection(id:string,text:string):ReferenceSelection|undefined{
    const missing=this.missingReference;
    this.missingReference=undefined;
    return missing?.id===id&&missing.text===text?missing:undefined;
  }
  // The timeline pages by messages, the repository pages by turns. A long
  // answer plus tool events can take most of a page. Keep only the limit
  // here and collect IDs on @, never on each streamed token or scroll.
  private referenceLimit:number=EtaMessageDefaults.PageSize;
  referencePage(id:string,limit:number):void{
    if(id===this.renderedHistory.id)this.referenceLimit=limit;
  }
  referenceCatalog(id:string,active:()=>boolean):Promise<ReferenceIndex>{
    const edit=this.edits.get(id);
    const messages=Revision.visibleMessagesForEdit(this.messageCache.get(id)??[],
      edit?.preserveFollowingMessages?null:edit?.targetMessageId||null);
    const visible=new Set<string>();
    for(const message of messages.slice(-this.referenceLimit)){
      if(message.kind==='user'&&message.id.endsWith('-user'))visible.add(message.id.slice(0,-5));
    }
    return loadReferences(this.ports,id,this.pendingKeys(id),active,visible);
  }
  private recoveredQueue=new Set<string>();
  private takingSupplement=new Set<string>();
  private queueStates=new Map<string,QueuedMessageUi[]>();
  private queuedHandoffs=new Map<string,{cancelled:boolean;item:QueuedMessageUi}>();
  private editAttachments=new Map<string,string[]>();
  private edits=new Map<string,MessageEditUiState>();
  private mutation:MessageMutation|null=null;
  private paneMutation:PaneMutation|null=null;
  private paneSelection:string[]=[];
  private paneArchived=false;
  private isForeground=true;
  private readonly finishedUnseen=new FinishedUnseen();
  private messageCache = new Map<string,AgentChatMessageUi[]>();
  // Snapshotting on every token, scroll and draft change must not clone the
  // complete conversation each time. This copy never backs an edit or retry.
  private projectedChat?:{id:string;revision:number;value:Conversation|undefined;ordinary:boolean;read:()=>Conversation|undefined};
  private projectedSteps?:{revision:number;id:string;start:number;value:ReturnType<typeof chatToolSteps>};
  private currentChat(){
    const chats=this.ports.chats,id=chats.selectedId,revision=chats.contentRevision;
    const cached=this.projectedChat;
    if(cached&&cached.id===id&&cached.revision===revision)return cached;
    const read=cached?.id===id?cached.read:chats.createChatView(id);
    const value=read();
    this.projectedChat={id,revision,value,read,ordinary:ordinaryFailedRetryHistory(value,id)};
    return this.projectedChat;
  }
  findInChat?:ChatFindSession;
  openChatFind(id:string):void{
    if(!id||id!==this.ports.chats.selectedId||this.localSelection.active()||this.edits.has(id)||
      this.navigation.screen!=='chat'||this.navigation.sheet!=='none'||this.busy)return;
    if(this.awaitHistory(id,()=>this.openChatFind(id)))return;
    this.findInChat?.close();
    this.findInChat=new ChatFindSession(id,()=>this.ports.chats.get(id),count=>{
      if(this.renderedHistory.id===id&&count>this.renderedHistory.count)this.renderedHistory={id,count};
    },()=>this.changed());
    this.findInChat.invalidate(this.currentChat().revision);
    this.changed();
  }
  closeChatFind():void{
    this.findInChat?.close();this.findInChat=undefined;this.changed();
  }
  private renderedHistory={id:'',count:EtaMessageDefaults.PageSize};
  private historyRead?:Promise<void>;
  private historyLoadState:'Idle'|'Loading'|'Failed'='Idle';
  private awaitHistory(id:string,action:()=>void):boolean{
    const chats=this.ports.chats,revision=chats.contentRevision,input=this.inputVersion;
    const pending=chats.prepareHistory(id);
    if(!pending)return false;
    void pending.then(()=>{
      if(chats.selectedId===id&&chats.contentRevision===revision&&this.inputVersion===input&&
         this.navigation.screen==='chat'&&!this.navigation.drawer)action();
    }).catch(()=>{if(chats.selectedId===id)this.feedback.show('conversation_load_failed');});
    return true;
  }
  async pageHistory(id:string,earlier:boolean):Promise<void>{
    if(this.savingSelection||!id||id!==this.ports.chats.selectedId||id!==this.renderedHistory.id||
      this.runtime.active(id)||this.edits.has(id)||!earlier&&this.localSelection.active())return;
    const count=earlier?this.renderedHistory.count+EtaMessageDefaults.PageSize:EtaMessageDefaults.PageSize;
    if(count===this.renderedHistory.count)return;
    const chats=this.ports.chats,window=this.renderedHistory;
    if(earlier){
      if(this.historyRead)return;
      const pending=chats.prepareHistory(id,count);
      if(pending){
        const revision=chats.contentRevision;
        this.historyRead=pending;this.historyLoadState='Loading';this.changed();
        try{await pending;}catch(_){
          if(this.historyRead===pending&&chats.selectedId===id){
            this.historyRead=undefined;this.historyLoadState='Failed';this.changed();
          }
          return;
        }
        if(this.historyRead!==pending)return;
        this.historyRead=undefined;this.historyLoadState='Idle';
        if(window!==this.renderedHistory||chats.selectedId!==id||revision!==chats.contentRevision||
            this.savingSelection||this.edits.has(id)||this.runtime.active(id)){this.changed();return;}
      }
      this.localSelection.expectEarlier(id);
    }else{
      this.historyRead=undefined;
      this.projectedChat=undefined;
      if(!this.findInChat)chats.releaseEarlier(id);
    }
    this.historyLoadState='Idle';
    this.renderedHistory={id,count};
    this.changed();
  }
  private readonly localSelection=new PresentedChatSelection();
  private listeners = new Set<() => void>();
  private draftTimer: ReturnType<typeof setTimeout> | undefined;
  private environment: DiagnosticEnvironment = emptyEnvironment();
  private readonly compactions?:ChatCompactions;
  private manualCompaction?:ManualCompaction;
  private readonly titles?:ConversationTitles;
  constructor(readonly ports: FoundationDependencies) {
    this.taskClock=new VisibleTaskClock(ports.elapsed);
    this.voice=new VoiceSession(ports.voice,()=>this.changed(),new SpeechRefinement(async()=>{
      const choice=this.selection();
      if(!choice)return;
      const target=auxiliaryModels(ports.profiles.document.profiles).find(item=>item.profile.id===choice.profileId&&item.model===choice.model);
      if(!target)return;
      return auxiliarySettings(ports.profiles,ports.runtimePreferences?.snapshot()||defaultRuntimePreferences(),target,'off');
    },()=>ports.transport(),reason=>this.log('http','speech.refine',reason)));
    if(ports.runtimePreferences)this.compactions=new ChatCompactions(ports.chats,ports.profiles,ports.runtimePreferences,()=>ports.transport(),()=>ports.uuid(),()=>this.changed());
    if(ports.runtimePreferences&&ports.titleTransport)this.titles=new ConversationTitles(ports.chats,ports.profiles,ports.runtimePreferences,()=>ports.titleTransport!());
    ports.chats.useEtaEmptyConversationPolicy(id=>{
      const draft=ports.drafts.message(id);
      return !!draft.attachments?.some(validAttachment)||!!(draft.retained&&draft.text);
    });
    this.mcp=ports.mcp&&ports.mcpTransport?new McpUiStore(ports.mcp,ports.mcpTransport,()=>this.changed()):undefined;
    this.memory=ports.memory?new AgentMemoryUiStore(ports.memory,()=>this.changed(),(stage,detail)=>this.log('storage',stage,detail)):undefined;
    this.editor = new ProviderEditor(ports.profiles, ports.drafts, () => ports.transport(), () => this.changed());
    this.community=ports.communityCatalog?new CommunityCatalogStore(ports.communityCatalog,async draft=>(await ports.profiles.save(draft,'',false)).id,()=>this.changed()):undefined;
    this.runtime = new FoundationChatRuntime(ports.chats, ports.profiles, () => ports.transport(), () => ports.uuid(), () => this.changed(), ports.diagnostics,ports.elapsed, (id,stopped,saved)=>this.runSettled(id,stopped,saved),()=>({
      ...(ports.runtimePreferences?.snapshot()||defaultRuntimePreferences()),
      completionReview:ports.appearance?.snapshot().completionReviewEnabled??true
    }),(id)=>ports.chatTools?.(id),(id,run)=>this.takeSupplement(id,run),async id=>{
      if(!ports.localRoles||(ports.memory&&!await ports.memory.isEnabled()))return '';
      return (await ports.localRoles.notes()).memories.find(m=>m.characterId===id)?.memoryMd||'';
    },()=>[ports.activeSkills?.guidance(),ports.userSkills?.guidance()].filter(Boolean).join('\n\n'),ports.subagents,
    async (id,window,enabled,characterId)=>ports.memory&&ports.approveMemory?prepareMemory(ports.memory,window,enabled,characterId,ports.localRoles,
      async (label,args)=>await ports.approveMemory?.(id,label,args)===true,
      ()=>this.canConfirmTool(id)&&!this.navigation.linePages.size&&!this.navigation.localPanel&&this.navigation.sheet==='none'&&!this.localSelection.active(),
      name=>ports.toolSettings?.snapshot().disabled.includes(name)===true):undefined,ports.projectDirectory);
    this.runtime.phone=ports.phone;
    this.runtime.pendingSupplement=id=>{const head=this.queueStates.get(id)?.[0];return !!head?.immediateInterrupt&&!head.references&&!head.attachments?.length&&!this.recoveredQueue.has(head.id);};
    ports.phone?.subscribe(()=>this.changed());
    this.runtime.observeCompletions(item=>{
      if(this.finishedUnseen.record(item,this.shownConversation()))this.changed();
    });
    this.subscribe(()=>{
      this.finishedUnseen.acknowledge(this.shownConversation());
      this.finishedUnseen.reconcile(ports.chats.contentRevision,(id,turn)=>ports.chats.hasRun(id,turn));
    });
  }
  private shownConversation():string{
    return this.ready&&this.isForeground&&this.navigation.screen==='chat'&&!this.navigation.linePages.size?
      this.ports.chats.selectedId:'';
  }
  historyNotice(desktopUnread:boolean,desktopNeedsYou:boolean):UnseenLevel|undefined{
    return this.finishedUnseen.summary(this.ports.chats.selectedId,desktopUnread,desktopNeedsYou);
  }
  subscribe(listener: () => void): () => void { this.listeners.add(listener); return () => { this.listeners.delete(listener); }; }
  // Keep the real home and its SDK preview on the same 32ms display
  // cadence. Intermediate repository events still reach every subscriber.
  subscribeShell(paint:(state:ShellState)=>void):()=>void{
    let timer:ReturnType<typeof setTimeout>|undefined;
    const stop=this.subscribe(()=>{
      if(timer!==undefined)return;
      timer=setTimeout(()=>{
        timer=undefined;
        paint(this.shellProperties());
      },32);
    });
    return ()=>{
      stop();
      if(timer!==undefined)clearTimeout(timer);
      timer=undefined;
    };
  }
  private mcpPage():boolean {
    const name=this.navigation.linePages.snapshot()[this.navigation.linePages.size-1]?.name;
    return name==='McpServers'||name==='McpServerDetail';
  }
  changed(): void { const scope=this.speechScope();this.voice.sync(scope);this.syncChatReader(scope);const isMcp=this.mcpPage()||this.navigation.screen==='mcp'||this.navigation.screen==='mcpDetail';if(this.mcpRouteActive&&!isMcp){this.mcpRouteActive=false;this.mcp?.close();}this.mcpRouteActive=isMcp;for (const listener of this.listeners) listener(); }
  readonly feedback=new ChatFeedback();
  private label(name:string,fallback:string):string{
    try{return this.ports.chatText?.(name)||fallback;}catch(_){return fallback;}
  }
  private notifyFallback(id:string):void{
    const current=this.ports.chats.modelBinding(id);
    if(!current?.profileId||!current.preferredModel)return;
    const replacement=this.selection(id,current);
    if(replacement&&replacement.key!==current.profileId+':'+current.preferredModel){
      const owner=this.ports.profiles.document.profiles.find(p=>p.id===replacement.profileId);
      const label=owner?.metadata?.find(m=>m.id===replacement.model)?.name||replacement.model;
      this.feedback.show('conversation_model_unavailable',label);
    }
  }
  private selection(id=this.ports.chats.selectedId,conversation=this.ports.chats.modelBinding(id)): ModelChoice | undefined {
    const profileId = conversation?.profileId || this.ports.profiles.document.selectedId;
    const profile = this.ports.profiles.document.profiles.find(p => p.id === profileId);
    const model=conversation?.preferredModel||profile?.model;
    if(profile&&model&&profile.isEnabled!==false&&profile.metadata?.find(m=>m.id===model)?.enabled!==false&&
      modelCatalog(profile.models,profile.model).includes(model)){
      return {key:profile.id+':'+model,profileId:profile.id,provider:profile.name,model};
    }
    return chatFallback(this.ports.profiles.document);
  }
  private browserChat='';
  browserAvailable(id:string):boolean{
    const nav=this.navigation;
    return !!id&&this.browserChat===id&&this.canConfirmTool(id)&&!nav.linePages.size&&!nav.localPanel&&nav.sheet==='none'&&!this.localSelection.active();
  }
  toggleBrowser():void{
    this.browserChat=this.browserChat===this.ports.chats.selectedId?'':this.ports.chats.selectedId;
    this.changed();
  }
  // ArkUI recursively copies @Prop, including models of every provider
  // even when only a handful of rows are visible. Keep the complete catalog
  // in the store, where the lazy list already reads it. Selection, metadata,
  // queries and errors still participate in normal reactive updates.
  uiSnapshot(): ShellState {
    const view=this.snapshot();
    view.catalog.catalog=null;
    return view;
  }
  // The selected provider can itself have hundreds of rows. ArkUI copies
  // @Prop recursively on every checkbox change. Transfer only the identity
  // and header fields to the shell. The lazy data source owns the rows.
  shellProperties():ShellState{
    const view=this.uiSnapshot();
    const provider=view.catalog.selection;
    if(provider)view.catalog.selection={...provider,models:[]};
    return view;
  }
  snapshot(): ShellState {
    const current=this.currentChat(),selected=current.value,id=selected?.id||'';
    const draft = this.ports.drafts.message(id), activity = this.runtime.activity(id), choice = this.selection(id,selected);
    if(this.findInChat&&(this.findInChat.owner!==id||this.navigation.screen!=='chat'||this.navigation.drawer||
      this.navigation.sheet!=='none'||this.localSelection.active()||this.edits.has(id))){
      this.findInChat.close();this.findInChat=undefined;
    }
    this.findInChat?.invalidate(current.revision);
    if(this.renderedHistory.id!==id){
      this.historyRead=undefined;this.historyLoadState='Idle';
      this.referenceLimit=EtaMessageDefaults.PageSize;
      this.renderedHistory={id,count:EtaMessageDefaults.PageSize};
    }
    // Editing, retry, selection and export still validate the complete source.
    // Only project the timeline window that the list has actually requested.
    const earlierTurns=this.edits.has(id)?0:Math.max(0,(selected?.turns.length||0)-this.renderedHistory.count);
    const presented=selected&&earlierTurns?{...selected,turns:selected.turns.slice(earlierTurns)}:selected;
    const latestReply=presented?.turns.slice().reverse().find(t=>!t.deletedAssistant&&!t.rewriteTarget&&!!t.reply.trim());
    const rows: MessageRow[] = (presented?.turns || []).filter(turn=>!turn.rewriteTarget).map((turn: ChatTurn): MessageRow => ({
      ...(turn.reviewFailures?{reviewFailures:turn.reviewFailures}:{}),
      ...(turn.retryRounds?{retryRounds:turn.retryRounds}:{}),
      ...(turn.waitingNetwork?{waitingNetwork:true}:{}),
      ...(selected?.story?{roleReply:true,candidateCount:turn.replyCandidates?.candidates.length,selectedCandidate:turn.replyCandidates?.selected,
        rewriteInterrupted:turn.rewriteInterrupted}:{}),
      ...(turn.savingsModelName?{savingsModelName:turn.savingsModelName,savingsDefaultModelId:turn.savingsDefaultModelId}:{}),
      ...(turn===latestReply&&turn.steps.length&&canRecheck(presented,turn.id+'-assistant')?{recheck:true}:{}),
      id: turn.id, ...(turn.deletedUser?{deletedUser:true}:{}),...(turn.deletedAssistant?{deletedAssistant:true}:{}),request: turn.request, references:turn.references, supplements:turn.supplements?.map(s=>({...s})), attachments:turn.attachments?.filter(validAttachment), reply: activity?.id === turn.id && activity.reply ? activity.reply : turn.reply,
      reasoningSeconds:turn.reasoningSeconds,reasoning: activity?.id === turn.id && activity.reasoning ? activity.reasoning : turn.reasoning || '',
      resultStatus:turn.status, model: turn.modelLabel, status: activity?.id === turn.id && activity.active ? activity.phase : statusLabel(turn.status),
      notice: activity?.id === turn.id && activity.active && activity.error ? activity.error : turn.notice, active: turn.status === 'running',
      usage:turnUsage(turn),performance:turnPerformance(turn),elapsedMs:turnElapsedMs(turn),decodeMs:turn.metrics?.decodeMs??turn.usage?.decodeMs,decodeTokens:turn.metrics?.decodeTokens??turn.usage?.decodeTokens
    }));
    if (activity?.active && !activity.rewriteTarget && !rows.some(row => row.id === activity.id)) rows.push({ id: activity.id, request: activity.text, reply: activity.reply, reasoning: activity.reasoning, model: activity.model, status: activity.phase, notice: activity.error, active: activity.active });
    if(!this.projectedSteps||this.projectedSteps.revision!==current.revision||this.projectedSteps.id!==id||this.projectedSteps.start!==earlierTurns){
      this.projectedSteps={revision:current.revision,id,start:earlierTurns,value:chatToolSteps(presented,selected)};
    }
    let messages = foundationChatMessages(rows,this.messageCache.get(id),this.projectedSteps.value);
    const projected=activity?.rewriteTarget?[]:this.runtime.projection(id);if(projected.length){const byId=new Map(projected.map(m=>[m.id,m]));messages=messages.map(m=>{
      if(m.completion)return m;
      const live=byId.get(m.id);
      // A completed step can reach the journal before its matching UI event.
      if(m.kind==='tool'&&live?.kind==='tool'&&(m.status!==live.status||m.workspace))return m;
      // The live text projection does not carry the durable turn journal counters.
      return m.kind==='assistant'&&live?.kind==='assistant'?{...live,usage:m.usage||live.usage,performance:m.performance,elapsedMs:m.elapsedMs,decodeMs:m.decodeMs,decodeTokens:m.decodeTokens}:live||m;
    });}
    const references=new Map((presented?.turns||[]).filter(t=>t.sources?.length&&!t.deletedAssistant)
      .map(t=>[t.id+'-assistant',t.sources!]));
    if(references.size)messages=messages.map(message=>{
      const sources=references.get(message.id);
      return message.kind==='assistant'&&sources?{...message,sources}:message;
    });
    // Successes without local files and failed calls survive a restart in the
    // regular turn journal. Avoid a second copy of prompts or service errors.
    if(this.ports.images&&this.projectedSteps.value.size){
      messages=messages.map(message=>{
        if(message.kind!=='user'||!message.id.endsWith('-user'))return message;
        const generated=this.projectedSteps!.value.get(message.id.slice(0,-5))
          ?.filter(step=>step.toolName==='generate_image').map(step=>step.status);
        return generated?.length?{...message,generated}:message;
      });
    }
    if(activity?.active&&activity.retry)messages.push({...noticeMessage(activity.retry.noticeId||activity.retry.id,'ModelRetry'),retryWindowId:activity.retry.id,retryProgress:activity.retry.progress,retrySeconds:activity.retry.seconds});
    const messageEdit=this.edits.get(id)||null;
    this.messageCache.set(id,messages);
    for(const key of this.messageCache.keys()) if(key!==id)this.messageCache.delete(key);
    const visibleMessages=Revision.visibleMessagesForEdit(messages,messageEdit?.preserveFollowingMessages?null:messageEdit?.targetMessageId||null);
    const messageSelection=this.localSelection.view(this.messageSelectionContext(selected??null,visibleMessages,projected.length===0));
    const choices: ModelChoice[] = [];
    for (const p of this.ports.profiles.document.profiles.filter(p=>p.isEnabled!==false)) for (const model of modelCatalog(p.models, p.model)) {
      if ((p.name + ' ' + model).toLowerCase().includes(this.modelQuery.trim().toLowerCase())) choices.push({ key: p.id + ':' + model, profileId: p.id, provider: p.name, model });
    }
    const picker = projectModelPicker(foundationPickerProviders(this.ports.profiles.document.profiles),choice?.profileId??null,choice?.key??null);
    picker.isChanging=this.busy;
    const contextWindow=picker.selectedModel?.contextWindow??null;
    const latest=selected?.turns[selected.turns.length-1],source=latest?.contextUsageSource;
    const manual=this.manualCompaction?.id===id&&this.manualCompaction.turnId===latest?.id?this.manualCompaction:undefined;
    const automatic=activity&&activity.id===latest?.id?activity.compactionFailure:undefined;
    const issue=manual||automatic;
    // The ring is explicitly the previous response's measured input, not a token estimate
    // for the next request. No fallback to stale history or another provider/model window.
    const checkpoint=selected?.modelCheckpoint;
    const contextTokens=latest?.status==='completed'&&!activity?.active&&!messageEdit&&source&&source.profileId===choice?.profileId&&latest.modelLabel===choice?.model&&source.contextWindow===contextWindow&&checkpoint?.sourceTurnIds[checkpoint.sourceTurnIds.length-1]!==latest.id&&latest.usage&&Number.isSafeInteger(latest.usage.input)&&latest.usage.input>=0?latest.usage.input:null;
    const switchable=!!activity?.active&&latest?.status==='running'&&latest.id===activity.id&&
      !messageEdit&&!messageSelection.active&&!this.queueStates.get(id)?.length&&!this.queuedHandoffs.has(id);
    const switched=this.switchedModel?.chat===id&&this.switchedModel.key===choice?.key;
    const queuedModel=!!switched&&!!activity?.active&&this.switchedModel?.run===activity.id;
    const summaries=this.ready?this.searchedConversations().map(c=>{
      if(!this.runtime.active(c.id))return c;
      return {...c,preview:historyPreview(this.runtime.activity(c.id),c.preview,(name,fallback)=>this.label(name,fallback))};
    }):[];
    return {
      picker,pickerGroups:filterModelGroups(picker,this.modelQuery,this.pickerSession.provider),pickerFilter:this.pickerSession.provider,pickerPending:this.pickerSession.pendingId,
      contextUsage:{contextTokens,contextWindow},
      ask:this.ask.snapshot(),runningCount:this.runtime.activeCount(),browserOpen:this.browserAvailable(id),browserToolsEnabled:this.ports.toolSettings?.browserEnabled,voice:this.voiceView(),mcp:this.mcp?.snapshot()||emptyMcpState(),memory:this.memory?.snapshot()||emptyMemoryState(),runtimePreferences:this.ports.runtimePreferences?.snapshot()||defaultRuntimePreferences(),catalog:this.community?.snapshot()||emptyCatalogState(),selectedProviderId:this.ports.profiles.document.selectedId,language:this.ports.language?.()||'default',appearance:this.ports.appearance?.snapshot()||defaultAppearance(),paneMutation:this.paneMutation,paneGroups:this.paneGroups(summaries),mutation:this.mutation,routes: this.navigation.routes, ready: this.ready, initialLoadFailed:this.initialLoadStarted&&!this.ready&&!this.busy, busy: this.busy, error: this.error, screen: this.navigation.screen, drawer: this.navigation.drawer, sheet: this.navigation.sheet, localPanel:this.navigation.localPanel, linePages:this.navigation.linePages.snapshot(),
      paneSelected:this.paneSelection.slice(),paneArchived:this.paneArchived,conversations:summaries, search: this.search,
      providers: this.ports.profiles.document.profiles.filter(p => (p.name + ' ' + p.baseUrl).toLowerCase().includes(this.providerSearch.trim().toLowerCase())), providerSearch: this.providerSearch,
      chat: { earlierTurns,historyLoadState:this.historyLoadState,explicitBlank:id===this.explicitBlankId,find:this.findInChat?.snapshot(),projectId:selected?.projectId,
        projectName:selected?.projectId?this.ports.chats.projectFor(selected.projectId)?.name:undefined,portrait:selected?.story?roleThumbnail(this.ports.attachments,selected.story.characterId,selected.story.avatarKey):'',
        compactionReason:issue?.reason,summarySize:issue?.size,summaryLimit:issue?.limit,
        compactionProblem:manual?.problem??(automatic?'failed':undefined),
        characterName:selected?.story?.characterName,compaction:this.compactions?.phase(selected),canCompact:!!this.compactions?.canCompact(selected)&&!activity?.active&&!messageEdit&&!messageSelection.active&&!this.busy,
        attachments:this.pendingKeys(id),queuedMessages:this.queueStates.get(id)||[],messageEdit,messageSelection,id, title: selected?.title || '新对话', input: draft.text, inputReferences:draft.references, inputVersion: this.inputVersion, rows, messages:visibleMessages, failedRetryNoticeIds:current.ordinary?ordinaryFailedRetryNoticeIds(presented,id,rows,messages):[], model: choice?.model || '', provider: choice?.provider || '', profileId: choice?.profileId || '',
        active: Boolean(activity?.active),
        nextTurnModel:switchable,queuedModel,changedModel:switched&&!queuedModel?picker.selectedModel?.displayName:'',
        nextTurnPreset:!!this.ports.modelPresets?.hasSaved()&&switchable, phase: activity?.phase || '', error: activity?.error || '', followBottom: draft.followBottom !== false, scroll: draft.scroll },
      editor: this.editor.snapshot(), choices, modelQuery: this.modelQuery,
      appVersion: this.environment.appVersion+(this.environment.versionCode?' ('+this.environment.versionCode+')':''), diagnostics: this.diagnosticView()
    };
  }
  private messageSelectionContext(conversation:Conversation|null,messages:readonly AgentChatMessageUi[],durableProjection=false):LocalMessageSelectionContext {
    const id=this.ports.chats.selectedId;
    return {conversation,selectedConversationId:id,visibleMessages:messages,sourceRevision:durableProjection?this.ports.chats.contentRevision:undefined,ready:this.ready,busy:this.busy,
      active:this.runtime.active(id),editing:this.edits.has(id),mutationPending:!!(this.mutation||this.paneMutation),
      visible:this.isForeground&&this.navigation.screen==='chat'&&!this.navigation.drawer&&!this.navigation.localPanel&&this.navigation.linePages.size===0&&this.navigation.sheet==='none',
      actionsEnabled:!this.queuedHandoffs.has(id)&&(this.queueStates.get(id)?.length??0)===0};
  }
  private freshMessageSelectionContext():LocalMessageSelectionContext {
    const chat=this.snapshot().chat;
    return this.messageSelectionContext(this.ports.chats.get(chat.id)??null,chat.messages);
  }
  /** The mounted AgentChatBody owns the presented history page, not the full stored chat. */
  claimMessageSelectionPage():number{return this.localSelection.claim();}
  presentMessageSelectionPage(owner:number,conversationId:string,start:number,ids:readonly string[]):void{
    if(conversationId!==this.ports.chats.selectedId)return;
    if(this.localSelection.present(owner,conversationId,start,ids))this.changed();
  }
  releaseMessageSelectionPage(owner:number):void{if(this.localSelection.release(owner))this.changed();}
  startMessageSelection(pageToken:number,conversationId:string,firstId?:string):boolean{
    if(this.savingSelection||!this.localSelection.start(this.freshMessageSelectionContext(),pageToken,conversationId,firstId))return false;this.changed();return true;
  }
  toggleMessageSelection(pageToken:number,conversationId:string,session:number,id:string):boolean{
    if(this.savingSelection||!this.localSelection.toggle(this.freshMessageSelectionContext(),pageToken,conversationId,session,id))return false;this.changed();return true;
  }
  private savingSelection=false;
  canDeleteSelectedMessages(id:string):boolean{
    const current=this.currentChat(),c=current.value;
    if(!c||!id||id.startsWith('archive-')||id!==current.id||c.mode!=='chat'||c.story||!this.ready||this.busy||
      this.edits.has(id)||this.runtime.active(id)||this.mutation||this.paneMutation)return false;
    const phase=this.compactions?.phase(c);
    return phase!=='manual'&&phase!=='background';
  }
  async deleteSelectedMessages(view:ChatMessageSelectionView,revision:number):Promise<DeleteSelectedResult>{
    const id=view.conversationId;
    if(this.savingSelection||!this.canDeleteSelectedMessages(id)||this.ports.chats.contentRevision!==revision||
      !this.localSelection.exactSelection(this.freshMessageSelectionContext(),view))return 'Changed';
    this.savingSelection=true;
    try{
      const result=await this.ports.chats.deleteSelectedMessages(id,view.selectedIds,revision,()=>{
        const context=this.freshMessageSelectionContext();
        const phase=this.compactions?.phase(context.conversation??undefined);
        return phase!=='manual'&&phase!=='background'&&this.localSelection.exactSelection(context,view);
      });
      if(result==='Saved'){
        this.runtime.forget(id);
        this.messageCache.delete(id);
        this.localSelection.cancel(this.freshMessageSelectionContext(),id,view.session);
      }
      return result;
    }catch(_){return 'WriteFailed';}
    finally{this.savingSelection=false;this.changed();}
  }
  readSelectedMessageText(view:ChatMessageSelectionView,user:string,app:string):string|null{
    if(this.savingSelection)return null;
    const context=this.freshMessageSelectionContext();
    return this.localSelection.readText(context,view,user,context.conversation?.story?.characterName||app);
  }
  completeSelectedMessageText(view:ChatMessageSelectionView):void{
    if(!this.savingSelection&&this.localSelection.completeText(this.freshMessageSelectionContext(),view))this.changed();
  }
  openSelectedLongImage(pageToken:number,conversationId:string,session:number):boolean{
    if(this.savingSelection||!this.localSelection.openPreview(this.freshMessageSelectionContext(),pageToken,conversationId,session))return false;this.changed();return true;
  }
  readSelectedLongImage(conversationId:string,session:number):ExplicitLongImageSelection|null{
    return this.localSelection.readPreview(this.freshMessageSelectionContext(),conversationId,session);
  }
  readSelectedLongImageConversation(conversationId:string,session:number):Conversation|null{
    if(!this.readSelectedLongImage(conversationId,session))return null;
    return this.ports.chats.get(conversationId)??null;
  }
  cancelMessageSelection(conversationId:string,session:number):void{
    if(!this.savingSelection&&this.localSelection.cancel(this.freshMessageSelectionContext(),conversationId,session))this.changed();
  }
  closeSelectedLongImage(conversationId:string,session:number):void{
    if(this.localSelection.closePreview(this.freshMessageSelectionContext(),conversationId,session))this.changed();
  }
  private historySearch?:{query:string;revision:number;matches:Set<string>|null;pending:boolean};
  searchPending():boolean{return this.historySearch?.pending===true;}
  searchFailed():boolean{return this.historySearch?.matches===null;}
  restoredSearch():SearchReturn|undefined{return this.searchRestore;}
  creationFocus():{query:string;id:string}|undefined{return this.libraryFocus;}
  globalMatches(query:string):GlobalMatches{
    if(!query.trim()||this.navigation.localPanel?.kind!=='localSearch'||!this.ready)return emptyMatches();
    const matches=searchCommands(this.ports,query);
    const chats=this.ports.chats;
    try{
      if(this.creationSearch?.revision!==chats.contentRevision){
        if(this.readingCreations)return matches;
        const ready=chats.prepareSnapshot();
        if(ready){
          const revision=chats.contentRevision;
          this.readingCreations=ready;
          void ready.catch(()=>{
            if(revision===chats.contentRevision)this.creationSearch={revision,catalog:{entries:[],complete:false}};
          }).finally(()=>{
            this.readingCreations=undefined;
            if(this.navigation.localPanel?.kind==='localSearch')this.changed();
          });
          return matches;
        }
        this.creationSearch={revision:chats.contentRevision,catalog:localArtifactCatalog(chats.snapshot())};
      }
      matches.creations=matchingCreations(this.creationSearch.catalog,query);
      matches.failedCreations=!this.creationSearch.catalog.complete;
    }catch(_){
      this.log('storage','library search');
      matches.failedCreations=true;
    }
    return matches;
  }
  // A result opens local content or creates an unsent draft. Resolve identity
  // and revision again at click time. Never overwrite the previous draft.
  async openSearchResult(row:GlobalRow,origin:SearchReturn,skillText:(name:string)=>string):Promise<boolean>{
    if(!this.localPanelAllowed()||this.navigation.localPanel?.kind!=='localSearch'||this.search!==origin.query||!this.search.trim())return false;
    const chats=this.ports.chats;
    if(row.kind==='creation'){
      const found=this.globalMatches(origin.query).creations.some(it=>it.id===row.id&&it.revision===row.revision);
      if(!found)return false;
      this.libraryFocus={query:this.search.trim(),id:row.id};
      this.search='';this.searchReturn=origin;this.searchLanding={screen:'gallery',id:chats.selectedId};
      this.navigation.push('gallery');this.changed();return true;
    }
    const command=row.kind==='chat'?'':resolveSearchCommand(this.ports,row,origin.query,skillText);
    if(row.kind==='chat'?!this.searchedConversations().some(it=>it.id===row.id):!command)return false;
    return this.action(async()=>{
      if(row.kind==='chat'){
        await chats.select(row.id);
      }else{
        const choice=this.selection(),previous=chats.selectedId;
        const id=await chats.create(choice?.profileId||'','chat');
        try{
          if(choice)await chats.preferences(id,choice.profileId,'chat',choice.model);
          this.ports.drafts.setMessage(id,command);
          this.ports.drafts.showing(id);
          await this.ports.drafts.flush();
        }catch(_){
          this.ports.drafts.setMessage(id,'');
          this.ports.drafts.showing(previous);
          await chats.select(previous);
          this.log('storage','global search draft');
          throw Error('SEARCH_DRAFT_FAILED');
        }
      }
      this.search='';this.inputVersion++;this.searchReturn=origin;
      this.searchLanding={screen:'chat',id:chats.selectedId};
      this.navigation.push('chat');
    });
  }
  private clearSearchPath():void{
    this.libraryFocus=undefined;this.searchReturn=undefined;this.searchRestore=undefined;
    this.searchLanding=undefined;this.creationSearch=undefined;
  }
  private backToSearch():boolean{
    const landing=this.searchLanding,origin=this.searchReturn;
    if(!landing||!origin||this.navigation.drawer||this.navigation.sheet!=='none'||this.navigation.screen!==landing.screen)return false;
    if(this.ports.chats.selectedId!==landing.id){this.clearSearchPath();return false;}
    if(landing.screen==='settings'){
      const current=this.navigation.localPanel;
      if(current?.kind!=='settingsCategory'||current.category!==landing.category)return false;
      this.navigation.back();
      this.navigation.back();
    }else if(this.navigation.localPanel)return false;
    if(landing.screen==='gallery')this.navigation.back();
    if(!this.navigation.openLocalSearch())return false;
    this.clearSearchPath();this.searchRestore=origin;this.search=origin.query;this.changed();return true;
  }
  private searchedConversations():ConversationSummary[]{
    const query=this.search.trim(),folded=conversationCaseFold(query),notices=this.ports.noticeSearch?.(query)||[];
    const chats=this.ports.chats;
    if(!query){this.historySearch=undefined;return chats.list();}
    if(chats.canSearchStorage){
      const revision=chats.contentRevision;
      if(this.historySearch?.query!==query||this.historySearch.revision!==revision){
        const job={query,revision,pending:true,matches:new Set<string>() as Set<string>|null};
        this.historySearch=job;
        const check=()=>{if(this.historySearch!==job||chats.contentRevision!==revision)throw Error('搜索已更新');};
        void chats.searchMessages(query,notices,check).then(matches=>{
          check();job.pending=false;job.matches=matches;this.changed();
        }).catch(()=>{
          if(this.historySearch===job&&chats.contentRevision===revision){job.pending=false;job.matches=null;this.log('storage','conversation search');this.changed();}
        });
      }
      const found=this.historySearch.matches;
      if(found)return chats.list().filter(c=>conversationCaseFold(c.title).includes(folded)||found.has(c.id));
    }
    return chats.list().filter(c=>conversationCaseFold(c.title).includes(folded)||chats.historyReady(c.id)&&this.etaState(c.id,true).messages.some(m=>messageMatchesQuery(m,query,notices)));
  }
  private paneGroups(summaries:ConversationSummary[]):ConversationDrawerGroup[]{
    if(!this.ready||!this.ports.paneDate)return [];const context=this.ports.paneDate();
    const values:ConversationSummaryUi[]=summaries.map(c=>({id:c.id,projectId:c.projectId,title:c.title,preview:c.preview,updatedAtMillis:c.updatedAt,timeLabel:conversationTimeLabel(c.updatedAt,context),isActiveRun:this.runtime.active(c.id),runStatus:this.runtime.active(c.id)?this.runtime.activity(c.id)?.phase||null:null,isPinned:Boolean(c.pinned),isArchived:Boolean(c.archived)}));
    for(const value of values){
      const level=this.finishedUnseen.level(value.id);
      if(level)value.unseen=level;
    }
    return groupForDrawer(values,context);
  }
  async savePaneGroup(name:string,groupId:string|null,ids:readonly string[]):Promise<boolean>{
    if(!this.localPanelAllowed())return false;
    return this.action(async()=>{
      await this.ports.chats.savePaneGroup(name,groupId,ids,id=>this.runtime.active(id)||this.queuedHandoffs.has(id));
      if(groupId===null)this.paneSelection=[];
      this.inputVersion++;
    });
  }
  async removePaneGroup(target:LocalProjectDeletionTarget):Promise<boolean>{
    if(!this.localPanelAllowed()||this.navigation.localPanel?.kind!=='history')return false;
    return this.action(async()=>{
      await editProjectDirectory(this.ports.chats,this.ports.projectDirectory,target.id,'',
        ()=>this.ports.chats.deleteLocalProject(target,true));
      this.inputVersion++;
    });
  }
  async reorderPaneGroup(target:LocalProjectOrderTarget,direction:LocalProjectMoveDirection):Promise<boolean>{
    if(!this.localPanelAllowed()||this.navigation.localPanel?.kind!=='history')return false;
    return this.action(()=>this.ports.chats.reorderLocalProject(target,direction));
  }
  async togglePaneGroup(id:string):Promise<boolean>{
    return this.action(()=>this.ports.chats.toggleProjectCollapsed(id));
  }
  selectPaneRows(ids:readonly string[],archived:boolean):void{
    if(this.busy||!this.ready)return;
    const visible=new Set(this.searchedConversations().filter(c=>!!c.archived===archived).map(c=>c.id));
    this.paneSelection=Array.from(new Set(ids)).filter(id=>visible.has(id));
    this.paneArchived=archived;this.changed();
  }
  async changePaneRows(ids:readonly string[],kind:ConversationChange,projectId?:string|null,
                       expectedArchive?:number):Promise<ConversationChangeResult|undefined>{
    let result:ConversationChangeResult|undefined;
    const success=await this.action(async()=>{
      result=await this.ports.chats.changeList(ids,kind,id=>this.runtime.active(id)||this.queuedHandoffs.has(id),projectId,expectedArchive);
      if(!this.ports.chats.selectedId)await this.ports.chats.create(this.ports.profiles.document.selectedId,'chat');
      this.paneSelection=[];this.inputVersion++;
    });
    return success?result:undefined;
  }
  async deletePaneRows(ids:readonly string[]):Promise<boolean>{
    if(!ids.length||ids.length!==this.paneSelection.length||!this.paneSelection.every(id=>ids.includes(id)))return false;
    const targets=this.paneSelection.slice();
    return this.action(async()=>{
      const queues=new Map<string,QueuedMessageUi[]>(),attachments=new Map<string,Set<string>>();
      for(const id of targets){
        if(!this.ports.chats.get(id)||this.queuedHandoffs.has(id))throw Error('会话已变化，请重试');
        attachments.set(id,this.attachmentSet(id));
        const pending=this.queueStates.get(id);if(pending)queues.set(id,pending);
      }
      await this.ports.subagents?.ensureReadable();
      try{
        for(const id of targets){this.queueStates.delete(id);if(this.runtime.active(id))this.runtime.stop(id);}
        await Promise.all(targets.map(id=>this.runtime.idleConversation(id)));
        await this.ports.chats.trash(targets);
      }catch(error){queues.forEach((items,id)=>this.queueStates.set(id,items));throw error as Error;}
      this.paneSelection=[];
      for(const id of targets){
        this.edits.delete(id);this.runtime.forget(id);
        await this.ports.subagents?.forget(id);await this.forgetAttachments(id,attachments.get(id)!);
      }
      if(!this.ports.chats.selectedId)await this.ports.chats.create(this.ports.profiles.document.selectedId,'chat');
      this.inputVersion++;
    });
  }
  trashRows():TrashRow[]{return this.ports.chats.recentlyDeleted();}
  async restoreTrash(rows:readonly TrashIdentity[]):Promise<boolean>{
    return this.action(async()=>{await this.ports.chats.modifyTrash(rows,true);});
  }
  private async clearTrash(rows:readonly TrashIdentity[]):Promise<void>{
    const removed=await this.ports.chats.modifyTrash(rows,false);
    for(const row of removed)await this.discardUnused(row.id,row.keys);
  }
  async purgeTrash(rows:readonly TrashIdentity[]):Promise<boolean>{
    return this.action(async()=>this.clearTrash(rows));
  }
  async setConversationListFlag(id:string,flag:'pinned'|'archived',enabled:boolean):Promise<boolean>{
    return this.action(async()=>{await this.ports.chats.setListFlag(id,flag,enabled);});
  }
  requestPaneMutation(id:string,kind:'rename'|'delete'):void{if(this.busy)return;const c=this.ports.chats.get(id);if(!c)return;this.paneMutation={id,kind,title:c.title,input:c.title,active:this.runtime.active(id)};this.changed();}
  paneRenameInput(value:string,expectedId?:string):void{
    if(this.paneMutation?.kind!=='rename'||(expectedId!==undefined&&expectedId!==this.paneMutation.id))return;
    this.paneMutation={...this.paneMutation,input:value};
  }
  dismissPaneMutation():void{this.paneMutation=null;this.changed();}
  async confirmPaneMutation():Promise<void>{
    const target=this.paneMutation;if(!target)return;
    await this.action(async()=>{
      if(!this.ports.chats.get(target.id))throw new Error('会话不存在');
      if(target.kind==='rename')await this.ports.chats.rename(target.id,this.paneMutation?.input||'');
      else{
        await this.ports.subagents?.ensureReadable();
        const keys=this.attachmentSet(target.id);
        // Block the automatic handoff while stopping an active reply. A
        // failed durable delete must leave both the editor and queue intact.
        const pending=this.queueStates.get(target.id);
        this.queueStates.delete(target.id);
        try{
          if(this.runtime.active(target.id)){this.runtime.stop(target.id);await this.runtime.idleConversation(target.id);}
          await this.ports.chats.trash([target.id]);
        }catch(error){
          if(pending)this.queueStates.set(target.id,pending);
          throw error as Error;
        }
        this.edits.delete(target.id);
        this.paneMutation=null;
        this.runtime.forget(target.id);await this.ports.subagents?.forget(target.id);await this.forgetAttachments(target.id,keys);
        if(!this.ports.chats.selectedId)await this.ports.chats.create(this.ports.profiles.document.selectedId,'chat');this.inputVersion++;
      }
      this.paneMutation=null;
    });
  }
  canShareConversation():boolean{return !!(this.ports.shareMarkdown&&this.ports.exportLabels);}
  async shareConversation(id:string):Promise<boolean>{
    const port=this.ports.shareMarkdown,labels=this.ports.exportLabels;
    if(!port||!labels||!id||this.busy||id!==this.ports.chats.selectedId)return false;
    try{await this.persistBeforeExport(id);}catch(_){
      this.error=this.label('conversation_persistence_failed','无法保存对话，请重试');this.changed();return false;
    }
    const c=this.ports.chats.get(id);
    if(!c||id!==this.ports.chats.selectedId)return false;
    try{
      // Take a coherent snapshot before awaiting the chooser. UI dismissal is not delivery.
      const markdown=ConversationMarkdownExporter.export(c.title,this.etaState(id,true).messages,labels());
      const name=this.ports.exportName?.(c.title)||ConversationMarkdownExporter.defaultFileName(c.title,'conversation');
      await port(name,markdown);
      return true;
    }catch(_){return false;} // Never log receiver details, local paths or message content.
  }
  private async persistBeforeExport(id:string):Promise<void>{
    try{
      await this.runtime.checkpointConversation(id);
      await this.ports.chats.pendingWrites();
      const ready=this.ports.chats.prepareHistory(id);
      if(ready)await ready;
    }catch(_){
      this.log('storage','chat.export.persist','');
      throw Error(this.label('conversation_persistence_failed','无法保存对话，请重试'));
    }
  }
  canExportConversation():boolean{return Boolean(this.ports.exportMarkdown&&this.ports.exportLabels);}
  async exportConversation(id:string):Promise<'saved'|'cancelled'|'failed'|'unavailable'>{
    if(!this.canExportConversation())return 'unavailable';
    let saved=false;
    const ok=await this.action(async()=>{
      await this.persistBeforeExport(id);
      const c=this.ports.chats.get(id);if(!c)throw new Error('会话不存在');
      if(!this.ports.exportMarkdown||!this.ports.exportLabels)throw new Error('导出服务尚未初始化');
      // Snapshot before the picker; later selection or streaming cannot export a different conversation.
      const labels=this.ports.exportLabels(),markdown=ConversationMarkdownExporter.export(c.title,this.etaState(id,true).messages,labels);
      const name=this.ports.exportName?.(c.title)||ConversationMarkdownExporter.defaultFileName(c.title,'conversation');
      saved=await this.ports.exportMarkdown(name,markdown);
    });
    return !ok?'failed':saved?'saved':'cancelled';
  }
  private async action(work: () => Promise<void>): Promise<boolean> {
    if (this.busy) return false;
    this.busy = true; this.error = ''; this.changed();
    try { await work(); return true; }
    catch (e) { this.error = e instanceof Error ? e.message : '操作未完成'; this.log('ui', '操作未完成', this.error); return false; }
    finally {
      this.busy = false; this.changed();
      // 换了对话就记下来，重开时不会翻出用户已经放下的草稿。
      if (this.ready && this.ports.drafts.showing(this.ports.chats.selectedId)) void this.flush();
    }
  }
  private async blankStartupConversation():Promise<void>{
    if(this.ready||this.explicitLaunch||this.ports.runtimePreferences?.snapshot().startupConversationMode!=='new_conversation')return;
    const chats=this.ports.chats,drafts=this.ports.drafts,selected=chats.selectedId;
    const prior=chats.get(selected),draft=drafts.message(selected);
    if(prior&&!prior.archived&&!prior.story&&!prior.projectId&&!prior.turns.length&&!draft.text&&
      !draft.attachments?.length&&!drafts.queue(selected).length)return;
    // Empty conversations normally disappear on deselection. Retain an unsent draft first.
    if(!prior?.turns.length&&draft.text){
      drafts.rememberText(selected);
      await drafts.flush();
    }
    if(!this.explicitLaunch)await chats.create(this.ports.profiles.document.selectedId,'chat');
  }
  async initialize(): Promise<void> {
    await this.action(async () => {
      this.initialLoadStarted=true;
      const desktopHint=this.ports.desktopIntro?.prepare?.().catch(()=>this.log('storage','desktop.intro.prepare'));
      await this.ports.load();
      const expired=this.ports.chats.recentlyDeleted().filter(t=>Date.now()-t.deletedAt>=TRASH_RETENTION_MS);
      if(expired.length)await this.clearTrash(expired);
      await this.ports.voicePreferences?.load().catch(()=>{});
      await this.ports.modelPresets?.list().catch(()=>{});
      const saved=this.ports.chats.conversationIds();
      const unsent=this.ready?undefined:this.ports.drafts.unsent(saved),blank=!this.ready&&this.ports.drafts.leftBlank(saved);
      if (unsent||blank||!this.ports.chats.selectedId) {
        const opened=await this.ports.chats.create(this.ports.profiles.document.selectedId, 'chat');
        if(unsent)this.ports.drafts.carry(unsent.id,opened);
      }
      await this.blankStartupConversation();
      if(!this.ready)for(const chatId of this.ports.chats.conversationIds()){
        const restored=this.ports.drafts.queue(chatId).filter(item=>!this.ports.chats.hasRun(chatId,item.id));
        if(restored.length){
          this.queueStates.set(chatId,restored);
          restored.forEach(item=>this.recoveredQueue.add(item.id));
        }
        this.ports.drafts.setQueue(chatId,restored);
      }
      await this.ports.images?.load();
      await this.ports.savedTasks?.load();
      await this.ports.taskScreen?.load();
      this.ports.taskScreen?.foreground(this.isForeground);
      await desktopHint;
      await this.ports.scheduled?.load();
      this.ports.scheduled?.foreground(this.isForeground);
      this.ready = true; this.inputVersion++;
    });
    await this.refreshEnvironment();
  }
  navigate(screen: Screen): void {
    if (this.busy || this.editor.state.working === '保存' || this.editor.state.working === '删除') return;
    if (this.navigation.screen === 'provider') this.editor.close();
    this.pickerSession.cancel();
    if(this.navigation.screen==='memory')this.memory?.close();
    this.navigation.push(screen); this.error = ''; this.changed();
  }
  /** Explicit hub tab changes reset only the page stack, not the current chat or draft. */
  navigateHub(target: 'chat' | 'projects' | 'gallery' | 'tasks' | 'settings'): void {
    if (!this.ready || this.busy || this.editor.state.working === '保存' || this.editor.state.working === '删除') return;
    if (this.navigation.screen === target) return;
    this.clearSearchPath();
    if (this.navigation.screen === 'provider') this.editor.close();
    if (this.navigation.screen === 'memory') this.memory?.close();
    this.pickerSession.cancel();
    this.navigation.eta.home();
    this.navigation.push(target);
    this.error = '';
    this.changed();
  }
  drawer(value: boolean): void { if(!value)this.paneSelection=[];this.navigation.drawer = value; this.changed(); }
  private localPanelAllowed():boolean{return this.ready&&!this.busy&&!this.paneMutation&&!this.mutation&&this.editor.state.working!=='保存'&&this.editor.state.working!=='删除';}
  openLocalSearch():boolean{if(!this.localPanelAllowed()||!this.navigation.openLocalSearch())return false;this.clearSearchPath();this.search='';this.changed();return true;}
  openHistory():boolean{if(!this.localPanelAllowed()||!this.navigation.openHistory())return false;this.search='';this.changed();return true;}
  openArchive():boolean{if(!this.localPanelAllowed()||!this.navigation.openArchive())return false;this.search='';this.changed();return true;}
  openSettingsCategory(key:PangSettingsCategoryKey,origin?:SearchReturn):boolean{
    const search=this.navigation.localPanel?.kind==='localSearch';
    if(!this.localPanelAllowed()||!this.navigation.openSettingsCategory(key))return false;
    if(search){
      this.clearSearchPath();
      if(origin&&origin.query===this.search){
        this.searchReturn=origin;
        this.searchLanding={screen:'settings',id:this.ports.chats.selectedId,category:key};
      }
      this.search='';
    }
    this.changed();return true;
  }
  /** Explicit own-app workspace settings list intent, not the root/search API. */
  selectWorkspaceSettingsCategory(key:PangSettingsCategoryKey,available?:readonly PangSettingsCategoryKey[]):boolean{
    if(!this.localPanelAllowed()||!this.navigation.selectWorkspaceSettingsCategory(key,available))return false;
    this.changed();return true;
  }
  /** 打开自己那条线登记好的页面；没登记、正忙或开着面板时不动。 */
  private topModelPage():PangLinePage|undefined{
    const pages=this.navigation.linePages.snapshot();
    return pages[pages.length-1];
  }
  openLinePage(name:PangAndroidRouteName,argument:string=''):boolean{
    if(name==='ModelProviderNew'||name==='CommunityCatalog'){
      if(this.navigation.screen!=='providers'||this.navigation.linePages.size>0)return false;
      if(name==='CommunityCatalog'&&!this.community)return false;
    }
    if(name==='CommunityCatalogProvider'&&(this.topModelPage()?.name!=='CommunityCatalog'||!this.community?.providers().some(p=>p.id===argument)))return false;
    if(name.startsWith('ImageGen')&&!this.ports.images)return false;
    if(name==='Workspace'&&!this.ports.workspace)return false;
    if(name==='EvidenceStorage'&&!this.ports.storageCleanup)return false;
    if((name==='ActionSafety'||name==='ActionTimeline')&&!this.ports.phone)return false;
    if(name.startsWith('ScheduledTask')){
      const plan=this.ports.scheduled?.snapshot();
      const template=name==='ScheduledTaskEditor'&&(schedulePreset(argument)||argument.startsWith('turn:')&&!!this.taskPrompt(argument.slice(5)));
      // Recovery must be reachable, but no task may be edited from an unreadable store.
      const recovery=name==='ScheduledTasks'&&!argument&&!!plan?.readFailures;
      if(!plan||(!plan.loaded&&!recovery)||argument&&!template&&!plan.tasks.some(t=>t.id===argument))return false;
    }
    if((name==='McpServers'||name==='McpServerDetail')&&!this.mcp)return false;
    if(name==='McpServerDetail'&&!this.mcp?.snapshot().servers.some(s=>s.id===argument))return false;
    if(name.startsWith('Character')&&!this.ports.localRoles)return false;
    if((name==='ContextCompactionSettings'||name==='ConversationTitleSettings')&&!this.ports.runtimePreferences)return false;
    if(!this.localPanelAllowed()||this.navigation.sheet!=='none'||!this.navigation.linePages.open(name,argument))return false;
    if(name==='ModelProviderNew')void this.editor.open('',argument as import('../protocols').ModelProtocol);
    if(name==='CommunityCatalog'){this.editor.close();this.community?.beginVisit();void this.community?.openCatalog();}
    if(name==='CommunityCatalogProvider')this.community?.choose(argument);
    if(name==='McpServers'||name==='McpServerDetail')void this.mcp?.open(argument);
    this.error='';this.changed();return true;
  }
  // Explicit local Settings leaf navigation only. These do not invoke a picker,
  // copy, import, restore, role mutation or any remote/platform service.
  private localSettingsEntryAllowed(category:PangSettingsCategoryKey):boolean{
    const panel=this.navigation.localPanel;
    return this.localPanelAllowed()&&this.navigation.sheet==='none'&&this.navigation.screen==='settings'&&panel?.kind==='settingsCategory'&&panel.category===category;
  }
  openLocalImportFromSettings():boolean{
    if(!this.localSettingsEntryAllowed('About')||!this.ports.chats.selectedId)return false;
    this.navigate('localImport');return this.navigation.screen==='localImport';
  }
  openBackupInventoryFromSettings():boolean{
    if(!this.localSettingsEntryAllowed('About'))return false;
    this.navigate('backupInventory');return this.navigation.screen==='backupInventory';
  }
  openLocalDiagnosticsFromSettings():boolean{
    if(!this.localSettingsEntryAllowed('About'))return false;
    this.navigate('localDiagnostics');return this.navigation.screen==='localDiagnostics';
  }
  openLocalDiagnosticsLinePageFromSettings():boolean{
    if(!this.localSettingsEntryAllowed('About'))return false;
    return this.openLinePage('LocalDiagnostics');
  }
  openHarmonyEntryFromSettings(row:string):boolean{
    if(row==='background_diagnostics_title'){
      if(!this.localSettingsEntryAllowed('About'))return false;
      this.openDiagnostics();return this.navigation.screen==='diagnostics';
    }
    if(row!=='phone_ops_title'&&row!=='pang_probe_title'||!this.localSettingsEntryAllowed('PhoneTasks'))return false;
    const screen=row==='phone_ops_title'?'phoneOps':'probe';
    this.navigate(screen);return this.navigation.screen===screen;
  }
  openLocalRolesFromSettings():boolean{
    if(!this.localSettingsEntryAllowed('Tools')||!this.ports.localRoles)return false;
    this.navigate('localRoles');return this.navigation.screen==='localRoles';
  }
  back(): boolean {
    if(this.ask.close())return true;
    if(this.paneSelection.length){this.selectPaneRows([],false);return true;}
    if(this.findInChat){this.closeChatFind();return true;}
    if(this.savingSelection&&this.localSelection.active())return true;
    if(this.browserAvailable(this.ports.chats.selectedId)){this.toggleBrowser();return true;}
    if (this.busy || this.editor.state.working === '保存' || this.editor.state.working === '删除') return true;
    if(this.navigation.sheet==='none'&&this.navigation.linePages.size>0){
      if(this.navigation.linePages.snapshot()[this.navigation.linePages.size-1]?.name==='DesktopChat'){
        const client=this.ports.desktop,desktop=client?.snapshot();
        if(client&&(desktop?.imageRef||desktop?.image||desktop?.imagePending)){void client.image('');return true;}
      }
      if(this.topModelPage()?.name==='ModelProviderNew'){
        if(this.editor.state.selectionMode){this.editor.endModelSelection();return true;}
        this.editor.close();
      }
      if(this.mcpPage()&&this.mcp?.snapshot().modal){this.mcp.dismiss();return true;}
      const detail=this.navigation.linePages.snapshot()[this.navigation.linePages.size-1]?.name==='McpServerDetail';
      this.navigation.back();
      if(detail&&this.mcpPage())void this.mcp?.open();
      this.changed();return true;
    }
    // Back closes the existing local confirmation before it can pop its owning panel.
    if(this.navigation.localPanel&&this.paneMutation){this.dismissPaneMutation();return true;}
    if(this.navigation.localPanel&&this.mutation){this.dismissMessageMutation();return true;}
    if(this.localSelection.active()&&!this.mutation&&!this.paneMutation&&this.navigation.screen==='chat'&&!this.navigation.drawer&&!this.navigation.localPanel&&this.navigation.sheet==='none'){this.localSelection.back(this.freshMessageSelectionContext());this.changed();return true;}
    if(this.backToSearch())return true;
    const wasMcpDetail=this.navigation.screen==='mcpDetail';
    if((this.navigation.screen==='mcp'||wasMcpDetail)&&this.mcp?.snapshot().modal){this.mcp.dismiss();return true;}
    if (this.navigation.sheet === 'models') this.pickerSession.cancel();
    if(this.navigation.screen==='provider'&&this.navigation.sheet==='none'&&this.editor.state.selectionMode){this.editor.endModelSelection();return true;}
    if (this.navigation.sheet === 'catalog') this.editor.dismissCatalog();
    if (this.navigation.sheet === 'none' && this.navigation.screen === 'provider') this.editor.close();
    if(this.navigation.screen==='memory')this.memory?.close();
    const leaving=this.navigation.localPanel;
    if(leaving?.kind==='localSearch'&&this.navigation.sheet==='none')this.clearSearchPath();
    const hadSheet=this.navigation.sheet!=='none';const handled = this.navigation.back();if(handled&&!hadSheet&&leaving&&(leaving.kind==='localSearch'||leaving.kind==='history'||leaving.kind==='archive'))this.search='';if(wasMcpDetail&&this.navigation.routes[this.navigation.routes.length-1]?.name===AppRouteName.McpServers)void this.mcp?.open();this.changed(); return handled;
  }
  async setLanguage(language:string):Promise<void>{await this.action(async()=>{if(!this.ports.setLanguage)throw new Error('语言服务尚未初始化');this.ports.setLanguage(language);});}
  async updateRuntimePreferences(patch:Partial<RuntimePreferences>):Promise<void>{await this.action(async()=>{if(!this.ports.runtimePreferences)throw Error('运行偏好尚未初始化');await this.ports.runtimePreferences.update(patch);if(patch.titleEnabled===false)this.titles?.cancel();
    if(patch.autoCompactionEnabled===false||patch.backgroundCompaction===false||patch.compactionModel!==undefined)this.compactions?.cancel();});}
  async updateAppearance(patch:Partial<AppearanceSettings>):Promise<void>{await this.action(async()=>{if(!this.ports.appearance)throw new Error('外观服务尚未初始化');await this.ports.appearance.update(patch);});}
  openMcp(id=''):void{if(this.busy||!this.mcp)return;if(this.mcpPage()){this.openLinePage('McpServerDetail',id);return;}if(this.navigation.screen==='memory')this.memory?.close();this.navigation.mcp(id);this.changed();void this.mcp.open(id);}
  async deleteMcp():Promise<void>{if(await this.mcp?.delete())this.back();}
  openMemory():void{if(this.busy||!this.memory)return;const choice=this.selection(),profile=this.ports.profiles.document.profiles.find(p=>p.id===choice?.profileId),window=profile?.metadata?.find(m=>m.id===choice?.model)?.contextWindow??null;this.navigation.memory();this.changed();void this.memory.refresh(window);}
  openAppearance():void{if(this.busy)return;this.navigation.appearance();this.changed();}
  dismissError(): void { this.error = ''; this.changed(); }
  searchConversations(value: string): void { this.search = value; this.changed(); }
  // Ignore a late Search echo from a closed/replaced history pane, or an unchanged value.
  searchHistoryConversations(value: string): void {
    if(this.navigation.localPanel?.kind!=='history'||this.search===value)return;
    this.searchConversations(value);
  }
  searchProviders(value: string): void { this.providerSearch = value; this.changed(); }
  searchModels(value: string): void { this.modelQuery = value; this.changed(); }
  private pendingKeys(id:string):string[]{
    return this.editAttachments.get(id)??this.ports.drafts.message(id).attachments?.filter(validAttachment)??[];
  }
  private attachmentSet(id:string):Set<string>{
    const used=new Set<string>(this.ports.drafts.message(id).attachments||[]);
    for(const key of this.ports.chats.retainedAttachments(id))used.add(key);
    for(const item of this.queueStates.get(id)||[])for(const key of item.attachments||[])used.add(key);
    for(const turn of this.ports.chats.get(id)?.turns||[])for(const key of turn.attachments||[])used.add(key);
    return used;
  }
  private async discardUnused(id:string,keys:Iterable<string>):Promise<void>{
    const shelf=this.ports.attachments;
    if(!shelf)return;
    const used=this.attachmentSet(id);
    for(const key of keys)if(validAttachment(key)&&!used.has(key)){
      try{await shelf.remove(id,key);}catch(_){this.error='未能删除附件副本';this.changed();}
    }
  }
  private async forgetAttachments(id:string,keys:Set<string>):Promise<void>{
    this.editAttachments.delete(id);
    if(!this.ports.chats.get(id)){
      this.queueStates.delete(id);
      if(this.ports.drafts.forgetConversation(id))await this.ports.drafts.flush();
    }
    await this.discardUnused(id,keys);
  }
  attachmentThumbnail(key:string):string{
    const id=this.ports.chats.selectedId;
    return isChatImage(key)&&this.attachmentSet(id).has(key)?this.ports.attachments?.thumbnail(id,key)||'':'';
  }
  async attachmentBytes(key:string):Promise<number>{
    const id=this.ports.chats.selectedId,shelf=this.ports.attachments;
    if(!shelf?.bytes||!validAttachment(key)||!this.attachmentSet(id).has(key))return -1;
    const bytes=await shelf.bytes(id,key).catch(()=>-1);
    return this.ports.chats.selectedId===id&&this.attachmentSet(id).has(key)?bytes:-1;
  }
  async previewAttachment(key:string,offset=0,query?:DocumentQuery,active?:()=>boolean):Promise<AttachmentPage>{
    const id=this.ports.chats.selectedId,shelf=this.ports.attachments;
    if(!shelf||!validAttachment(key)||!this.attachmentSet(id).has(key))throw Error('附件不可用');
    // DocumentPreview.kt @ bc970716 uses 16,000 for the user's document
    // viewer. DocumentTools.kt maintains a separate read_file budget.
    const page=await shelf.read(id,key,offset,16000,attachmentExt(key)==='pdf'?-1:0,query,active);
    if(this.ports.chats.selectedId!==id||!this.attachmentSet(id).has(key))throw Error('附件已变更');
    return page;
  }
  private incoming:Promise<void>=Promise.resolve();
  private promptOnForeground='';
  private async launcherReady():Promise<boolean>{
    if(!this.ready&&!this.busy)await this.initialize();
    if(this.busy)await new Promise<void>(resolve=>{
      const off=this.subscribe(()=>{if(!this.busy){off();resolve();}});
    });
    return this.ready;
  }
  launchFromDesktop(action:LauncherIntent,id:string):Promise<boolean>{
    this.preserveStartupConversation();
    const operation=this.incoming.then(async()=>{
      if(!await this.launcherReady())return false;
      const chats=this.ports.chats,previous=chats.selectedId,prior=chats.get(previous);
      const target=id?chats.get(id):undefined;
      if(action==='recent'&&(!target||target.archived||!target.turns.length)){
        this.pendingRecentMissing=true;
        this.changed();
        return false;
      }
      if(action==='common_tasks'&&!this.ports.savedTasks)return false;
      if(action!=='recent'&&action!=='common_tasks'&&action!=='tasks'&&action!=='voice'&&action!=='new_chat')return false;
      this.voice.stop();this.promptOnForeground='';this.pickerSession.cancel();this.localSelection.clear();
      this.mutation=null;this.paneMutation=null;this.navigation.clearLocalPanel();this.search='';
      this.navigation.push('chat');
      if(!prior?.turns.length&&this.ports.drafts.message(previous).text){
        this.ports.drafts.rememberText(previous);
        await this.flush();
      }
      if(action==='common_tasks'){
        // A launcher Want can only navigate to the saved list. Ignore any supplied item id or instruction.
        return this.openLinePage('Tasks','saved');
      }else if(action==='recent'||action==='tasks'){
        if(action==='tasks'&&(!target||target.archived||!this.runtime.active(id)))this.navigateHub('tasks');
        else await this.selectConversation(id);
      }else if(action==='voice'&&!canDictate(this.voiceView())){
        this.navigateHub('settings');
        if(!this.openSettingsCategory('Assistant')||!this.openLinePage('SpeechSettings'))return false;
      }else{
        await this.newConversation();
        if(this.error)return false;
        if(action==='voice'){
          // A public Want may be sent by another app. Only the user's in-app tap authorizes audio capture.
          if(this.isForeground)this.voice.prompt(chats.selectedId,this.voiceView().preferences.engine);
          else this.promptOnForeground=chats.selectedId;
        }
      }
      return !this.error;
    });
    this.incoming=operation.then(()=>{},()=>{});
    return operation;
  }
  /** Receive grants in launch order. Native sharing never starts a model request. */
  readonly ask=new AskSession49({
    changed:()=>this.changed(),
    complete:request=>answerQuestion(request,this.ports.profiles,this.selection(),()=>this.ports.transport(),()=>this.ports.uuid(),this.ports.runtimePreferences?.snapshot()),
    open:(input,question,turns)=>this.openAsked(input,question,turns),
    replace:(edit,body)=>this.replaceAsked(edit,body)
  });
  openAssistant49():boolean{
    if(!this.ready||this.busy||this.ask.snapshot())return false;
    this.voice.stop();this.ask.present({assistant:true,selection:''});return true;
  }
  dictateAssistant(accept:(text:string)=>void):void{
    const current=this.ask.snapshot(),scope=this.ask.assistantScope(),view=this.voiceView();
    if(!scope||scope!==this.speechScope()||this.busy||current?.opening||current?.reply?.busy)return;
    if(this.ports.voicePreferences&&(!view.ready||!view.preferences.recognition))return;
    void this.voice.listen(scope,false,text=>{
      if(this.speechScope()===scope&&this.ask.assistantScope()===scope&&!this.ask.snapshot()?.reply?.busy)accept(text);
    },false,view.preferences.engine,undefined,view.preferences.refineTranscript);
  }
  async askShared(rows:ShareRecord[],self:string):Promise<void>{
    if(!await this.launcherReady())return;
    this.promptOnForeground='';
    this.ask.present(shareQuestion(rows,self));
  }
  askDraft(chat:string,start:number,end:number):boolean{
    if(!this.ready||this.busy||chat!==this.ports.chats.selectedId||this.edits.has(chat)||this.localSelection.active()||this.ask.snapshot())return false;
    const draft=this.ports.drafts.message(chat),original=draft.text;
    if(start===end){start=0;end=original.length;}
    if(!Number.isInteger(start)||!Number.isInteger(end)||start<0||end<=start||end>original.length)return false;
    const raw=original.slice(start,end),selection=quotedText(raw);
    if(!selection)return false;
    this.voice.stop();
    this.ask.present({selection,edit:selection===raw?{chat,original,references:draft.references,start,end}:undefined});
    return true;
  }
  private async replaceAsked(edit:AskEdit,body:string):Promise<boolean>{
    const drafts=this.ports.drafts,before=drafts.message(edit.chat);
    if(this.busy||this.edits.has(edit.chat)||this.ports.chats.selectedId!==edit.chat||
      before.text!==edit.original||before.references!==edit.references)return false;
    const next=edit.original.slice(0,edit.start)+body+edit.original.slice(edit.end);
    // A generated replacement is plain text. Keep only untouched tokens,
    // even when the replacement happens to repeat the old visible label.
    const original=decodeReferences(before.references,before.text);
    const references=encodeReferences([
      ...original.filter(t=>t.start+t.text.length<=edit.start),
      ...shiftedReferences(original.filter(t=>t.start>=edit.end),next.length-before.text.length)
    ]);
    try{
      drafts.setMessage(edit.chat,next,undefined,references||'');drafts.rememberText(edit.chat);
      await drafts.flush();this.inputVersion++;return true;
    }catch(_){
      drafts.rollbackText(before,next,references);
      return false;
    }
  }
  private async openAsked(input:AskInput,question:string,turns:Asked[]):Promise<boolean>{
    if(!turns.length){
      const rows:ShareRecord[]=(input.share?.files??[]).map(file=>({uri:file.uri,type:file.image?'general.image':'general.file'}));
      rows.push({text:[input.selection,question].filter(Boolean).join('\n\n')});
      return this.receiveShare(rows,input.self||'');
    }
    return this.action(async()=>{
      const previous=this.ports.chats.selectedId,doc=this.ports.profiles.document;
      const target=input.assistant?assistantChoice49(doc.profiles,doc.selectedId,this.ports.runtimePreferences?.snapshot()||defaultRuntimePreferences()).target:undefined;
      const choice=target?{profileId:target.profile.id,model:target.model}:this.selection();
      if(!this.ports.chats.get(previous)?.turns.length)this.ports.drafts.rememberText(previous);
      await this.ports.drafts.flush();
      await this.ports.chats.openAskedConversation(input.selection,turns,choice?.profileId||'',choice?.model||'');
      this.localSelection.clear();this.pickerSession.cancel();this.mutation=null;this.paneMutation=null;
      this.navigation.clearLocalPanel();this.search='';this.inputVersion++;this.navigation.push('chat');
    });
  }
  receiveShare(rows:ShareRecord[],selfBundle:string):Promise<boolean>{
    this.preserveStartupConversation();
    const operation=this.incoming.then(async()=>{
      if(!await this.launcherReady())return false;
      this.promptOnForeground='';
      return this.action(async()=>{
        const share=normalizeSharedContent(rows,selfBundle,this.ports.chats.textImportLimits.request);
        const chats=this.ports.chats,drafts=this.ports.drafts,shelf=this.ports.attachments;
        if(share.files.length&&!shelf?.receive)throw Error('分享附件不可用');
        this.voice.stop();this.localSelection.clear();
        const previous=chats.selectedId,chat=chats.get(previous),choice=this.selection();
        const reusable=chat&&!chat.archived&&!chat.story&&!chat.turns.length&&!this.runtime.active(previous)&&
          !this.edits.has(previous)&&!drafts.message(previous).text.trim()&&!this.pendingKeys(previous).length&&
          !this.queueStates.get(previous)?.length&&!this.queuedHandoffs.has(previous);
        const id=reusable?previous:this.ports.uuid();
        if(!reusable&&(chats.get(id)||drafts.editors().some(d=>d.id===id)))throw Error('会话标识无效');
        const prior=drafts.message(id);
        let keys:string[]=[],written=false;
        try{
          if(share.files.length)keys=await shelf!.receive!(id,share.files);
          if(keys.length!==share.files.length)throw Error('分享附件不完整');
          checkAttachmentKeys(keys);
          const current=drafts.message(id),before=prior.attachments||[],now=current.attachments||[];
          if(chats.selectedId!==previous||current.text!==prior.text||current.references!==prior.references||
             before.length!==now.length||before.some((key,index)=>key!==now[index]))throw Error('分享草稿已变更');
          if(!reusable&&!chat?.turns.length)drafts.rememberText(previous);
          written=true;
          drafts.setMessage(id,share.text);drafts.rememberText(id);drafts.setAttachments(id,keys);
          await drafts.flush();
          await chats.admitShare(previous,id,choice?.profileId||'',choice?.model||'');
        }catch(_){
          if(written){
            drafts.rollbackText(prior,share.text);
            const imported=new Set(keys);
            const kept=(drafts.message(id).attachments||[]).filter(key=>!imported.has(key));
            drafts.setAttachments(id,[...new Set([...(prior.attachments||[]),...kept])]);
            await drafts.flush().catch(()=>{});
          }
          for(const key of keys)await shelf?.remove(id,key).catch(()=>{});
          throw Error('分享内容未导入，请检查附件和存储空间');
        }
        this.pickerSession.cancel();this.mutation=null;this.paneMutation=null;
        this.navigation.clearLocalPanel();this.search='';this.inputVersion++;this.navigation.push('chat');
      });
    });
    this.incoming=operation.then(()=>{},()=>{});
    return operation;
  }
  async editGeneratedImage(imageId:string):Promise<boolean>{
    return this.action(async()=>{
      const {chats,attachments:shelf,images,drafts}=this.ports;
      const owner=chats.selectedId,entry=images?.chatImage(owner,imageId);
      const current=()=>!!entry&&owner===chats.selectedId&&this.navigation.screen==='chat'&&
        !this.edits.has(owner)&&!this.localSelection.active()&&images?.chatImage(owner,imageId)?.turn===entry.turn&&
        chats.get(owner)?.turns.some(t=>t.id===entry.turn&&!t.deletedUser);
      if(!shelf?.receive||!entry||!current())throw Error('当前无法添加附件');
      const keys=await shelf.receive(owner,[{uri:entry.uri,image:true}]);
      const previous=this.pendingKeys(owner);
      try{
        if(!current()||keys.length!==1||!isChatImage(keys[0]))throw Error('当前无法添加附件');
        const next=previous.concat(keys);checkAttachmentKeys(next);
        drafts.setAttachments(owner,next);
        try{await drafts.flush();}catch(e){drafts.setAttachments(owner,previous);throw e;}
      }catch(e){
        await this.discardUnused(owner,keys);throw e;
      }
    });
  }
  async pickAttachment(kind:AttachmentKind|'folder'|'path',request=''):Promise<boolean>{
    return this.action(async()=>{
      const id=this.ports.chats.selectedId,shelf=this.ports.attachments;
      if(!shelf||!id||this.edits.has(id)||this.localSelection.active())throw Error('当前无法添加附件');
      const selected=kind==='camera'||kind==='image'?undefined:this.ports.chats.get(id);
      const directory=selected?.projectId?this.ports.chats.projectFor(selected.projectId)?.directory:undefined;
      const keys=kind==='folder'||kind==='path'?await shelf.selectPath?.(id,kind==='folder'?null:request,directory):await shelf.select(id,kind,directory);
      if(!keys)throw Error('附件选择不可用');
      if(!keys.length)return;
      const old=this.pendingKeys(id);
      try{
        if(id!==this.ports.chats.selectedId||this.navigation.screen!=='chat')throw Error(shelf.notice?.('state_ui_conversation_switched_selected_path_not_added_5bf91e')||'会话已变更');
        const next=old.concat(keys);checkAttachmentKeys(next);
        this.ports.drafts.setAttachments(id,next);
        if(!this.ports.chats.get(id)?.turns.length)await this.ports.chats.select(id);
        await this.ports.drafts.flush();
      }catch(e){
        this.ports.drafts.setAttachments(id,old);
        await this.discardUnused(id,keys);
        throw e;
      }
    });
  }
  async removeAttachment(key:string):Promise<void>{
    await this.action(async()=>{
      const id=this.ports.chats.selectedId,old=this.pendingKeys(id);
      if(!old.includes(key))return;
      const next=old.filter(k=>k!==key);
      if(this.edits.has(id)){this.editAttachments.set(id,next);return;}
      this.ports.drafts.setAttachments(id,next);
      try{await this.ports.drafts.flush();}catch(e){this.ports.drafts.setAttachments(id,old);throw e;}
      await this.discardUnused(id,[key]);
    });
  }
  private watchChatReader(id:string,run:string):void{
    const preferences=this.ports.voicePreferences?.snapshot();
    if(!preferences?.chatAutoSpeak||id!==this.voiceOwner()||!this.canReadReply()||this.voice.snapshot().phase!=='idle')return;
    const label=(name:string,fallback:string):string=>{
      try{return this.ports.chatText?.(name)||fallback;}catch(_){return fallback;}
    };
    this.chatReader=new ChatSentenceReader(id,run,{
      code:label('voice_interruption_code','写好了一段代码。'),table:label('voice_interruption_table','给你列了张表。'),link:label('voice_interruption_link','附上了链接。')
    },(text:string,next:()=>void)=>{void this.voice.read(id,text,preferences.speed,{next},preferences.tts);});
  }
  private syncChatReader(scope:string):void{
    const reader=this.chatReader;
    if(!reader)return;
    const activity=this.runtime.activity(reader.owner);
    reader.observe(scope,this.voice.snapshot().phase,activity?.id||'',activity?.active?activity.reply:undefined);
    if(!reader.active&&this.chatReader===reader)this.chatReader=undefined;
  }
  private finishChatReader(id:string,stopped:boolean,saved:boolean):void{
    const reader=this.chatReader;
    if(!reader||reader.owner!==id)return;
    const turn=this.ports.chats.get(id)?.turns.find(t=>t.id===reader.run);
    if(stopped||!saved||turn?.status!=='completed'||id!==this.voiceOwner()||!this.canReadReply()||
      this.runtime.activity(id)?.id!==reader.run||!this.ports.voicePreferences?.snapshot().chatAutoSpeak){
      this.chatReader=undefined;
      if(reader.cancel())this.voice.stop();
      return;
    }
    reader.finish(turn.reply);
    if(!reader.active&&this.chatReader===reader)this.chatReader=undefined;
  }
  private voiceView():VoiceState {
    const state=this.voice.snapshot(),store=this.ports.voicePreferences;
    if(store){state.preferences=store.snapshot();state.ready=store.ready;}
    else state.preferences.synthesis=true;
    return state;
  }
  private speechScope():string {
    if(!this.isForeground||!this.ready)return '';
    const assistant=this.ask.assistantScope();
    if(assistant)return assistant;
    const page=this.navigation.linePages.snapshot()[this.navigation.linePages.size-1]?.name;
    if(page==='SpeechRecognition'||page==='SpeechSynthesis')return 'preview-'+page;
    return this.voiceOwner();
  }
  async saveVoiceSettings(patch:Partial<VoicePreferences>):Promise<void>{
    if(!this.ports.voicePreferences)throw Error('speech preferences');
    this.voice.stop();
    const next={...this.ports.voicePreferences.snapshot(),...patch};
    if((patch.engine!==undefined||patch.recognition===true)&&next.recognition&&next.engine!=='system'){
      if(!this.ports.cloudSpeech||!cloudReady(next.engine,await this.ports.cloudSpeech.effective(next.engine)))throw Error('speech credentials');
    }
    if((patch.tts!==undefined||patch.synthesis===true)&&next.synthesis&&next.tts&&next.tts!=='system'){
      const store=this.ports.cloudSpeech;
      if(!store)throw Error('speech credentials');
      if(next.tts==='bound')await store.boundSpeaker();
      else if(!validTts(next.tts,await store.effectiveTts(next.tts)))throw Error('speech credentials');
    }
    await this.ports.voicePreferences.save(patch);
    this.changed();
  }
  async probeRecognition(progress:()=>void):Promise<ProbeResult|undefined>{
    const scope=this.speechScope();
    if(scope==='preview-SpeechRecognition')return this.voice.probe(scope,progress);
    return undefined;
  }
  previewRecognition(result:(text:string)=>void,engine:SpeechEngine='system',preview?:CloudAccount,refine=false):void{
    const scope=this.speechScope();
    if(scope==='preview-SpeechRecognition')void this.voice.listen(scope,false,result,false,engine,preview,refine);
  }
  previewSpeech(text:string,speed:number,engine:SpeechRenderer='system',preview?:TtsConnection,binding?:SpeechBinding):void{
    const scope=this.speechScope();
    const validSpeed=engine==='openai'?speed>=0.25&&speed<=4:speed>=0.5&&speed<=2;
    if(scope==='preview-SpeechSynthesis'&&text.trim()&&text.length<=500&&validSpeed)void this.voice.read(scope,text,speed,undefined,engine,preview,binding);
  }
  canReadReply():boolean{
    const prefs=this.ports.voicePreferences;
    if(!prefs)return !!this.ports.voice?.available;
    const config=prefs.snapshot();
    return prefs.ready&&config.synthesis&&(config.tts&&config.tts!=='system'?!!this.ports.voice?.cloudAvailable:!!this.ports.voice?.available);
  }
  private voiceOwner():string {
    return this.ready&&this.isForeground&&this.navigation.screen==='chat'&&!this.navigation.drawer&&!this.navigation.localPanel&&
      !this.navigation.linePages.size&&this.navigation.sheet==='none'&&!this.localSelection.active()&&!this.mutation&&!this.paneMutation&&
      !this.edits.has(this.ports.chats.selectedId)?this.ports.chats.selectedId:'';
  }
  readReply(conversationId:string,messageId:string,rendered:string):void{
    if(!conversationId||conversationId!==this.voiceOwner()||this.busy||!this.canReadReply())return;
    const chat=this.snapshot().chat;
    const answer=chat.messages.find(m=>m.id===messageId);
    if(!answer||answer.kind!=='assistant'||answer.isStreaming||answer.content!==rendered)return;
    this.chatReader?.cancel();
    void this.voice.read(conversationId,readableAnswer(answer.content),this.voiceView().preferences.speed,undefined,this.voiceView().preferences.tts);
  }
  startVoiceConversation():void{
    const id=this.voiceOwner(),settings=this.ports.voicePreferences?.snapshot();
    if(!id||this.busy||!this.canReadReply()||!settings?.autoSpeak||!settings.continuous||settings.engine!=='system'&&!realtime(settings.engine)||!settings.recognition||
       this.runtime.active(id)||this.ports.drafts.message(id).text||this.pendingKeys(id).length||this.queueStates.get(id)?.length)return;
    const version=this.inputVersion;
    void this.voice.listen(id,false,text=>{
      if(id!==this.voiceOwner()||version!==this.inputVersion||this.busy||this.runtime.active(id)||
         this.ports.drafts.message(id).text||this.pendingKeys(id).length||this.queueStates.get(id)?.length)return;
      const reply=voiceReply(text);
      if(reply==='close')return;
      this.reuse(text);
      if(reply==='confirm')this.rememberDictation(id);
      else void this.sendVoice(true);
    },true,settings.engine,undefined,settings.refineTranscript);
  }
  private rememberDictation(id:string):void{
    this.ports.drafts.rememberText(id);
    if(!this.ports.chats.get(id)?.turns.length)void this.ports.chats.select(id).catch(()=>{this.error='草稿保存失败';this.changed();});
    void this.flush();
  }
  private async sendVoice(continuous:boolean):Promise<void>{
    const id=this.voiceOwner();
    if(!id||this.busy)return;
    if(this.runtime.active(id)||!this.canReadReply()||!this.ports.voicePreferences?.snapshot().autoSpeak){
      if(!continuous)await this.send();
      return;
    }
    const receipt=this.voice.awaitReply(id,continuous);
    await this.sendInput(false,receipt);
    if(!receipt.run&&this.voice.waiting()===receipt)this.voice.stop();
  }
  private completeVoiceReply(id:string,stopped:boolean,saved:boolean):void {
    const receipt=this.voice.waiting();
    if(!receipt||receipt.owner!==id)return;
    const turn=this.ports.chats.get(id)?.turns.find(t=>t.id===receipt.run);
    if(stopped||!saved||id!==this.voiceOwner()||turn?.status!=='completed'||this.queueStates.get(id)?.length||
        !this.canReadReply()||this.runtime.activity(id)?.id!==receipt.run){this.voice.stop();return;}
    const text=readableAnswer(turn.reply);
    if(!text){this.voice.stop();return;}
    const resume=receipt.continuous?()=>{if(this.voiceOwner()===id)this.startVoiceConversation();}:undefined;
    void this.voice.read(id,text,this.voiceView().preferences.speed,resume,this.voiceView().preferences.tts);
  }
  dictate(hold=false,start=-1,end=-1):void {
    const id=this.voiceOwner();
    if(!id||this.busy||this.ports.voicePreferences&&(!this.ports.voicePreferences.ready||!this.ports.voicePreferences.snapshot().recognition))return;
    const draft=this.ports.drafts.message(id).text,version=this.inputVersion,attachments=this.pendingKeys(id).join('|');
    if(start<0||end<start||end>draft.length)start=end=draft.length;
    void this.voice.listen(id,hold,text=>{
      if(id!==this.voiceOwner()||this.busy||version!==this.inputVersion||this.ports.drafts.message(id).text!==draft||this.pendingKeys(id).join('|')!==attachments)return;
      const next=draft.slice(0,start)+text+draft.slice(end);
      this.reuse(next);
      if(hold)void this.sendVoice(false);
      else this.rememberDictation(id);
    },false,this.voiceView().preferences.engine,undefined,this.voiceView().preferences.refineTranscript);
  }
  draft(text: string,references?:string): void {
    if (this.restoring||!this.ready||this.localSelection.active()) return;
    this.voice.stop();
    this.ports.drafts.setMessage(this.ports.chats.selectedId, text,undefined,references);
    clearTimeout(this.draftTimer); this.draftTimer = setTimeout(() => { void this.flush(); }, 500);
    // Typing stays local to the composer. Streaming and the message list are not rebuilt per keystroke.
  }
  viewport(id: string, scroll: number, followBottom: boolean): void { if (id&&!this.restoring) this.ports.drafts.setViewport(id, scroll, followBottom); }
  private restoring=false;
  // AgentAppState.withStoredConversations @ bc970716. On HarmonyOS the
  // authoritative runtime and child sessions are owned by this process.
  private checkStoredRuns():void{
    let active:boolean;
    try{
      active=this.runtime.active()||this.queuedHandoffs.size>0||this.ports.chats.hasRunningTurn()||
        this.ports.subagents?.hasActiveRuns()===true;
    }catch(_){this.log('storage','backup.runtime','Runtime query failed');throw Error('BACKUP_RUNTIME');}
    if(active)throw Error('BACKUP_ACTIVE');
  }
  private async prepareStoredWrite():Promise<void>{
    this.checkStoredRuns();
    try{await this.ports.drafts.flush();}
    catch(_){this.log('storage','backup.flush','Persistence failed');throw Error('BACKUP_PERSISTENCE');}
    this.checkStoredRuns();
  }
  private beginStoredWrite():void{
    const stack=this.navigation.linePages.snapshot();
    if(!this.ready||stack[stack.length-1]?.name!=='DataBackup')throw Error('BACKUP_BUSY');
    this.checkStoredRuns();
    if(this.busy||this.restoring)throw Error('BACKUP_PERSISTENCE');
    this.busy=true;this.restoring=true;clearTimeout(this.draftTimer);this.changed();
  }
  private endStoredWrite():void{
    this.restoring=false;this.busy=false;this.changed();
  }
  async appendExternalChats(preview:ImportTextPreview,progress:(done:number)=>void):Promise<number>{
    this.beginStoredWrite();
    try{
      return await this.ports.chats.appendImportedText(preview,true,progress,()=>this.prepareStoredWrite());
    }finally{this.endStoredWrite();}
  }
  async applyAndroidBackup(plan:BackupPlan):Promise<void>{
    const port=this.ports.backup;
    if(!port)throw Error('BACKUP_BUSY');
    this.beginStoredWrite();
    try{
      await this.ports.chats.withStoredConversations(async()=>{
        await this.prepareStoredWrite();
        await port.apply(plan);
        this.finishedUnseen.afterRestore();
        this.ports.subagents?.acceptRestore(plan.subagents);
        for(const id of this.ports.chats.conversationIds())this.runtime.forget(id);
        this.edits.clear();this.editAttachments.clear();this.recoveredQueue.clear();this.queueStates.clear();this.messageCache.clear();this.localSelection.clear();
        this.ports.drafts.acceptCleared();
        this.ports.profiles.clearSessionKeys();this.ports.profiles.document=plan.profiles;
        this.inputVersion++;this.search='';this.modelQuery='';this.providerSearch='';
        this.ports.chats.acceptDocument(plan.chats);
      });
    }finally{this.endStoredWrite();}
  }
  async flush(): Promise<void> {
    if(this.restoring)return;
    clearTimeout(this.draftTimer);
    if (!this.isForeground) try { await this.runtime.checkpointActive(); }
    catch (_) { this.log('storage', '后台回复保存未完成'); }
    this.ports.drafts.showing(this.ports.chats.selectedId);
    try { await this.ports.drafts.flush(); } catch (e) { this.error = '草稿保存失败：' + (e as Error).message; this.log('storage', '草稿保存失败', (e as Error).message); this.changed(); }
  }
  async selectConversation(id: string): Promise<void> {
    await this.action(async () => {
      await this.ports.chats.select(id);
      this.notifyFallback(id);
      // Selection, draft and model are projected from this committed identity, never a delayed page field.
      if(this.navigation.localPanel)this.search='';this.inputVersion++; this.navigation.push('chat');
    });
  }
  async notificationConversation(id: string): Promise<boolean> {
    if (!this.ready || this.busy || !this.ports.chats.get(id)) return false;
    let navigated = false;
    await this.action(async () => {
      navigated = await this.navigation.eta.notificationConversation(id, async (target) => {
        if (!this.ports.chats.get(target)) return false;
        await this.ports.chats.select(target);this.notifyFallback(target); this.inputVersion++; return true;
      });
      if (navigated) { if(this.navigation.localPanel)this.search='';this.navigation.clearLocalPanel(); this.navigation.sheet = 'none'; this.editor.close(); }
    });
    return navigated;
  }
  restoreNavigation(encoded: string): void { this.preserveStartupConversation();this.navigation.restore(encoded); this.changed(); }
  async startCharacterChat(role:LocalRole,usePersona:boolean,greetingIndex=0,defaultUserName=''):Promise<boolean>{
    const roles=this.ports.localRoles,pages=this.navigation.linePages.snapshot();
    if(!this.localPanelAllowed()||!roles||!pages.length||!pages[pages.length-1].name.startsWith('Character'))return false;
    return this.action(async()=>{
      const choice=this.selection();
      const story=await roles.story(role,usePersona,defaultUserName).catch(()=>{
        this.log('storage','chat.character.prepare','');
        throw Error(this.label('ui_misc_character_prepare_failed','无法读取或保存角色设定，请重试。'));
      });
      try{await this.ports.chats.create(choice?.profileId||'','chat',story,choice?.model||'',storyGreeting(story,greetingIndex));}
      catch(_){
        this.log('storage','chat.character.save','');
        throw Error(this.label('ui_misc_character_save_failed','无法保存角色会话设定'));
      }
      this.navigation.clearLocalPanel();this.search='';this.inputVersion++;this.navigation.push('chat');
    });
  }
  private explicitBlankId='';
  async newConversation(): Promise<void> {
    await this.action(async () => {
      const choice = this.selection();
      const existing=this.ports.chats.get(this.ports.chats.selectedId);
      if(existing?.turns.length===0&&!existing.story&&!existing.projectId&&!this.ports.drafts.message(existing.id).text&&!this.pendingKeys(existing.id).length){this.explicitBlankId=existing.id;if(this.navigation.localPanel)this.search='';this.navigation.push('chat');this.changed();return;}
      const conversation = await this.ports.chats.create(choice?.profileId || '', 'chat');
      this.explicitBlankId=conversation;
      if (choice) await this.ports.chats.preferences(conversation, choice.profileId, 'chat', choice.model);
      if(this.navigation.localPanel)this.search='';this.inputVersion++; this.navigation.push('chat');
    });
  }
  private requestedPaneProject='';
  editPaneGroup(id:string):void{
    if(!this.localPanelAllowed()||this.navigation.localPanel?.kind!=='history'||!this.ports.chats.projectFor(id))return;
    this.requestedPaneProject=id;this.navigate('projects');
    if(this.navigation.screen!=='projects')this.requestedPaneProject='';
  }
  async startPaneGroupChat(id:string):Promise<boolean>{
    if(!this.localPanelAllowed()||this.navigation.localPanel?.kind!=='history'||!this.ports.chats.projectFor(id))return false;
    return this.createGroupChat(id);
  }
  private requestedProject='';
  editChatProject(id:string):void{
    if(this.navigation.screen!=='chat'||!id||this.ports.chats.get(this.ports.chats.selectedId)?.projectId!==id||
        !this.ports.chats.projectFor(id)||!this.localPanelAllowed())return;
    this.requestedProject=id;this.navigate('projects');
    if(this.navigation.screen==='chat')this.requestedProject='';
  }
  takeProjectEditor():string{
    const fromHistory=this.requestedPaneProject;this.requestedPaneProject='';
    const id=this.requestedProject;this.requestedProject='';
    if(fromHistory&&this.navigation.screen==='projects'&&this.ports.chats.projectFor(fromHistory))return fromHistory;
    return this.navigation.screen==='projects'&&this.ports.chats.get(this.ports.chats.selectedId)?.projectId===id?id:'';
  }
  /** User tapped the compose icon on one local project. Only create a blank local draft; never send. */
  async newConversationInLocalProject(projectId:string):Promise<boolean>{
    if(!this.localPanelAllowed()||this.navigation.screen!=='projects'||this.navigation.localPanel||this.navigation.sheet!=='none'||this.navigation.linePages.size)return false;
    if(!this.ports.chats.projectFor(projectId))return false;
    return this.createGroupChat(projectId);
  }
  private async createGroupChat(projectId:string):Promise<boolean>{
    let selected='';
    const ok=await this.action(async()=>{
      const choice=this.selection(),existing=this.ports.chats.get(this.ports.chats.selectedId);
      const draft=existing?this.ports.drafts.message(existing.id):null;
      if(existing?.projectId===projectId&&existing.mode==='chat'&&!existing.archived&&existing.turns.length===0&&draft&&!draft.text&&!draft.attachments?.length)selected=existing.id;
      else selected=await this.ports.chats.createInLocalProject(projectId,choice?.profileId||'',choice?.model||'');
      this.inputVersion++;this.navigation.push('chat');
    });
    return ok&&this.snapshot().screen==='chat'&&this.ports.chats.selectedId===selected&&this.ports.chats.get(selected)?.projectId===projectId;
  }
  async rename(id: string, title: string): Promise<void> { await this.action(() => this.ports.chats.rename(id, title)); }
  async removeConversation(id: string): Promise<void> {
    await this.action(async () => {
      if (this.runtime.active(id)) throw new Error('请先停止此会话的回复');
      await this.ports.subagents?.ensureReadable();
      const keys=this.attachmentSet(id);
      await this.ports.chats.remove(id);
      this.runtime.forget(id);await this.ports.subagents?.forget(id);this.queueStates.delete(id);this.edits.delete(id);await this.forgetAttachments(id,keys);
      if (!this.ports.chats.selectedId) await this.ports.chats.create(this.ports.profiles.document.selectedId, 'chat');
      this.inputVersion++;
    });
  }
  chooseModel():void{this.openModelPicker(false);}
  /** The title picker can defer a new model until the currently running reply ends. */
  openTitleModelPicker():void{this.openModelPicker(true);}
  private openModelPicker(fromHeading:boolean): void {
    if(this.localSelection.active()||!this.ready||this.busy)return;
    const state=this.snapshot();
    if(state.chat.compaction==='manual'||state.chat.compaction==='background'||
      state.chat.active&&!(fromHeading?state.chat.nextTurnModel:state.chat.nextTurnPreset)||modelCount(state.picker)===0)return;
    this.pickerSession.open();this.modelQuery='';this.navigation.sheet='models';this.changed();
  }
  filterPickerProvider(id: string | null): void { this.pickerSession.provider=id; this.changed(); }
  confirmPickerModel(model: AgentModelOptionUi): void {
    if(this.navigation.sheet!=='models'||this.busy)return;
    const id=this.ports.chats.selectedId,activity=this.runtime.activity(id),run=activity?.active?activity.id:undefined;
    if(run&&!this.snapshot().chat.nextTurnModel)return;
    if(this.pickerSession.choose(model.id,()=>{
      if(this.navigation.sheet!=='models'||this.ports.chats.selectedId!==id)return;
      const choice:ModelChoice={key:model.id,profileId:model.providerId,provider:model.providerName,model:model.modelId};
      if(!run){void this.useModel(choice);return;}
      void this.deferModel(id,run,choice);
    }))this.changed();
  }
  private async deferModel(id:string,run:string,choice:ModelChoice):Promise<void>{
    const saved=await this.action(async()=>{
      const current=this.ports.chats.get(id),activity=this.runtime.activity(id);
      const active=activity?.active?run:undefined;
      const stillCurrent=()=>{
        const c=this.ports.chats.get(id),last=c?.turns[c.turns.length-1];
        if(last?.id!==run||!this.canApplyLocalPreset(id,active,choice.key)||this.pickerSession.pendingId!==choice.key)return false;
        const profile=this.ports.profiles.document.profiles.find(p=>p.id===choice.profileId);
        return !!profile&&profile.isEnabled!==false&&profile.metadata?.find(m=>m.id===choice.model)?.enabled!==false&&
          modelCatalog(profile.models,profile.model).includes(choice.model);
      };
      if(!stillCurrent())throw Error('模型不可用，请重新选择');
      if(current?.profileId!==choice.profileId||current?.preferredModel!==choice.model){
        // Running transport already captured its settings. Commit just the next turn's preference.
        await this.ports.chats.applyLocalModelPreset(id,choice.profileId,choice.model,null,stillCurrent,active);
        const reverted=activity?.profileId===choice.profileId&&activity.model===choice.model;
        this.switchedModel=reverted?undefined:{chat:id,key:choice.key,run};
        if(active&&!reverted){
          const provider=this.ports.profiles.document.profiles.find(p=>p.id===choice.profileId);
          this.feedback.show('eta_model_queued_next_turn',provider?.metadata?.find(m=>m.id===choice.model)?.name||choice.model);
        }
      }
      this.navigation.sheet='none';this.pickerSession.cancel();
    });
    if(!saved){this.pickerSession.cancel();this.changed();}
  }
  /** Commit only a confirmed full-list drag order; partial filtered rows are not a permutation. */
  async reorderProviders(ids:readonly string[],expectedIds?:readonly string[]):Promise<boolean>{
    return this.action(()=>this.ports.profiles.reorder(ids,expectedIds));
  }
  async useModel(choice: ModelChoice): Promise<void> {
    if(this.localSelection.active())return;
    const saved = await this.action(async () => {
      const id = this.ports.chats.selectedId;
      const profile=this.ports.profiles.document.profiles.find(p=>p.id===choice.profileId);
      if(!profile||profile.isEnabled===false||profile.metadata?.find(m=>m.id===choice.model)?.enabled===false||!modelCatalog(profile.models,profile.model).includes(choice.model))throw Error('模型已移除或未启用，请重新选择');
      if (this.runtime.active(id)) throw new Error('生成结束后再切换当前会话模型');
      const previous=this.snapshot().picker.selectedModel?.id;
      await this.ports.chats.preferences(id, choice.profileId, 'chat', choice.model);
      if(previous!==choice.key)this.switchedModel={chat:id,key:choice.key};
      this.navigation.sheet = 'none'; this.pickerSession.cancel();
    });
    if(!saved) {this.pickerSession.cancel();this.changed();}
  }
  /** Local preset list/pair resolution uses the full picker, not filtered provider search. */
  localPresetModel(target:PresetTarget,renderedPicker?:AgentModelPickerUiState):AgentModelOptionUi|null{
    const profiles=this.ports.profiles.document.profiles;
    // Rendering may reuse its existing snapshot. Mutation below always rebuilds the full picker.
    return availablePresetModel(profiles,renderedPicker||projectModelPicker(foundationPickerProviders(profiles),null,null),target);
  }
  private canApplyLocalPreset(id:string,activeRun?:string,pendingModel?:string):boolean{
    const c=this.ports.chats.get(id),activity=this.runtime.activity(id),latest=c?.turns[c.turns.length-1];
    if(activeRun){
      if(!activity?.active||activity.id!==activeRun||latest?.id!==activeRun||latest.status!=='running')return false;
    }else if(activity?.active)return false;
    return this.ready&&this.isForeground&&this.navigation.screen==='chat'&&this.navigation.sheet==='models'&&
      !!c&&c.mode==='chat'&&this.ports.chats.selectedId===id&&!this.localSelection.active()&&
      (!this.pickerSession.pendingId||this.pickerSession.pendingId===pendingModel)&&!this.edits.has(id)&&!(this.queueStates.get(id)?.length)&&!this.queuedHandoffs.has(id)&&!this.mutation&&!this.paneMutation;
  }
  /** A tap only commits local preferences. Never send, queue, reconfigure profiles, or change the default. */
  async applyLocalModelPreset(id:string,expected:ModelPreset):Promise<boolean>{
    const presets=this.ports.modelPresets,activity=this.runtime.activity(id);
    const activeRun=activity?.active?activity.id:undefined;
    if(!presets||this.busy||!this.canApplyLocalPreset(id,activeRun))return false;
    return this.action(async()=>{
      try{
        await presets.selectStored(expected,async target=>{
          const stillCurrent=()=>this.canApplyLocalPreset(id,activeRun)&&this.localPresetModel(target)!==null;
          if(!stillCurrent())throw Error('模型不可用，请重新选择');
          await this.ports.chats.applyLocalModelPreset(id,target.profileId,target.modelId,target.effort,stillCurrent,activeRun);
        });
      }catch(_){throw Error('模型不可用，请重新选择');}
      this.navigation.sheet='none';this.pickerSession.cancel();
    });
  }
  defaultEffortChoices():{efforts:ReasoningEffort[];index:number}{
    const document=this.ports.profiles.document;
    const profile=document.profiles.find(p=>p.id===document.selectedId);
    const prefs=this.ports.runtimePreferences;
    if(!prefs||!profile||profile.isEnabled===false)return {efforts:[],index:-1};
    // Reasoning.kt selectableEfforts puts OFF before DEFAULT in Settings.
    const encodable=foundationReasoningChoices(profile,profile.model);
    const efforts=REASONING_EFFORTS.filter(e=>encodable.includes(e));
    const effective=foundationReasoningConfig(profile,profile.model,prefs.snapshot()).reasoningEffort;
    return {efforts,index:efforts.length?Math.max(0,efforts.findIndex(e=>e===effective)):-1};
  }
  async setDefaultEffort(effort:ReasoningEffort):Promise<boolean>{
    return this.action(async()=>{
      const prefs=this.ports.runtimePreferences;
      if(!prefs||!this.defaultEffortChoices().efforts.includes(effort))throw Error('当前模型不支持该思考深度');
      await prefs.update({thinkingEnabled:effort!=='off',defaultEffort:effort});
    });
  }
  reasoningChoices(id=this.ports.chats.selectedId):{efforts:ReasoningEffort[];override:ReasoningEffort|null;locked:boolean}{
    const c=this.ports.chats.get(id),choice=this.selection(id),profile=this.ports.profiles.document.profiles.find(p=>p.id===choice?.profileId);
    const efforts=c&&choice&&profile&&modelCatalog(profile.models,profile.model).includes(choice.model)?foundationReasoningChoices(profile,choice.model):[];
    const override=c?.reasoningOverride;
    return {efforts,override:override&&c?.profileId===choice?.profileId&&c?.preferredModel===choice?.model&&efforts.includes(override)?override:null,locked:this.busy||this.runtime.active(id)};
  }
  async setConversationReasoning(id:string,effort:ReasoningEffort|null):Promise<boolean>{
    return this.action(async()=>{
      const choice=this.selection(id);if(!choice||!this.ports.chats.get(id)||this.runtime.active(id))throw Error('生成结束后再选择思考档位');
      if(effort!==null&&!this.reasoningChoices(id).efforts.includes(effort))throw Error('当前模型不支持所选思考档位');
      await this.ports.chats.setReasoningOverride(id,choice.profileId,choice.model,effort);
    });
  }
  private etaState(id:string,full=false):AgentChatUiState {
    const c=this.ports.chats.get(id),state=emptyChatState();
    state.input=this.ports.drafts.message(id).text;state.isStreaming=this.runtime.active(id);
    state.queuedMessages=this.queueStates.get(id)||[];state.messageEdit=this.edits.get(id)||null;
    const turns=full||this.edits.has(id)?c?.turns||[]:
      id===this.renderedHistory.id?c?.turns.slice(-this.renderedHistory.count)||[]:[];
    const rows:MessageRow[]=turns.map(t=>({id:t.id,...(t.reviewFailures?{reviewFailures:t.reviewFailures}:{}),...(t.retryRounds?{retryRounds:t.retryRounds}:{}),...(t.waitingNetwork?{waitingNetwork:true}:{}),...(t.deletedUser?{deletedUser:true}:{}),...(t.deletedAssistant?{deletedAssistant:true}:{}),request:t.request,references:t.references,reply:t.reply,reasoning:t.reasoning||'',model:t.modelLabel,status:t.status,notice:t.notice,active:t.status==='running',resultStatus:t.status,usage:turnUsage(t),elapsedMs:turnElapsedMs(t)}));
    state.messages=foundationChatMessages(rows);
    for(const turn of turns){if(!turn.deletedUser)state.history.push(conversationMessage('user',turn.request));if(turn.reply&&!turn.deletedAssistant)state.history.push(conversationMessage('assistant',turn.reply));}
    state.journal=state.history;return state;
  }
  private queueState(id:string,state:AgentChatUiState):void {
    this.queueStates.set(id,state.queuedMessages);
    const handoff=this.queuedHandoffs.get(id);
    this.ports.drafts.setQueue(id,handoff?[handoff.item,...state.queuedMessages]:state.queuedMessages);
    this.changed();
  }
  // A tool round can consume a user supplement at the next provider boundary.
  // Keep the pending entry until its text and ID have been saved alongside the run.
  private async takeSupplement(id:string,run:string):Promise<string>{
    const head=this.queueStates.get(id)?.[0];
    if(!head?.immediateInterrupt||head.references||head.attachments?.length||this.recoveredQueue.has(head.id))return '';
    this.takingSupplement.add(head.id);
    try{
      await this.ports.chats.supplement(id,run,{id:head.id,text:head.content});
      this.queueState(id,Queue.remove(this.etaState(id),head.id));
      await this.flush();return head.content;
    }finally{this.takingSupplement.delete(head.id);}
  }
  private steer(id:string,state:AgentChatUiState):void{
    const head=state.queuedMessages[0];
    if(head?.references){
      this.queueState(id,Queue.clearInterruptFlags(state));
      this.feedback.show('composer_reference_deferred');
      return;
    }
    if(head?.attachments?.length){
      this.queueState(id,Queue.clearInterruptFlags(state));
      if(head.attachments.some(isChatImage))this.feedback.show('chat_queue_steer_images_deferred');
      return;
    }
    this.queueState(id,state);
    if(!this.runtime.acceptsSupplement(id))this.runtime.stop(id,undefined,false);
    // 停在半路时补一句，就是让它带着这句话接着做。
    else if(this.ports.phone?.holds(id))void this.ports.phone.resume();
  }
  private async submit(id:string,text:string,reviseFromTurnId='',handoff?:{cancelled:boolean;item:QueuedMessageUi},keys:string[]=[],voiceTurn?:VoiceTurn,retryModelKey?:string,rewrite=false,references?:string,canSubmit?:()=>boolean):Promise<boolean>{
    if(handoff?.cancelled)throw Error('排队消息未发送，已保留');
    // Resolve only enabled models, after any destructive history prompt.
    // Prepare attachments against that exact model before updating the chat.
    const retryModel=retryModelKey?this.regenerationModel(retryModelKey):undefined;
    if(retryModelKey&&!retryModel)throw Error('模型已移除或未启用，请重新选择');
    const choice:ModelChoice|undefined=retryModel?{key:retryModel.id,profileId:retryModel.providerId,
      provider:retryModel.providerName,model:retryModel.modelId}:this.selection(id);
    if(!choice)throw Error(this.label('state_ui_please_configure_the_model_provider_and_model_fi_a36e15','请先配置模型提供商和模型'));
    const profile=this.ports.profiles.document.profiles.find(p=>p.id===choice.profileId);
    const vision=profile?.metadata?.find(m=>m.id===choice.model)?.vision!==false;
    if(keys.length&&!this.ports.attachments)throw Error('附件不可用');
    let submission:ReferenceSubmission|undefined;
    let shelf=this.ports.attachments,files=keys;
    if(references){
      const tokens=decodeReferences(references,text);
      if(!tokens.length||!withinReferenceLimit(tokens))throw this.unavailableReference();
      const resolved=await validateReferences(this.ports,id,keys,tokens).catch(error=>{
        if(operationCancelled(error))return undefined;
        throw error;
      });
      if(!resolved)return false;
      if(resolved.missing)throw this.unavailableReference();
      files=[...new Set([...keys,...resolved.files])];
      if(shelf&&resolved.projects.size)shelf=projectReader(this.ports,shelf,id,resolved.projects);
      try{
        const window=profile?.metadata?.find(model=>model.id===choice.model)?.contextWindow;
        submission=await prepareReferenceTurn(this.ports.chats,id,text,tokens,resolved,window);
      }catch(error){if(operationCancelled(error))return false;throw this.unavailableReference();}
    }
    const prior:string[]=[];
    for(const turn of this.ports.chats.get(id)?.turns||[]){
      if(turn.waitingNetwork)continue;
      if(reviseFromTurnId&&turn.id===reviseFromTurnId)break;
      for(const key of turn.attachments||[])if(validAttachment(key)&&!isChatImage(key))prior.push(key);
    }
    const input=(files.length||prior.length)&&shelf?await prepareAttachments(shelf,id,files,vision,profile?.protocol==='anthropic',prior):undefined;
    // Inline files are not new picks. Do not persist temporary project keys or show a duplicate attachment strip.
    if(input&&submission)input.keys=keys.slice();
    if(canSubmit&&!canSubmit())return false;
    const before=reviseFromTurnId?this.attachmentSet(id):undefined;
    if(retryModel&&this.selection(id)?.key!==retryModel.id){
      const available=():boolean=>this.ports.chats.selectedId===id&&!!this.regenerationModel(retryModel.id);
      await this.ports.chats.applyLocalModelPreset(id,choice.profileId,choice.model,null,available);
      if(!available()||this.selection(id)?.key!==retryModel.id)throw Error('模型切换失败，请稍后重试');
    }else{
      await this.ports.chats.preferences(id,choice.profileId,'chat',choice.model);
    }
    // Stop/background may occur while the durable model preference write is pending.
    if(handoff?.cancelled)throw Error('排队消息未发送，已保留');
    if(voiceTurn&&(this.voice.waiting()!==voiceTurn||id!==this.voiceOwner()))return false;
    if(!this.isForeground)throw Error(this.label('capability_background_failed','无法开始后台任务，请回到 PANG 后重试'));
    const deferUnsent=!!this.ports.network?.check&&!voiceTurn&&!handoff&&!rewrite&&!retryModelKey&&
      !!profile&&requiresNetwork(profile.baseUrl)&&(!reviseFromTurnId||!!this.ports.chats.get(id)?.turns.some(t=>t.id===reviseFromTurnId&&t.waitingNetwork));
    if(canSubmit&&!canSubmit())return false;
    if(submission&&[...submission.selected].some(target=>!this.ports.chats.get(target)))throw this.unavailableReference();
    const run=this.runtime.start(id,text.trim()?text:attachmentLabel(keys[0]),choice.profileId,choice.model,reviseFromTurnId,input,handoff?.item.id,rewrite,deferUnsent,submission);
    if(voiceTurn)voiceTurn.run=run;
    else this.watchChatReader(id,run);
    await this.runtime.admitted(id);
    if(before)await this.discardUnused(id,before);
    this.ports.drafts.setViewport(id,0,true);
    return true;
  }
  taskPrompt(messageId:string):string{
    const selected=this.ports.chats.selectedId;
    const turn=this.ports.chats.get(selected)?.turns.find(t=>t.id+'-assistant'===messageId&&!t.deletedAssistant);
    if(!turn||turn.mode!=='chat'||turn.status!=='completed')return '';
    return (turn.supplements?.[turn.supplements.length-1]?.text||(turn.deletedUser?'':turn.request)).trim();
  }
  async saveTurnTask(messageId:string):Promise<'saved'|'missing'|'full'|'error'>{
    const prompt=this.taskPrompt(messageId),store=this.ports.savedTasks;
    if(!prompt)return 'missing';
    if(!store||this.localSelection.active()||!this.isForeground)return 'error';
    if(store.snapshot().items.length>=savedTaskLimit)return 'full';
    try{
      await store.save({name:Array.from(prompt.split(/\r?\n/)[0]).slice(0,24).join(''),
        instruction:prompt.slice(0,savedTaskInstructionLength),parameterized:false});
      return 'saved';
    }catch(_){return 'error';}
  }
  repeatTurnTask(messageId:string):boolean{
    return !!this.taskPrompt(messageId)&&!!this.ports.scheduled&&this.openLinePage('ScheduledTaskEditor','turn:'+messageId);
  }
  async rememberTurn(messageId:string,prompt:string):Promise<boolean>{
    let started=false;
    await this.action(async()=>{
      const id=this.ports.chats.selectedId;
      if(!this.isForeground||!this.taskPrompt(messageId)||!prompt.trim()||this.runtime.active(id)||
        this.localSelection.active()||this.edits.has(id)||this.queuedHandoffs.has(id))return;
      await this.submit(id,prompt);started=true;
    });
    return started;
  }
  async runSavedTask(id:string,revision:number,values:string[]):Promise<boolean>{
    let started=false;
    await this.action(async()=>{
      const instruction=this.ports.savedTasks?.instruction(id,revision,values);
      if(!instruction||!this.isForeground)return;
      const choice=this.selection();
      if(!choice)throw Error('先在“模型服务”添加服务，再选择聊天模型');
      const conversation=await this.ports.chats.create(choice.profileId,'chat');
      this.inputVersion++;
      this.navigation.linePages.clear();this.navigation.push('chat');
      this.ports.drafts.setMessage(conversation,instruction);
      await this.submit(conversation,instruction);
      if(this.ports.drafts.message(conversation).text===instruction)this.ports.drafts.setMessage(conversation,'');
      this.inputVersion++;await this.flush();started=true;
      // A failed shortcut-order write must never make a started task look retryable.
      try{await this.ports.savedTasks?.markRun(id,revision);}catch(_){this.log('ui','recent order unavailable');}
    });
    return started;
  }
  private unavailableReference():Error{
    return Error(this.label('composer_reference_missing','引用的内容已不可用，请移除后再发。'));
  }
  async send(immediateInterrupt=false):Promise<void> {
    this.voice.stop();
    await this.sendInput(immediateInterrupt);
  }
  private async sendInput(immediateInterrupt:boolean,voiceTurn?:VoiceTurn):Promise<void>{
    if(this.localSelection.active()||voiceTurn&&this.voice.waiting()!==voiceTurn)return;
    await this.action(async()=>{
      const id=this.ports.chats.selectedId,draft=this.ports.drafts.message(id),original=draft.text;
      const keys=this.pendingKeys(id).slice(),editing=this.edits.has(id);
      const current=():boolean=>{
        const next=this.ports.drafts.message(id),pending=this.pendingKeys(id);
        return this.ports.chats.selectedId===id&&next.text===original&&next.references===draft.references&&
          this.edits.has(id)===editing&&keys.length===pending.length&&keys.every((key,index)=>key===pending[index]);
      };
      let text=original,references:string|undefined;
      if(draft.references||/[@＠]/.test(original)){
        const typed=original.trim(),offset=original.length-original.trimStart().length;
        const tokens=typedReferences(typed,shiftedReferences(decodeReferences(draft.references,original),-offset),id,
          target=>this.ports.chats.get(target)?.title);
        if(tokens.length){
          if(!withinReferenceLimit(tokens))throw Error(this.label('composer_reference_limit','最多引用 16 项，其中对话最多 3 个。'));
          const resolved=await validateReferences(this.ports,id,keys,tokens).catch(error=>{
            if(operationCancelled(error))return undefined;
            throw error;
          });
          if(!resolved||!current())return;
          if(resolved.missing){
            const start=resolved.missing.start+offset;
            this.missingReference={id,text:original,start,end:start+resolved.missing.text.length};
            this.ports.drafts.setMessage(id,original,undefined,encodeReferences(shiftedReferences(tokens,offset)));
            this.inputVersion++;
            throw this.unavailableReference();
          }
          text=typed;references=encodeReferences(tokens);
        }
      }
      if(!text.trim()&&!keys.length)throw new Error('请输入消息');
      const storyEdit=this.edits.get(id);
      if(storyEdit?.preserveFollowingMessages){
        if(this.runtime.active(id)||storyEdit.originalStoryText===undefined)throw Error('要编辑的消息不存在');
        await this.ports.chats.editStoryText(id,storyEdit.targetMessageId,storyEdit.originalStoryText,text,references);
        this.runtime.forget(id);this.messageCache.delete(id);
        this.edits.delete(id);this.editAttachments.delete(id);
        this.ports.drafts.setMessage(id,storyEdit.previousInput,undefined,storyEdit.previousReferences||'');
        this.inputVersion++;await this.flush();
        return;
      }
      if(this.queuedHandoffs.has(id)&&!this.runtime.active(id))throw Error('排队消息正在准备，请先停止或等待');
      if(this.runtime.active(id)){
        const queued=queuedMessage('queue-'+this.ports.uuid(),text,[],[],immediateInterrupt);
        if(references)queued.references=references;
        if(keys.length)queued.attachments=keys;
        const state=Queue.enqueue(this.etaState(id),queued);
        if(immediateInterrupt)this.steer(id,state);else this.queueState(id,state);
      }else{
        const edit=this.edits.get(id),target=edit?this.revisionTarget(id,edit.targetMessageId,'regenerate'):null;
        if(edit&&!target)throw new Error('要编辑的消息不存在');
        const chat=this.ports.chats.get(id),waiting=target&&chat?.turns.some(turn=>turn.id===target.turnId&&turn.waitingNetwork);
        if(!voiceTurn&&!chat?.story&&(!edit||waiting)&&this.networkMissing(id)){
          const previous=this.attachmentSet(id);
          await this.ports.chats.waitForNetwork(id,text.trim()?text:attachmentLabel(keys[0]),keys,target?.turnId,references);
          this.runtime.forget(id);this.editAttachments.delete(id);await this.discardUnused(id,previous);
        }else if(!await this.submit(id,text,target?.turnId||'',undefined,keys,voiceTurn,undefined,false,references,
          references?current:undefined))return;
        if(voiceTurn&&!voiceTurn.run)return;
        this.edits.delete(id);this.editAttachments.delete(id);
      }
      if(!editing&&keys.length)this.ports.drafts.setAttachments(id,[]);
      if(this.ports.drafts.message(id).text===original)this.ports.drafts.setMessage(id,'');
      this.inputVersion++;await this.flush();
    });
  }
  compactionSummary(id:string):string{return savedSummary(this.ports.chats.get(id));}
  cancelCompaction(id:string):void{
    if(this.manualCompaction?.id===id&&this.compactions?.phase(this.ports.chats.get(id))==='manual'){
      this.manualCompaction.cancelled=true;
    }
    this.compactions?.cancel(id);
  }
  dismissCompactionProblem(id:string):void{
    const activity=this.runtime.activity(id);
    if(activity?.compactionFailure)this.runtime.setCompactionFailure(id,activity.id);
    if(this.manualCompaction?.id===id&&this.manualCompaction.problem){
      this.manualCompaction=undefined;this.changed();
    }
  }
  async compactContext(id:string):Promise<void>{
    if(!this.ready||!this.isForeground||this.busy||this.navigation.screen!=='chat'||this.navigation.drawer||
      this.navigation.linePages.size||this.navigation.localPanel||this.navigation.sheet!=='none'||this.localSelection.active()||
      id!==this.ports.chats.selectedId||this.runtime.active(id)||this.edits.has(id)||!this.compactions)return;
    await this.action(async()=>{
      const source=this.ports.chats.get(id);
      if(!source||!this.compactions!.canCompact(source))return;
      const attempt:ManualCompaction={id,turnId:source.turns[source.turns.length-1].id,cancelled:false};
      this.manualCompaction=attempt;
      this.runtime.setCompactionFailure(id,attempt.turnId);
      try{await this.compactions!.run(id,true);}
      catch(error){
        if(!attempt.cancelled&&error instanceof AgentModelFailure)attempt.reason=error.code;
        if(!attempt.cancelled&&error instanceof OversizedSummary){
          attempt.size=error.actual;attempt.limit=error.limit;
        }
        // Only a user's explicit cancel is a stop. A timeout, malformed
        // summary or failed durable write remains visible as a failure.
        attempt.problem=attempt.cancelled?'stopped':'failed';
        if(attempt.interrupted)this.feedback.show('ui_misc_compaction_interrupted');
        else if(attempt.cancelled)this.feedback.show('ui_misc_compaction_stopped');
        if(!attempt.cancelled)this.log('chat','上下文压缩未完成，原始上下文已保留。');
      }
    });
  }
  private async runSettled(id:string,stopped:boolean,saved:boolean):Promise<void>{
    this.finishChatReader(id,stopped,saved);
    this.completeVoiceReply(id,stopped,saved);
    // Accounting must never block a response, the queue, or a scheduled run.
    if(saved&&this.ports.usageLedger){
      const turnId=this.runtime.activity(id)?.id;
      const turn=this.ports.chats.get(id)?.turns.find(row=>row.id===turnId);
      const usage=turn?detailedUsage(turn):undefined;
      if(turn&&usage){
        void this.ports.usageLedger.record({id:turn.id,time:turn.endedAt??Date.now(),model:turn.modelLabel,usage})
          .catch(()=>this.log('chat','usage ledger unavailable'));
      }
    }
    if(!saved||!this.isForeground)return;
    if(!stopped)void this.titles?.generate(id);
    const head=this.queueStates.get(id)?.[0];
    if(!head||this.recoveredQueue.has(head.id)){
      const turnId=this.runtime.activity(id)?.id;
      if(!stopped&&turnId)void this.compactions?.run(id,false).catch(error=>{
        if(error instanceof Error&&error.message==='CANCELLED')return;
        this.log('chat','后台压缩未完成，保留原始上下文');
        this.runtime.setCompactionFailure(id,turnId,{
          reason:error instanceof AgentModelFailure?error.code:undefined,
          size:error instanceof OversizedSummary?error.actual:undefined,
          limit:error instanceof OversizedSummary?error.limit:undefined
        });
      });
      return;
    }
    const next=Queue.pollNextToSendAfterRun(this.etaState(id),stopped);
    if(next.item)await this.submitQueued(id,next.state,next.item);else this.queueState(id,next.state);
  }
  private async submitQueued(id:string,state:AgentChatUiState,item:QueuedMessageUi):Promise<void>{
    // Register before publishing the dequeued state, so even a synchronous Stop listener
    // can invalidate this handoff. A foreground return never clears its cancellation.
    const handoff={cancelled:!this.isForeground,item};this.queuedHandoffs.set(id,handoff);this.queueState(id,state);
    let admitted=false,cancelled=false;
    try{
      admitted=await this.submit(id,item.content,'',handoff,item.attachments,undefined,undefined,false,item.references);
      // Reference validation and history reads may stop before creating a run.
      cancelled=!admitted;
    }catch(error){
      cancelled=operationCancelled(error);
      if(!cancelled)this.error=error instanceof Error?error.message:'排队消息未发送';
    }finally{
      if(this.queuedHandoffs.get(id)===handoff){
        this.queuedHandoffs.delete(id);
        if(!admitted){
          // As on reopen, only an explicit queue action may retry an interrupted handoff.
          if(cancelled||handoff.cancelled)this.recoveredQueue.add(item.id);
          this.queueStates.set(id,[{...item,immediateInterrupt:false},...(this.queueStates.get(id)||[])]);
        }
        this.ports.drafts.setQueue(id,this.queueStates.get(id)||[]);
        if(!admitted)this.changed();
        await this.flush();
      }
    }
  }
  async steerQueued(id:string):Promise<void>{if(this.localSelection.active())return;await this.action(async()=>{
    const conversationId=this.ports.chats.selectedId,state=this.etaState(conversationId);
    if(this.queuedHandoffs.has(conversationId)&&!state.isStreaming)throw Error('排队消息正在准备，请先停止或等待');
    const next=Queue.promoteToInterrupt(state,id);
    if(!next.item||this.takingSupplement.has(id))return;
    this.recoveredQueue.delete(id);
    if(state.isStreaming){this.steer(conversationId,next.state);await this.flush();}
    else await this.submitQueued(conversationId,next.state,next.item);
  });}
  recallQueued(id:string,currentDraft:string):void{
    if(this.busy||this.localSelection.active()||this.takingSupplement.has(id))return;const conversationId=this.ports.chats.selectedId;
    const next=Queue.recallToDraft(this.etaState(conversationId),currentDraft,id);if(!next)return;
    const keys=this.pendingKeys(conversationId).concat(this.queueStates.get(conversationId)?.find(item=>item.id===id)?.attachments||[]);
    if(keys.length){
      try{checkAttachmentKeys(keys);}catch(e){this.error=(e as Error).message;this.changed();return;}
      this.ports.drafts.setAttachments(conversationId,keys);
    }
    const draft=this.ports.drafts.message(conversationId),item=this.queueStates.get(conversationId)?.find(q=>q.id===id);
    const preserved=decodeReferences(draft.references,currentDraft);
    const added=item?shiftedReferences(decodeReferences(item.references,item.content),next.input.length-item.content.length):[];
    this.ports.drafts.setMessage(conversationId,next.input,undefined,encodeReferences([...preserved,...added])||'');
    this.queueState(conversationId,next);this.inputVersion++;this.changed();void this.flush();
  }
  removeQueued(id:string):void{if(this.busy||this.localSelection.active()||this.takingSupplement.has(id))return;const conversationId=this.ports.chats.selectedId;const keys=this.queueStates.get(conversationId)?.find(item=>item.id===id)?.attachments||[];this.queueState(conversationId,Queue.remove(this.etaState(conversationId),id));void this.flush();if(keys.length)void this.discardUnused(conversationId,keys);}
  private revisionTarget(id:string,messageId:string,kind:'delete'|'regenerate'):MessageMutation|null{
    // An answer left after deleting its question must never bind to the
    // preceding prompt when resolving an edit or regeneration boundary.
    const stored=this.ports.chats.get(id);
    if(stored?.turns.some(t=>t.deletedUser&&(messageId===t.id+'-assistant'||messageId===t.id+'-user')))return null;
    const pending=stored?.turns.find(t=>t.waitingNetwork&&t.id+'-user'===messageId);
    if(pending)return {conversationId:id,messageId,turnId:pending.id,laterTurns:0,kind};
    const boundary=Revision.boundary(this.etaState(id),messageId);if(!boundary)return null;
    const turn=stored?.turns.find(t=>t.id+'-user'===boundary.userMessage.id);if(!turn)return null;
    return {conversationId:id,messageId,turnId:turn.id,laterTurns:boundary.laterTurnCount,kind};
  }
  editMessage(messageId:string):void {
    if(this.localSelection.active())return;
    const id=this.ports.chats.selectedId;if(this.busy||this.runtime.active(id)||this.edits.has(id))return;
    if(this.awaitHistory(id,()=>this.editMessage(messageId)))return;
    const chat=this.ports.chats.get(id);
    if(chat?.story){
      const turn=chat.turns.find(t=>!t.deletedUser&&t.id+'-user'===messageId||!t.deletedAssistant&&t.id+'-assistant'===messageId);
      if(!turn||turn.status==='running')return;
      const original=messageId===turn.id+'-user'?turn.request:turn.reply;
      if(!original)return;
      this.edits.set(id,{targetMessageId:messageId,previousInput:this.ports.drafts.message(id).text,previousReferences:this.ports.drafts.message(id).references,previousImages:[],
        previousFileReferences:[],hasLaterTurns:false,preserveFollowingMessages:true,originalStoryText:original});
      this.editAttachments.set(id,[]);
      this.ports.drafts.setMessage(id,original,undefined,messageId.endsWith('-user')?turn.references||'':'');this.inputVersion++;this.changed();
      return;
    }
    const waiting=chat?.turns.find(t=>t.waitingNetwork&&t.id+'-user'===messageId);
    if(waiting){
      this.editAttachments.set(id,waiting.attachments?.slice()||[]);
      this.edits.set(id,{targetMessageId:messageId,previousInput:this.ports.drafts.message(id).text,previousReferences:this.ports.drafts.message(id).references,previousImages:[],previousFileReferences:[],hasLaterTurns:false,preserveFollowingMessages:false});
      this.ports.drafts.setMessage(id,waiting.request,undefined,waiting.references||'');this.inputVersion++;this.changed();return;
    }
    const boundary=Revision.boundary(this.etaState(id,true),messageId);
    if(!boundary||boundary.userMessage.id!==messageId){
      if(!boundary&&this.snapshot().chat.earlierTurns)this.feedback.show('conversation_load_turn_start');
      return;
    }
    if(boundary.contextWasCompacted||revisionWasCompacted(chat,messageId))this.feedback.show('state_ui_the_earlier_context_has_been_compressed_and_will_cf6c86');
    this.editAttachments.set(id,this.ports.chats.get(id)?.turns.find(t=>t.id+'-user'===boundary.userMessage.id)?.attachments?.filter(validAttachment)||[]);
    this.edits.set(id,{targetMessageId:boundary.userMessage.id,previousInput:this.ports.drafts.message(id).text,previousReferences:this.ports.drafts.message(id).references,previousImages:[],previousFileReferences:[],hasLaterTurns:boundary.laterTurnCount>0,preserveFollowingMessages:false});
    this.ports.drafts.setMessage(id,boundary.userMessage.content,undefined,boundary.userMessage.references||'');this.inputVersion++;this.changed();
  }
  cancelMessageEdit():void{if(this.busy)return;const id=this.ports.chats.selectedId,edit=this.edits.get(id);if(!edit)return;this.ports.drafts.setMessage(id,edit.previousInput,undefined,edit.previousReferences||'');this.edits.delete(id);this.editAttachments.delete(id);this.inputVersion++;this.changed();void this.flush();}
  /** Fresh read-only guard for a manually tapped failed notice. Inspect only the selected turn and its existing projection. */
  canRetryFailedNotice(expectedConversationId:string,noticeId:string):boolean{
    if(this.localSelection.active())return false;
    const selectedId=this.ports.chats.selectedId;
    if(!expectedConversationId||expectedConversationId!==selectedId||!noticeId)return false;
    const allowed=failedNoticeRetryAllowed({ready:this.ready,busy:this.busy,active:this.runtime.active(selectedId),
      editing:this.edits.has(selectedId),mutationPending:!!(this.mutation||this.paneMutation),
      visible:this.navigation.screen==='chat'&&!this.navigation.drawer&&!this.navigation.localPanel&&this.navigation.linePages.size===0&&this.navigation.sheet==='none',actionsEnabled:true});
    if(!allowed)return false;
    const selected=this.ports.chats.get(selectedId);
    if(!selected||!ordinaryFailedRetryHistory(selected,selectedId))return false;
    const matches=selected.turns.filter(t=>t.id+'-notice'===noticeId);
    if(matches.length!==1)return false;
    const turn=matches[0],activity=this.runtime.activity(selectedId);
    if(typeof turn.request!=='string'||!turn.request.trim()||typeof turn.notice!=='string')return false;
    if(activity?.id===turn.id&&activity.reply!=='')return false;
    const row:MessageRow={id:turn.id,request:turn.request,reply:turn.reply,reasoning:turn.reasoning||'',model:turn.modelLabel,
      status:turn.status,notice:turn.notice,active:turn.status==='running',resultStatus:turn.status};
    const durable=foundationChatMessages([row]).filter(m=>m.id===noticeId);
    const live=this.runtime.projection(selectedId).filter(m=>m.id===noticeId);
    if(durable.length!==1||live.length>1)return false;
    return failedNoticeRetryEligible(expectedConversationId,selectedId,allowed,noticeId,row,live[0]??durable[0]);
  }
  private actionAvailable(owner:string):boolean{
    return !!owner&&owner===this.ports.chats.selectedId&&!this.runtime.active(owner)&&!this.localSelection.active()&&
      !this.edits.has(owner)&&!this.mutation&&!this.paneMutation&&!this.queuedHandoffs.has(owner)&&this.compactions?.phase(this.ports.chats.get(owner))!=='manual';
  }
  async chooseCandidate(owner:string,message:string,expected:string,index:number):Promise<void>{
    if(!this.actionAvailable(owner)||!message.endsWith('-assistant'))return;
    await this.action(()=>this.ports.chats.chooseStoryReply(owner,message.slice(0,-10),expected,index));
  }
  private networkMissing(owner:string):boolean{
    if(!this.ports.network?.online)return false;
    const choice=this.selection(owner),profile=this.ports.profiles.document.profiles.find(p=>p.id===choice?.profileId);
    return !!profile&&requiresNetwork(profile.baseUrl)&&!this.ports.network.online();
  }
  private waitingEndpoint(owner:string,marker:string):string{
    if(!this.canConfirmTool(owner)||this.navigation.sheet!=='none'||this.navigation.localPanel||this.navigation.linePages.size)return '';
    const chat=this.ports.chats.get(owner);
    if(!chat||chat.story||!chat.turns.some(t=>t.waitingNetwork&&waitingMarker(t.id)===marker))return '';
    const choice=this.selection(owner);
    return this.ports.profiles.document.profiles.find(p=>p.id===choice?.profileId&&p.isEnabled!==false)?.baseUrl||'';
  }
  async checkWaiting(owner:string,marker:string):Promise<boolean>{
    const endpoint=this.waitingEndpoint(owner,marker),network=this.ports.network;
    if(!endpoint)return false;
    if(!requiresNetwork(endpoint))return true;
    if(!network?.check)return !this.networkMissing(owner);
    const host=waitingHost(endpoint);
    if(!host)return false;
    try{return await network.check(host)&&endpoint===this.waitingEndpoint(owner,marker);}
    catch(_){return false;}
  }
  async confirmWaiting(owner:string,marker:string):Promise<void>{
    if(!this.actionAvailable(owner)||this.networkMissing(owner))return;
    const chat=this.ports.chats.get(owner);
    if(!chat||chat.story)return;
    const row=chat.turns.find(turn=>turn.waitingNetwork&&waitingMarker(turn.id)===marker);
    if(!row)return;
    const shown=this.snapshot().chat.messages,at=shown.findIndex(m=>m.id===marker&&m.kind==='notice'&&m.code==='Marker');
    if(at<=0||shown[at-1].id!==row.id+'-user'||shown[at-1].kind!=='user')return;
    await this.action(async()=>{
      if(this.ports.network?.check&&!await this.checkWaiting(owner,marker))return;
      if(this.networkMissing(owner)||!this.actionAvailable(owner)||!this.canConfirmTool(owner))return;
      await this.submit(owner,row.request,row.id,undefined,row.attachments||[],undefined,undefined,false,row.references);
    });
  }
  canReviewInterrupted(owner:string,message:string):boolean{
    if(this.busy||!this.actionAvailable(owner)||this.ports.drafts.message(owner).attachments?.length)return false;
    const chat=this.ports.chats.get(owner),turn=chat?.turns[chat.turns.length-1];
    if(!chat||chat.story||chat.id.startsWith('archive-')||!turn||turn.id+'-notice'!==message||turn.mode!=='chat')return false;
    return !turn.waitingNetwork&&turn.status==='interrupted'||turn.status==='failed'&&(!!turn.reply.trim()||!!turn.steps.length);
  }
  async reviewInterrupted(owner:string,message:string,prompt:string):Promise<void>{
    if(!prompt.trim()||!this.canReviewInterrupted(owner,message)||this.networkMissing(owner))return;
    // This is a fresh explicit question. Do not replay a tool plan, rewrite
    // old turns, clear draft text or feed persisted tool arguments to a model.
    await this.action(async()=>{await this.submit(owner,prompt);});
  }
  async recheckAnswer(owner:string,message:string,prompt:string):Promise<void>{
    if(!prompt.trim()||!this.actionAvailable(owner)||!canRecheck(this.ports.chats.get(owner),message))return;
    await this.action(async()=>{
      if(this.actionAvailable(owner)&&canRecheck(this.ports.chats.get(owner),message))await this.submit(owner,prompt);
    });
  }
  async branchAnswer(owner:string,message:string,baseTitle:string):Promise<'saved'|'failed'|'unavailable'>{
    const source=this.ports.chats.get(owner);
    if(this.busy||!this.actionAvailable(owner)||!source||branchPoint(source,message)<0)return 'unavailable';
    const revision=this.ports.chats.contentRevision,id=this.ports.uuid(),shelf=this.ports.attachments;
    const copied:string[]=[];
    let unavailable=false;
    const ok=await this.action(async()=>{
      try{
        await this.ports.drafts.flush();
        await this.ports.chats.branchFrom(owner,message,id,baseTitle,revision,async keys=>{
          if(!shelf?.fork)throw Error('branch-unavailable');
          for(const key of keys){
            if(!validAttachment(key))throw Error('branch-unavailable');
            await shelf.fork(owner,id,key);copied.push(key);
          }
        });
      }catch(error){
        unavailable=error instanceof Error&&error.message==='branch-unavailable';
        if(shelf)for(const key of copied)await shelf.remove(id,key).catch(()=>{this.log('storage','branch.rollback');});
        throw Error(unavailable?'无法从此处分支：仅支持上下文完整且工具调用已结束的轮次。':'创建分支失败，原对话已保留，请重试。');
      }
      this.inputVersion++;this.navigation.push('chat');
    });
    return ok?'saved':unavailable?'unavailable':'failed';
  }
  regenerationPicker():AgentModelPickerUiState{
    const choice=this.selection();
    const result=projectModelPicker(foundationPickerProviders(this.ports.profiles.document.profiles),choice?.profileId??null,choice?.key??null);
    result.isChanging=!!this.pickerSession.pendingId;
    return result;
  }
  private regenerationModel(key:string):AgentModelOptionUi|undefined{
    const picker=this.regenerationPicker();
    if(!picker.isChanging)for(const group of picker.providerGroups){
      const option=group.models.find(model=>model.id===key);
      if(option)return option;
    }
    return undefined;
  }
  async requestMessageMutation(messageId:string,kind:'delete'|'regenerate',modelKey?:string):Promise<void>{
    if(this.localSelection.active()||this.mutation||this.paneMutation)return;
    const id=this.ports.chats.selectedId;if(this.busy||this.runtime.active(id)||this.edits.has(id))return;
    if(modelKey&&(kind!=='regenerate'||!this.regenerationModel(modelKey)))return;
    this.mutation=this.revisionTarget(id,messageId,kind);
    if(!this.mutation&&this.snapshot().chat.earlierTurns)this.feedback.show('conversation_load_turn_start');
    if(this.mutation&&modelKey)this.mutation.modelKey=modelKey;
    this.changed();
    if(this.mutation?.kind==='regenerate'&&(this.mutation.laterTurns===0||
      (messageId.endsWith('-assistant')&&!!this.ports.chats.get(id)?.story)))await this.confirmMessageMutation();
  }
  dismissMessageMutation():void{this.mutation=null;this.changed();}
  async confirmMessageMutation():Promise<void>{
    const target=this.mutation;if(!target)return;this.mutation=null;
    await this.action(async()=>{
      // A stale dialog can never mutate a conversation selected after the dialog opened.
      if(target.conversationId!==this.ports.chats.selectedId||this.runtime.active(target.conversationId))throw new Error('会话状态已改变，请重新选择消息');
      const fresh=this.revisionTarget(target.conversationId,target.messageId,target.kind);
      if(!fresh||fresh.turnId!==target.turnId||fresh.laterTurns!==target.laterTurns)throw new Error('消息状态已改变，请重新选择');
      const waiting=this.ports.chats.get(target.conversationId)?.turns.some(t=>t.id===target.turnId&&t.waitingNetwork);
      if(waiting&&target.kind==='regenerate')return;
      if(target.kind==='regenerate'){
        const turn=this.ports.chats.get(target.conversationId)?.turns.find(t=>t.id===target.turnId);if(!turn)throw new Error('消息不存在');
        if(revisionWasCompacted(this.ports.chats.get(target.conversationId),target.turnId+'-user')){
          this.feedback.show('state_ui_the_earlier_context_has_been_compressed_and_will_cf6c86');
        }
        await this.submit(target.conversationId,turn.request,target.turnId,undefined,
          turn.attachments?.filter(validAttachment),undefined,target.modelKey,
          target.messageId===turn.id+'-assistant'&&!!this.ports.chats.get(target.conversationId)?.story,turn.references);
      }else{
        const revised=Revision.deleteFromTurn(this.etaState(target.conversationId),target.messageId);if(!waiting&&!revised)throw new Error('消息不存在');
        const keys=this.attachmentSet(target.conversationId);
        await this.ports.chats.truncateFrom(target.conversationId,target.turnId);await this.forgetAttachments(target.conversationId,keys);this.runtime.forget(target.conversationId);
        if(!this.ports.chats.selectedId)await this.ports.chats.create(this.ports.profiles.document.selectedId,'chat');this.inputVersion++;
      }
      this.mutation=null;
    });
  }
  stop(): void { this.chatReader?.cancel();this.voice.stop();const id=this.ports.chats.selectedId;const handoff=this.queuedHandoffs.get(id);if(handoff)handoff.cancelled=true;this.queueState(id,Queue.clearInterruptFlags(this.etaState(id)));this.runtime.stop(id); }
  reuse(text: string): void { if(this.localSelection.active())return;this.draft(text); this.inputVersion++; this.changed(); }
  async openProvider(id = '',protocol?:import('../protocols').ModelProtocol): Promise<void> {
    if (this.busy) return;
    this.navigation.provider(id); await this.editor.open(id,protocol); this.changed();
  }
  openCommunity():void{this.editor.close();this.navigation.community();this.community?.beginVisit();void this.community?.openCatalog();this.changed();}
  chooseCommunity(id:string):void{
    if(this.topModelPage()?.name==='CommunityCatalog'){this.openLinePage('CommunityCatalogProvider',id);return;}
    this.community?.choose(id);this.navigation.community(id);this.changed();}
  async importCommunity():Promise<void>{
    const page=this.topModelPage();
    if(page?.name==='CommunityCatalogProvider'){
      const id=await this.community?.importProvider(),current=this.topModelPage();
      if(id&&current?.name===page.name&&current.argument===page.argument){
        this.navigation.linePages.clear();this.navigation.provider(id);await this.editor.open(id);
      }
      this.changed();return;
    }
    const expected=this.navigation.routes[this.navigation.routes.length-1];const id=await this.community?.importProvider();if(id&&expected?.name===AppRouteName.CommunityCatalogProvider&&this.navigation.routes[this.navigation.routes.length-1]===expected){this.navigation.eta.replace(new AppRoute(AppRouteName.ModelProviderDetail,id));await this.editor.open(id);}this.changed();}
  async chooseSettingsModel(option:AgentModelOptionUi):Promise<boolean>{
    return this.action(async()=>{
      const groups=this.snapshot().picker.providerGroups;
      if(!groups.some(g=>g.providerId===option.providerId&&g.models.some(m=>m.modelId===option.modelId)))
        throw Error('模型已移除或未启用，请重新选择');
      await this.ports.profiles.selectDefaultModel(option.providerId,option.modelId);
    });
  }
  async selectDefaultProvider(id:string):Promise<void>{await this.action(async()=>{await this.ports.profiles.select(id);});}
  async removeProviderFromList(id:string):Promise<void>{await this.action(async()=>{await this.ports.profiles.remove(id);this.ports.drafts.removeProvider(id);await this.ports.drafts.flush();});}
  async saveProvider():Promise<void>{const wasNew=!this.editor.state.draft.id;if(await this.editor.save()&&wasNew){
      if(this.topModelPage()?.name==='ModelProviderNew'){
        this.navigation.linePages.back();this.navigation.provider(this.editor.state.draft.id);
      }else this.navigation.eta.replace(new AppRoute(AppRouteName.ModelProviderDetail,this.editor.state.draft.id));
    }this.changed();}
  async probeProvider(testFirst: boolean): Promise<void> {
    const available = await this.editor.probe(testFirst);
    if (available && (this.navigation.screen === 'provider'||this.topModelPage()?.name==='ModelProviderNew') && this.editor.state.catalog.length) this.navigation.sheet = 'catalog';
    this.changed();
  }
  async importModels(confirm:boolean=false):Promise<void>{
    if(this.navigation.sheet!=='catalog')return;
    this.navigation.sheet='none';
    if(confirm)await this.editor.confirmCatalog();
    else this.editor.importCatalog();
    this.changed();
  }
  /** Lifecycle from EntryAbility. Only the explicit text policy may preserve an in-flight reply. */
  canConfirmTool(id:string):boolean {
    return this.isForeground && this.ports.chats.selectedId===id && this.navigation.screen==='chat' && !this.navigation.drawer;
  }
  mayAlertChat(id:string):boolean{
    if(!this.ready||this.ports.appearance?.snapshot().taskCompletionAlertsEnabled!==true)return false;
    if(!this.isForeground||this.navigation.screen!=='chat'||this.navigation.drawer||
      this.navigation.localPanel||this.navigation.linePages.size||this.navigation.sheet!=='none')return true;
    const selected=this.ports.chats.selectedId;
    return selected!==id&&!!this.ports.chats.get(selected)?.turns.length;
  }
  foreground(value: boolean): void {
    this.isForeground=value;
    this.taskClock.foreground(value);
    this.ports.taskScreen?.foreground(value);
    if(value&&this.finishedUnseen.acknowledge(this.shownConversation()))this.changed();
    if(value)this.ports.network?.resume?.();
    this.ports.desktop?.foreground(value);
    void this.ports.localMcp?.foreground(value).catch(()=>{});
    if(!value)this.chatReader?.cancel();
    this.voice.foreground(value);
    if(value&&this.promptOnForeground){
      const expected=this.promptOnForeground;this.promptOnForeground='';
      if(expected===this.voiceOwner())this.voice.prompt(expected,this.voiceView().preferences.engine);
    }
    if(!value){
      this.titles?.cancel();
      if(this.manualCompaction&&!this.manualCompaction.cancelled&&
        this.compactions?.phase(this.ports.chats.get(this.manualCompaction.id))==='manual'){
        this.manualCompaction.interrupted=true;
      }
      this.compactions?.cancel();
    }
    this.ports.scheduled?.foreground(value);
    if(value&&this.navigation.linePages.snapshot().some(page=>page.name==='EvidenceStorage'))void this.ports.storageCleanup?.refresh();
    if(!value&&this.localSelection.clear())this.changed();
    if(!value)for(const handoff of this.queuedHandoffs.values())handoff.cancelled=true;
    // 正在操作手机的那一轮离开 PANG 也接着做，补的那句要留给它。
    if(!value)for(const id of this.queueStates.keys())if(!this.ports.phone?.holds(id))this.queueState(id,Queue.clearInterruptFlags(this.etaState(id)));
    this.runtime.setForeground(value, this.ports.continueCurrentTextInBackground === true);
    if(!value) { this.pickerSession.cancel(); if(this.navigation.sheet==='models') {this.navigation.sheet='none';this.changed();} }
    this.log('lifecycle', value ? '回到前台' : '进入后台');
    if (!value) this.ports.diagnostics?.flush().catch(() => {});
  }
  crash(message: string): void {
    this.ports.diagnostics?.record('app', '未捕获异常', message, 1200);
    this.ports.diagnostics?.flush().catch(() => {});
  }
  firstDesktopVisit():boolean{
    if(this.desktopVisited)return false;
    this.desktopVisited=true;
    const intro=this.ports.desktopIntro;
    if(!intro)return true;
    try{
      const seen=intro.seen();
      if(typeof seen!=='boolean')throw Error('invalid intro marker');
      if(seen)return false;
    }catch(_){this.log('storage','desktop.intro.read');return true;}
    try{void intro.markSeen().catch(()=>this.log('storage','desktop.intro.write'));}
    catch(_){this.log('storage','desktop.intro.write');}
    return true;
  }
  log(area: DiagnosticArea, stage: string, detail = ''): void { this.ports.diagnostics?.record(area, stage, detail); }
  openDiagnostics(): void { this.navigate('diagnostics'); void this.refreshEnvironment(); }
  openPhoneOps(): void { this.navigate('phoneOps'); }
  diagnosticReport(): string { return diagnosticReport(this.environment, this.ports.diagnostics?.events() || [], Date.now()); }
  clearDiagnostics(): void { this.ports.diagnostics?.clear(); this.changed(); }
  private diagnosticView(): DiagnosticView {
    if (this.navigation.screen !== 'diagnostics') return { facts: [], lines: [], total: 0 };
    const events = this.ports.diagnostics?.events() || [];
    return { facts: environmentFacts(this.environment), lines: events.slice(-200).reverse().map(formatEvent), total: events.length };
  }
  private async refreshEnvironment(): Promise<void> {
    if (!this.ports.environment) return;
    const environment = this.ports.environment;
    try { this.environment = await environment(); }
    catch (e) { this.log('app', '读取设备信息失败', e instanceof Error ? e.message : ''); }
    this.changed();
  }
  async deleteProvider(): Promise<void> { if (await this.editor.remove()) this.navigation.providersAfterDelete(); this.changed(); }
}
