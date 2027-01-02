// Test package only. A settings callback and a refused request must travel
// through the normal health refresh and the stored scheduled-task edit.
import { SampleSearch } from './SampleSearch';
import { TrialTaskStorage } from './TrialTaskStorage';
import { common, Want } from '@kit.AbilityKit';
import { fileIo as fs } from '@kit.CoreFileKit';

export class TrialTaskServices {
  private static scenario: string = '';
  private static witness: string = '';
  private static granted: boolean = false;

  static start(context: common.UIAbilityContext, want: Want, page: string): void {
    TrialTaskServices.scenario = '';
    SampleSearch.emptyWeather = false;
    if (page !== 'pages/Index' || want.parameters?.pangOld !== undefined ||
      want.parameters?.pangBackupRead !== undefined) return;
    TrialTaskStorage.start(context, want);
    const seed = want.parameters?.pangSeed;
    if (typeof seed !== 'string') return;
    SampleSearch.emptyWeather = seed === 'taskNoSources';
    if (seed === 'taskSettings' || seed === 'taskDenied' || seed === 'taskUpdates') {
      TrialTaskServices.scenario = seed;
      TrialTaskServices.granted = false;
      TrialTaskServices.witness = context.filesDir + '/pang-trial-task-notification';
    }
  }

  static notifications(): boolean {
    return TrialTaskServices.scenario === 'taskSettings' || TrialTaskServices.scenario === 'taskDenied';
  }
  static enabled(): boolean { return TrialTaskServices.granted; }
  static updates(): boolean { return TrialTaskServices.scenario === 'taskUpdates'; }
  private static record(action: string): void {
    const path = TrialTaskServices.witness;
    if (!path || fs.accessSync(path)) throw Error('unexpected notification request');
    const file = fs.openSync(path, fs.OpenMode.READ_WRITE | fs.OpenMode.CREATE | fs.OpenMode.NOFOLLOW);
    try {
      if (fs.writeSync(file.fd, action) !== action.length) throw Error('incomplete notification witness');
    } finally { fs.closeSync(file); }
  }
  static async settings(): Promise<void> {
    if (TrialTaskServices.scenario !== 'taskSettings') throw Error('unexpected notification settings');
    TrialTaskServices.record('settings');
    TrialTaskServices.granted = true;
  }
  static async request(): Promise<void> {
    if (TrialTaskServices.scenario !== 'taskDenied') throw Error('unexpected notification permission');
    TrialTaskServices.record('denied');
    // The system returns, then notificationAccess queries permission again.
    TrialTaskServices.granted = false;
  }
}
