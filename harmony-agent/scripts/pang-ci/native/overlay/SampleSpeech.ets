// Disposable emulator build only. Report device callbacks without a microphone,
// speaker, model transport, credentials, navigation, or access to app state.
import { common } from '@kit.AbilityKit';
import { VoiceStatus } from '../core/speech/voiceSession';
import { SpeechService } from '../../../emulator/ets/platform/SpeechService';

export class SampleSpeech extends SpeechService {
  private attempts: number = 0;
  private input?: VoiceStatus;
  private output?: VoiceStatus;
  private paused: boolean = false;

  async start(_context: common.UIAbilityContext, result: (text: string) => void, status: VoiceStatus): Promise<void> {
    this.cancel();
    this.attempts++;
    if (this.attempts === 1) {
      status('示例识别服务暂不可用', 'failed');
      return;
    }
    this.input = status;
    // The local model server already streams this last example slowly enough
    // to let the user interrupt it while the real response is still pending.
    result(this.attempts === 2 ? 'voice fixture' : 'local task fixture');
  }

  async finish(): Promise<void> {
    const callback = this.input;
    this.input = undefined;
    callback?.('', 'completed');
  }

  cancel(): void { this.input = undefined; }

  async speak(text: string, status: VoiceStatus, speed: number = 1): Promise<void> {
    if (!text.trim() || !Number.isFinite(speed) || speed <= 0) throw Error('Invalid speech sample');
    this.output = status;
    this.paused = false;
    status('', 'started');
  }

  pauseSpeech(): void { this.paused = !!this.output; }

  resumeSpeech(): void {
    if (!this.paused) return;
    this.paused = false;
    this.output?.('', 'started');
  }

  stopSpeaking(): void { this.output = undefined; this.paused = false; }
}
