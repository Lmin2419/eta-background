// OpenHarmony public SDK target: the Huawei speech engine is unavailable.
// No microphone permission, audio capture, external service, or simulated transcription.
import { common } from '@kit.AbilityKit';

export class SpeechService {
  static readonly supported: boolean = false;

  static foreground(): void {}
  static background(): void {}

  private unavailable(status: (text: string) => void): Error {
    const message = '当前模拟器不支持系统语音服务，请使用文字输入。';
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
