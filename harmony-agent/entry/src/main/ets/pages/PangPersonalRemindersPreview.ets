// A closed, synthetic platform adapter for the own-app Previewer only.
// Keep the service alive across page recreation. FoundationPreview has no reminders.
import { PersonalReminder, PersonalReminderPort, PersonalReminders } from '../core/pang/tasks/personalReminders';
import { SettingsAccessPort } from '../core/pang/shell/permissionStatus';
import { previewController } from '../core/foundation/previewFixture';
import { preparePreviewNotices } from '../core/foundation/previewNotices';
import { ShellState, emptyShellState } from '../core/foundation/controller';
import { AgentAppShell } from '../ui/eta/navigation/AgentAppShell';
import { registerEtaFonts } from '../platform/EtaFonts';

// This actor emulates only system replies. Permission rows, state transitions,
// retries, returning to the page and navigation still use the app itself.
class PreviewSettingsAccess implements SettingsAccessPort {
  private grant:number=-1;
  private notices:boolean=false;
  notifications():boolean{return this.notices;}
  microphone():number{return this.grant;}
  async requestMicrophone():Promise<number[]>{return [-1];}
  async openMicrophone():Promise<number[]>{this.grant=0;return [this.grant];}
  async openNotifications():Promise<void>{this.notices=!this.notices;}
}

class PreviewReminderPort implements PersonalReminderPort {
  private rows = new Map<number, PersonalReminder>();
  private nextId: number = 0;
  async list(): Promise<PersonalReminder[]> { return Array.from(this.rows.values()); }
  async create(when: number, title: string): Promise<number> {
    const id = ++this.nextId;
    this.rows.set(id, { id, title, when });
    return id;
  }
  async cancel(id: number): Promise<void> {
    if (!this.rows.delete(id)) throw Error('MISSING_REMINDER');
  }
}

@Entry
@Component
struct PangPersonalRemindersPreview {
  @State private state: ShellState = emptyShellState();
  private controller = previewController();
  private unsubscribe: (() => void) | undefined;
  aboutToAppear(): void {
    registerEtaFonts(this.getUIContext());
    AppStorage.setOrCreate('darkTheme', false);
    this.controller.ports.settingsAccess = new PreviewSettingsAccess();
    this.controller.ports.reminders = new PersonalReminders(new PreviewReminderPort());
    this.unsubscribe = this.controller.subscribe((): void => { this.state = this.controller.snapshot(); });
    void preparePreviewNotices(this.controller).then(() => this.controller.initialize());
  }
  aboutToDisappear(): void { this.unsubscribe?.(); }
  onBackPress(): boolean { return this.controller.back(); }
  build() {
    Column() {
      AgentAppShell({ state: this.state, keyboardVisible: false, preview: true, controller: this.controller })
    }.width('100%').height('100%')
  }
}
