import { motionForeground } from '../platform/WindowMotion';
import { chatImagePixels } from '../platform/pang/media/ChatImagePixels';
import { CapsuleScreen } from '../platform/CapsuleScreen';
import { RuntimeHealth } from '../platform/RuntimeHealth';
import { receiveMcpAuthorization } from '../platform/McpAuthorization';
import { StartupGuard } from '../platform/StartupGuard';
// Ported startup/navigation from app/src/main/kotlin/io/github/mangi/eta/ui/app/StartupSplash.kt, AgentAppRoot.kt @ 3b1794d.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { UIAbility, Want, AbilityConstant, Configuration } from '@kit.AbilityKit';
import { window } from '@kit.ArkUI';
import { StartupContentHost } from '../core/eta/startupSplash';
import { launcherIntent } from '../core/pang/shell/chatWidget';
import { isShareAction } from '../core/pang/shell/incomingShare';
import { acceptShare } from '../platform/IncomingShare';
import { TrialPlatform } from '../platform/TrialPlatform';
import { FoundationHost } from '../platform/FoundationHost';
import { LocalDiagnosticExitRuntime } from '../core/diagnostic/localReport';

export default class EntryAbility extends UIAbility {
  private readonly capsuleScreen=new CapsuleScreen();
  private startup: StartupContentHost = new StartupContentHost();
  private receive(want: Want): void {
    if(StartupGuard.blocked)return;
    if(want.uri&&receiveMcpAuthorization(want.uri))return;
    if(isShareAction(want.action)){
      // URI grants may resolve after Index starts loading the normal home screen.
      const controller=FoundationHost.get(this.context).controller;
      controller.preserveStartupConversation();
      acceptShare(this.context,controller,want);
      return;
    }
    const launch=launcherIntent(want.parameters?.pangLaunch),chat=want.parameters?.pangConversation;
    if(launch){
      void FoundationHost.get(this.context).controller.launchFromDesktop(launch,typeof chat==='string'?chat:'').catch(()=>{});
      return;
    }
    if (want.uri === 'harmonyagent://assistant' || want.uri === 'harmonyagent://assistant/') {
      const host=FoundationHost.get(this.context);
      host.controller.preserveStartupConversation();
      void host.route(want).catch(() => {});
    }
  }
  onCreate(want: Want, launch: AbilityConstant.LaunchParam): void {
    TrialPlatform.launched(launch);
    // A registered ErrorObserver suppresses normal OS crash termination.
    // Keep the default OS handling; the next launch supplies its own fixed exit reason.
    LocalDiagnosticExitRuntime.capture(launch.lastExitReason);
    RuntimeHealth.begin(this.context,launch.launchUptime??0);
    const guardAt=RuntimeHealth.time();
    StartupGuard.begin(this.context);
    RuntimeHealth.step('guard',guardAt);
    RuntimeHealth.initialized();
    if(StartupGuard.blocked){
      // The dedicated safe-start page already explains the unexpected exit.
      RuntimeHealth.claimStartupCrash();
      return;
    }
    this.capsuleScreen.start();
    const restored = want.parameters?.etaNavigation;
    StartupGuard.plainLaunch=!want.uri&&!isShareAction(want.action)&&!launcherIntent(want.parameters?.pangLaunch)&&typeof restored!=='string';
    if (!isShareAction(want.action)&&!launcherIntent(want.parameters?.pangLaunch)&&typeof restored === 'string') FoundationHost.get(this.context).controller.restoreNavigation(restored);
    this.receive(want);
  }
  onSaveState(_reason: AbilityConstant.StateType, parameters: Record<string, Object>): AbilityConstant.OnSaveResult {
    if(StartupGuard.blocked)return AbilityConstant.OnSaveResult.ALL_AGREE;
    parameters.etaNavigation = FoundationHost.get(this.context).controller.navigation.eta.saveStack();
    return AbilityConstant.OnSaveResult.ALL_AGREE;
  }
  onDestroy(): void {
    chatImagePixels.clear();
    this.capsuleScreen.close();
    StartupGuard.end();
    this.startup.destroy();
  }
  onNewWant(want: Want, _launch: AbilityConstant.LaunchParam): void { StartupGuard.plainLaunch=false;this.receive(want); }
  onForeground(): void {
    motionForeground(true);
    if(StartupGuard.blocked)return;
    this.capsuleScreen.resume(true);
    FoundationHost.get(this.context).controller.foreground(true); TrialPlatform.foreground(true);
  }
  onBackground(): void {
    motionForeground(false);
    chatImagePixels.clear();
    if(StartupGuard.blocked)return;
    this.capsuleScreen.resume(false);
    const controller = FoundationHost.get(this.context).controller;
    controller.foreground(false); TrialPlatform.foreground(false); void controller.flush();
  }
  onConfigurationUpdate(_configuration:Configuration):void{if(StartupGuard.blocked)return;void FoundationHost.get(this.context).appearance.configurationChanged().catch(()=>{});}
  onWindowStageDestroy():void{
    if(!StartupGuard.blocked)FoundationHost.get(this.context).appearance.detach();
  }
  onWindowStageCreate(stage: window.WindowStage): void { RuntimeHealth.windowStarted();void this.prepare(stage); }
  private async prepare(stage: window.WindowStage): Promise<void> {
    await this.startup.load(async () => {
      if(StartupGuard.blocked){
        // Keep startup services dormant until the user leaves the recovery screen.
        StartupGuard.deferWindow(async():Promise<void>=>{
          const host=FoundationHost.get(this.context);
          try{await host.appearance.prepare(stage);}
          catch(_){host.diagnostics.record('app','recovery.appearance','prepare');}
          try{await host.appearance.afterContent();}
          catch(_){host.diagnostics.record('app','recovery.appearance','apply');}
        });
        return;
      }
      const started=RuntimeHealth.time();
      const host=FoundationHost.get(this.context);
      RuntimeHealth.step('root',started);
      const prepareAt=RuntimeHealth.time();
      try { await host.appearance.prepare(stage); } catch(e) { host.diagnostics.record('app','恢复外观失败',(e as Error).message); }
      RuntimeHealth.step('appearance',prepareAt);
    }, async () => {
      await stage.loadContent('pages/Index');
      if(StartupGuard.blocked)return;
      try { await FoundationHost.get(this.context).appearance.afterContent(); } catch(e) { FoundationHost.get(this.context).controller.crash((e as Error).message); } });
  }
}
