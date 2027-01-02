// OpenHarmony public SDK target: the Huawei speech engine is unavailable.
// No microphone permission, audio capture, external service, or simulated transcription.
import { common } from '@kit.AbilityKit';

export class SpeechService {
  labels?:common.UIAbilityContext;
  static readonly supported: boolean = false;

  static foreground(): void {}
  static background(): void {}

  private unavailable(status: (text: string) => void): Error {
    const message=this.labels?.resourceManager.getStringSync($r('app.string.pang53_system_speech_unavailable').id)||'';
    status(message);
    return new Error(message);
  }

  async start(_context: common.UIAbilityContext, _result: (text: string) => void,
    status: (text: string) => void): Promise<void> {
    throw this.unavailable(status);
  }

  async transcribe(_pcm: Uint8Array, _result: (text: string) => void,
    status: (text: string) => void): Promise<void> {
    throw this.unavailable(status);
  }

  async speak(_text: string, status: (text: string) => void, _speed:number=1): Promise<void> {
    throw this.unavailable(status);
  }

  async finish(): Promise<void> {}
  cancel(): void {}
  pauseSpeech(): void {}
  resumeSpeech(): void {}
  stopSpeaking(): void {}
}
