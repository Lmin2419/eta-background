import { operationCancelled } from '../core/operationCancellation';
import { ProjectDirectories } from './ProjectDirectories';
import { RuntimeHealth } from './RuntimeHealth';
import { DesktopNotices } from './DesktopNotices';
import { UsageLedger } from '../core/pang/model/usageLedger';
import { compactUsageCount } from '../core/pang/model/usagePresentation';
import { ChatNetwork } from './pang/ChatNetwork';
import { DesktopIntro } from './DesktopIntro';
import { chatBrowserActions } from '../core/pang/tools/chatBrowserActions';
import { chatSkills } from '../core/pang/tools/chatSkills';
import { UserSkills } from '../core/pang/tools/userSkills';
import { importSkill,SkillCodec } from './ImportSkill';
import { PublicSkillNetwork } from './SkillNetwork';
import { PublicGitHubSkillSource } from '../core/eta/skills/publicGitHubSkillSource';
import { chatSkillInstaller } from '../core/pang/tools/chatSkillInstaller';
import { LocalMcp } from '../core/pang/tools/localMcp';
import { LocalMcpSocket } from './LocalMcpSocket';
import { chatBrowser } from '../core/pang/tools/chatBrowser';
import { panelRenderer, RenderPage } from '../core/eta/web/renderedWeb';
import { BrowserHost } from './BrowserHost';
import { Subagents } from '../core/pang/tools/subagents';
import {VoicePreferencesRepository} from '../core/speech/voicePreferences';
import { utf8Bytes } from './Utf8';
import { ActiveSkills } from '../core/pang/tools/activeSkills';
import { ChatCardPublisher } from '../widget/ChatCardBridge';
import { loadAccountVoices } from './VoiceCatalogDevice';
import { CloudSpeechStore } from '../core/speech/cloudSpeech';
import { CloudVoiceDevice } from './CloudVoiceDevice';
import { HarmonyVoiceDevice } from './VoiceDevice';
import {createDesktopClient} from './DesktopLink';
import { HarmonyAppUpdates } from './AppUpdates';
import {DesktopRegistryDevice} from './DesktopRegistryDevice';
import { ToolSettingsStore } from '../core/pang/tools/toolSettings';
// Harmony adapter for app/src/main/kotlin/io/github/mangi/eta/data/repository/RuntimeConfigRepository.kt @ 3b1794d.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { systemMcpAuthorization } from './McpAuthorization';
import {createEtaMcpRepository,HarmonyMcpTransport} from './EtaMcp';
import {createEtaMemoryRepository} from './EtaMemory';
import { chooseCharacterFile } from './CharacterFiles';
import {createPangLocalRoleRepository} from './PangLocalRoles';
import {createModelPresetRepository} from './pang/model/ModelPresetStore';
import { RuntimePreferencesRepository } from '../core/eta/runtimePreferences';
import { CommunityCatalogRepository } from '../core/eta/communityCatalog';
import { EtaCommunityCatalog } from './EtaCommunityCatalog';
import { i18n } from '@kit.LocalizationKit';
import { PaneDateContext } from '../core/eta/conversationDrawer';
import { ExportLabels } from '../core/eta/conversationMarkdownExporter';
import { SystemNoticeCode } from '../core/eta/model/conversation';
import { EtaAppearance } from './EtaAppearance';
import { HarmonyBackup } from './HarmonyBackup';
import { shareConversationDocument } from './ShareDevice';
import { EtaConversations } from './EtaConversations';
import { bundleManager, common, Want } from '@kit.AbilityKit';
import { util } from '@kit.ArkTS';
import { deviceInfo, systemDateTime } from '@kit.BasicServicesKit';
import { HarmonyHttpTransport } from './ModelHttp';
import { ChatAttachmentStore } from './pang/media/ChatAttachmentStore';
import { WorkspaceFiles } from '../core/pang/tools/workspaceFiles';
import { WorkspaceStore } from './WorkspaceStore';
import { HarmonySystemPort } from './SystemPort';
import { productTools, ApproveTool } from '../core/foundation/productTools';
import { planTools } from '../core/pang/chat/planTool';
import { ChatTools } from '../core/foundation/chatTools';
import { mcpChatTools } from '../core/eta/mcp/mcpChatTools';
import { display, window } from '@kit.ArkUI';
import { ConversationRepository, MAX_ACTIVE_CHAT_RUNS } from '../core/conversations';
import { DraftRepository } from '../core/drafts';
import { ImageStudioPort } from './pang/media/ImageStudioPort';
import { ImageStudio } from '../core/pang/media/imageGen';
import { isChatImage } from '../core/pang/media/attachmentKeys';
import { PersonalReminders, reminderTools } from '../core/pang/tasks/personalReminders';
import { ScheduledReminder } from './ScheduledReminder';
import { createPhoneWork } from './PhonePlatform';
import { TaskEvidence } from '../core/pang/tasks/taskEvidence';
import { TaskEvidenceDevice } from './TaskEvidenceDevice';
import { SavedTasks } from '../core/pang/tasks/savedTasks';
import { storageCleanup } from './TaskStorageDevice';
import { ScheduledEnvironment } from './ScheduledEnvironment';
import { ScheduledTasks, ScheduledTask, textTaskRunner } from '../core/pang/tasks/scheduledTasks';
import { PANG_CATALOG_REVISION } from '../core/eta/officialModelCatalog';
import { ProfileRepository } from '../core/profiles';
import { TaskScreen } from '../core/pang/tasks/taskScreen';
import { ChatNotifications } from '../core/notices/chatNotifications';
import { ChatNoticeDriver } from './ChatNoticeDriver';
import { TaskLedger } from '../core/runtime';
import { FoundationController, FoundationDependencies } from '../core/foundation/controller';
import { RuntimeDatabase, DatabaseConversationStorage, DatabaseDocumentStorage, DatabaseProfileStorage } from './RuntimeStorage';
import { AssetSecretStorage } from './ProfileStore';
import { createProductChatTransport, prepareProductChat, recordProductChatStage } from './ChatProduct';
import { HttpTransport } from '../core/model';
import { DiagnosticEnvironment, DiagnosticLog, DiagnosticTransport, emptyEnvironment } from '../core/diagnostics';

/** A small platform seam: database, secure keys and HTTP. No legacy GUI/background/extension startup. */
export class FoundationHost {
  private static instance: FoundationHost | undefined;
  static get(context: common.UIAbilityContext): FoundationHost {
    if (!FoundationHost.instance) FoundationHost.instance = new FoundationHost(context);
    return FoundationHost.instance;
  }
  readonly controller: FoundationController;
  readonly appearance:EtaAppearance;
  private loaded = false;
  private loading: Promise<void> | undefined;
  private ledger: TaskLedger;
  private runtimePreferences:RuntimePreferencesRepository;
  private context: common.UIAbilityContext;
  readonly diagnostics: DiagnosticLog;
  constructor(context: common.UIAbilityContext) {
    this.context = context;
    this.appearance=new EtaAppearance(context,()=>this.controller?.changed(),(step:string)=>this.diagnostics?.record('app',step,''));
    const db = new RuntimeDatabase(context);
    const diagnostics = new DiagnosticLog(new DatabaseDocumentStorage(db, 'diagnostics'));
    const logToolNetwork=(stage:string):void=>diagnostics.record('http',stage,'');
    this.diagnostics = diagnostics;
    const uuid = (): string => util.generateRandomUUID();
    const chats = new ConversationRepository(new DatabaseConversationStorage(db, context.filesDir), uuid, Date.now, (): void => { this.controller?.changed(); }, MAX_ACTIVE_CHAT_RUNS);
    const profiles = new ProfileRepository(new DatabaseProfileStorage(db, context.filesDir), new AssetSecretStorage(), uuid);
    this.runtimePreferences=new RuntimePreferencesRepository(new DatabaseDocumentStorage(db,'eta_runtime_preferences'),()=>this.controller?.changed());
    const drafts = new DraftRepository(new DatabaseDocumentStorage(db, 'drafts'));
    this.ledger = new TaskLedger(new DatabaseDocumentStorage(db, 'tasks'), uuid);
    const etaConversations=new EtaConversations(context);
    const mcp = createEtaMcpRepository(db,systemMcpAuthorization(context));
    const files = new WorkspaceStore(context.filesDir);
    const taskLog=(stage:string):void=>diagnostics.record('app',stage,'');
    const taskScreen=new TaskScreen(new DatabaseDocumentStorage(db,'task_keep_screen_mode'),
      (enabled:boolean)=>this.appearance.keepScreenOn(enabled),taskLog);
    const chatNotifications=new ChatNotifications(this.ledger,new DatabaseDocumentStorage(db,'chat_notice_enabled'),
      new ChatNoticeDriver(()=>context,(id:string)=>chats.get(id)?.title||'',(id:string)=>this.controller?.mayAlertChat(id)===true),()=>this.controller?.changed(),
      new DatabaseDocumentStorage(db,'task_visibility'),taskLog);
    const toolSettings=new ToolSettingsStore(new DatabaseDocumentStorage(db,'tools_settings'),new AssetSecretStorage(),uuid,profiles);
    const attachments=new ChatAttachmentStore(context,(stage:string)=>diagnostics.record('storage',stage,''));
    const evidence=new TaskEvidence(new DatabaseDocumentStorage(db,'task_evidence'),new TaskEvidenceDevice(context),uuid);
    const images=new ImageStudio(new DatabaseDocumentStorage(db,'pang_image_studio'),new AssetSecretStorage(),new ImageStudioPort(context),uuid,profiles);
    const alarms=new ScheduledReminder(context);
    const reminders=new PersonalReminders(alarms);
    const approveFor=async(id:string,label:string,args:Object):Promise<boolean>=>{
      const visible=():boolean=>this.controller.canConfirmTool(id);
      if(!visible())return false;
      try {
        const prompt=(await window.getLastWindow(context)).getUIContext().getPromptAction();
        if(!visible())return false;
        const result=await prompt.showDialog({title:label,message:JSON.stringify(args,null,2),
          buttons:[{text:$r('app.string.action_cancel'),color:$r('app.color.miuix_on_surface')},
            {text:$r('app.string.action_confirm'),color:$r('app.color.miuix_primary')}]});
        return result.index===1 && visible();
      } catch (_) {return false;}
    };
    const cloudSpeech=new CloudSpeechStore(new DatabaseDocumentStorage(db,'speech_account'),new AssetSecretStorage(),uuid,profiles,loadAccountVoices);
    const cloudVoice=new CloudVoiceDevice(context,cloudSpeech,new DatabaseDocumentStorage(db,'speech_oss_cleanup'),uuid,diagnostics);
    const userSkills=new UserSkills(new DatabaseDocumentStorage(db,'user_skills'),()=>importSkill(context),stage=>diagnostics.record('app',stage,'Skill'),
      new DatabaseDocumentStorage(db,'user_skills_recovery'));
    const activeSkills=new ActiveSkills(new DatabaseDocumentStorage(db,'active_skills'),utf8Bytes);
    const phone=createPhoneWork(context,db,()=>toolSettings.snapshot().disabled);
    const dependencies: FoundationDependencies = {
      phone,
      usageLedger:new UsageLedger((key:string)=>new DatabaseDocumentStorage(db,key),async(total:number)=>{
        const prompt=(await window.getLastWindow(context)).getUIContext().getPromptAction();
        const lang=context.resourceManager.getStringSync($r('app.string.pang_local_diag_locale').id);
        const amount=compactUsageCount(total,lang)??String(total);
        prompt.showToast({message:$r('app.string.usage_alert_toast',amount),duration:3500});
      },(stage:string)=>this.controller?.log('chat',stage)),
      claimStartupCrash:()=>RuntimeHealth.claimStartupCrash(),
      network:new ChatNetwork(),
      approveMemory:approveFor,
      reminders,
      cloudSpeech,voice:new HarmonyVoiceDevice(context,cloudVoice),
      voicePreferences:new VoicePreferencesRepository(new DatabaseDocumentStorage(db,'speech_preferences')),
      desktopIntro:new DesktopIntro(context),
      desktop:createDesktopClient(new DesktopNotices(context,new DatabaseDocumentStorage(db,'desktop_link_options'),diagnostics),new DesktopRegistryDevice(context)),
      localMcp:new LocalMcp(new DatabaseDocumentStorage(db,'mcp_local'),new AssetSecretStorage(),uuid,
        new LocalMcpSocket(logToolNetwork),()=>new HarmonySystemPort(()=>context,()=>true).status(),Date.now,()=>toolSettings.disabledTools()),
      subagents:new Subagents(new DatabaseDocumentStorage(db,'subagent_sessions'),(step:string)=>diagnostics.record('storage','subagent.'+step)),
      userSkills,activeSkills,
      savedTasks:new SavedTasks(new DatabaseDocumentStorage(db,'task_templates'),uuid),
      evidence,storageCleanup:storageCleanup(context,images,diagnostics,evidence),
      scheduled:new ScheduledTasks(new DatabaseDocumentStorage(db,'pang_scheduled_tasks'),uuid,
        textTaskRunner(profiles,():HttpTransport=>new HarmonyHttpTransport(logToolNetwork),{
          preferences:()=>this.runtimePreferences.snapshot(),
          tools:async(task:ScheduledTask):Promise<ChatTools>=>{
            const deny:ApproveTool=async()=>false;
            const remote:ChatTools[]=task.mcpTools?[await mcpChatTools(mcp,()=>new HarmonyMcpTransport(),deny)]:[];
            return productTools(new HarmonyHttpTransport(logToolNetwork),new HarmonySystemPort(()=>context,()=>false),files,deny,remote,await toolSettings.resolvedRuntime());
          }
        }),alarms,Date.now,new ScheduledEnvironment(context,chats,diagnostics)),
      workspace:new WorkspaceFiles(files,{
        importFiles:()=>files.importFiles(context),
        exportFile:(name:string)=>files.exportFile(context,name)
      }),
      appUpdates:new HarmonyAppUpdates(logToolNetwork),toolSettings,
      taskScreen,chatNotifications,
      attachments,images,pickCharacterFile:()=>chooseCharacterFile(context),
      chatTools:async (id:string):Promise<ChatTools>=>{
        const visible = ():boolean=>this.controller.canConfirmTool(id);
        const approve:ApproveTool = async (label:string,args:Object):Promise<boolean>=>approveFor(id,label,args);
        const remote=await mcpChatTools(mcp,()=>new HarmonyMcpTransport(),approve);
        const extra:ChatTools[]=[planTools(),remote,chatSkills(activeSkills,userSkills)];
        if(activeSkills.snapshot().includes('skill-installer')){
          extra.push(chatSkillInstaller(activeSkills,userSkills,new PublicGitHubSkillSource(new PublicSkillNetwork(logToolNetwork)),
            new SkillCodec(),approve,visible));
        }
        extra.push(images.tools(id,():string=>{
          const turns=chats.get(id)?.turns;
          return turns?.length?turns[turns.length-1].id:'';
        },approve,visible,async():Promise<string>=>{
          const turns=chats.get(id)?.turns||[];
          for(let i=turns.length-1;i>=0;i--){
            if(turns[i].waitingNetwork)continue;
            const photos=(turns[i].attachments||[]).filter((key:string)=>isChatImage(key));
            if(photos.length)return (await attachments.read(id,photos[photos.length-1],0,0,4*1024*1024)).image||'';
          }
          return '';
        }));
        extra.push(reminderTools(reminders,approve,visible,toolSettings.snapshot().disabled));
        let render:RenderPage|undefined;
        const host=BrowserHost.current;
        if(host&&host.owner===id&&this.controller.browserAvailable(id)){
          host.setVisibleCheck(()=>this.controller.browserAvailable(id));
          const available=():boolean=>host.ready()&&host.owner===id&&this.controller.browserAvailable(id);
          const companion=chatBrowser(host.tools,available,approve);
          extra.push(host.receipts.observe(companion,available));
          extra.push(host.receipts.observe(chatBrowserActions(host.tools,companion,available,approve,():string=>host.controller.getUrl()),available));
          render=panelRenderer({
            available:available,currentUrl:():string=>host.controller.getUrl(),
            approve:(url:string):Promise<boolean>=>approve('读取本次聊天已打开网页的动态正文',{url:url}),
            script:(code:string):Promise<string>=>host.script(code)
          });
        }
        const tools=productTools(new HarmonyHttpTransport(logToolNetwork),new HarmonySystemPort(()=>context,visible),files,approve,extra,await toolSettings.resolvedRuntime(),render);
        return evidence.attach(tools,id,()=>this.controller.runtime.activity(id)?.id||'',()=>images.snapshot().gallery,
          ()=>this.controller.log('ui','task.evidence.store'));
      },
      mcp,mcpTransport:()=>new HarmonyMcpTransport(),
      memory:createEtaMemoryRepository(db),localRoles:createPangLocalRoleRepository(db,uuid),modelPresets:createModelPresetRepository(db,uuid),
      communityCatalog:new CommunityCatalogRepository(new EtaCommunityCatalog(context,db),Date.now,
        (stage:string,detail:string)=>diagnostics.record(stage==='catalog.online.fetch'?'http':'storage',stage,detail)),
      language:():string=>i18n.System.getAppPreferredLanguage(),
      setLanguage:(language:string):void=>{i18n.System.setAppPreferredLanguage(language);if(language!=='default')context.getApplicationContext().setLanguage(language);},
      exportName:(title:string):string=>etaConversations.fileName(title),
      chatText:(name:string):string=>context.resourceManager.getStringByNameSync(name),
      paneDate:():PaneDateContext=>etaConversations.dateContext(),exportLabels:():ExportLabels=>etaConversations.labels(),
      noticeSearch:(query:string):SystemNoticeCode[]=>etaConversations.noticeSearch(query),
      backup:new HarmonyBackup(context,db),
      shareMarkdown:(name:string,markdown:string):Promise<void>=>shareConversationDocument(context,name,markdown),
      exportMarkdown:(name:string,markdown:string):Promise<boolean>=>etaConversations.exportMarkdown(name,markdown),
      projectDirectory:new ProjectDirectories(context,diagnostics),
      chats, profiles, drafts, uuid, diagnostics,runtimePreferences:this.runtimePreferences,appearance:this.appearance.repository,
      continueCurrentTextInBackground:true,
      elapsed: ():number => systemDateTime.getUptime(systemDateTime.TimeType.STARTUP),
      titleTransport: ():HttpTransport => createProductChatTransport(),
      transport: (): HttpTransport => new DiagnosticTransport(createProductChatTransport(), diagnostics),
      load: (): Promise<void> => this.load(chats, profiles, drafts),
      environment: (): Promise<DiagnosticEnvironment> => this.environment()
    };
    this.controller = new FoundationController(dependencies);
    const refreshScreen=():void=>taskScreen.active(this.controller.runtime.active(),dependencies.scheduled?.running===true);
    dependencies.scheduled?.observe(refreshScreen);
    const widgets=new ChatCardPublisher(context);
    this.controller.subscribe(()=>{
      refreshScreen();
      if(this.loaded)widgets.refresh(chats,id=>this.controller.runtime.active(id),
        !!dependencies.voicePreferences?.ready&&!!dependencies.voicePreferences?.snapshot().recognition&&
          (dependencies.voicePreferences?.snapshot().engine==='system'?!!dependencies.voice?.available:!!dependencies.voice?.cloudAvailable),
        profiles.document.profiles.some(profile=>profile.isEnabled!==false&&!!profile.model.trim()&&!!profile.baseUrl.trim()),
        this.controller.runtime.active());
      if(chatNotifications.enabled)this.controller.runtime.publishProgress(row=>chatNotifications.observe(row));
    });
  }
  private load(chats: ConversationRepository, profiles: ProfileRepository, drafts: DraftRepository): Promise<void> {
    if (this.loaded) return Promise.resolve();
    if (!this.loading) this.loading = (async (): Promise<void> => {
      // The diagnostic log never throws; a broken log must not block the chat data.
      recordProductChatStage('LOAD_START');
      await this.diagnostics.load(); recordProductChatStage('DIAGNOSTICS_READY');
      this.controller.ports.desktop?.restoreSavedLink();
      await this.runtimePreferences.load();
      try{await this.controller.ports.toolSettings?.load();}
      catch(error){if(!operationCancelled(error))this.diagnostics.record('app','tools.settings.load','');}
      recordProductChatStage('PREFERENCES_READY');
      try{await this.controller.ports.localMcp?.load();}catch(_){this.diagnostics.record('app','启动本地 MCP 失败','');}
      try{await this.controller.ports.subagents?.load();}catch(error){if(!operationCancelled(error))this.diagnostics.record('app','恢复分身失败','');}
      try{await this.controller.ports.userSkills?.load();}catch(_){this.diagnostics.record('app','恢复用户技能失败','');}
      try{await this.controller.ports.activeSkills?.load();}catch(_){this.diagnostics.record('app','恢复技能失败','');}
      await profiles.load(); recordProductChatStage('PROFILES_READY');
      await profiles.ensureBuiltInsMerged(PANG_CATALOG_REVISION); recordProductChatStage('CATALOG_READY');
      await chats.load(); recordProductChatStage('CONVERSATIONS_READY');
      await prepareProductChat(profiles,chats); recordProductChatStage('FIXTURE_PREPARED');
      await drafts.load(); recordProductChatStage('DRAFTS_READY');
      await this.ledger.load(); recordProductChatStage('LEDGER_READY');
      await this.controller.ports.chatNotifications?.load().catch(()=>{this.diagnostics.record('app','读取任务通知设置失败','');}); this.loaded = true;
      recordProductChatStage('LOAD_OK');
    })().catch((error: Error): never => { this.loading = undefined; recordProductChatStage('LOAD_FAILED'); this.diagnostics.record('storage', '载入数据失败', error.message); throw error; });
    return this.loading;
  }
  /** Each probe is independent: one unavailable system field must not hide the others. */
  async environment(): Promise<DiagnosticEnvironment> {
    const env: DiagnosticEnvironment = emptyEnvironment();
    try {
      const info = await bundleManager.getBundleInfoForSelf(bundleManager.BundleFlag.GET_BUNDLE_INFO_DEFAULT);
      env.appVersion = info.versionName; env.versionCode = String(info.versionCode);
    } catch (e) { this.diagnostics.record('app', '读取应用版本失败', (e as Error).message); }
    try {
      env.device = deviceInfo.marketName + '（' + deviceInfo.productModel + '）';
      env.os = deviceInfo.osFullName + ' · ' + deviceInfo.displayVersion;
      env.api = String(deviceInfo.sdkApiVersion);
    } catch (e) { this.diagnostics.record('app', '读取系统信息失败', (e as Error).message); }
    try {
      const screen = display.getDefaultDisplaySync();
      env.display = screen.width + '×' + screen.height + ' px · 密度 ' + screen.densityPixels.toFixed(2);
    } catch (e) { this.diagnostics.record('app', '读取屏幕信息失败', (e as Error).message); }
    try {
      if (!display.isFoldable()) env.fold = '不可折叠';
      else {
        const status = display.getFoldStatus();
        env.fold = status === display.FoldStatus.FOLD_STATUS_EXPANDED ? '展开'
          : status === display.FoldStatus.FOLD_STATUS_FOLDED ? '折叠'
          : status === display.FoldStatus.FOLD_STATUS_HALF_FOLDED ? '半折叠' : '其他（' + status + '）';
      }
    } catch (e) { this.diagnostics.record('app', '读取折叠状态失败', (e as Error).message); }
    try {
      const scale = this.context.config.fontSizeScale;
      env.fontScale = scale === undefined ? '' : String(scale);
    } catch (e) { this.diagnostics.record('app', '读取字体缩放失败', (e as Error).message); }
    return env;
  }
  async route(want: Want): Promise<void> {
    await this.controller.initialize();
    if(want.parameters?.openDesktopSessions===true){this.controller.openLinePage('DesktopSessions');return;}
    const session=want.parameters?.openDesktopSession;
    if(typeof session==='string'&&session){
      this.controller.openLinePage('DesktopSessions');
      const row=this.controller.ports.desktop?.snapshot().rows.find(item=>item.id===session&&!item.subagent);
      if(row)this.controller.openLinePage('DesktopChat',row.id);
      return;
    }
    const id = want.parameters?.runId, token = want.parameters?.taskToken;
    if (typeof id === 'string' && typeof token === 'string') {
      const task = this.ledger.validAction(id, token);
      if (task) {
        if (want.parameters?.taskAction==='stop') {
          const runtime=this.controller.runtime;
          const active=runtime.activity(task.conversationId);
          if(active?.active)this.controller.ports.chatNotifications?.stop(task,active.id,()=>runtime.stop(task.conversationId));
        }
        await this.controller.notificationConversation(task.conversationId);
      }
      return;
    }
    // Invalid or partial notification tokens do not redirect to an unrelated conversation.
    if (id !== undefined || token !== undefined) return;
    if(want.parameters?.openSchedules===true){this.controller.openLinePage('ScheduledTasks');return;}
    this.controller.navigate('chat');
  }
}
