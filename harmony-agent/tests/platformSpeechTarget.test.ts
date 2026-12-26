import test from 'node:test';
import assert from 'node:assert/strict';
import { existsSync, readFileSync } from 'node:fs';

const entry = new URL('../entry/src/', import.meta.url);
const read = (name: string): string => readFileSync(new URL(name, entry), 'utf8');

test('SpeechService: proprietary engine is confined to a dedicated device target', () => {
  assert.equal(existsSync(new URL('main/ets/platform/SpeechService.ets', entry)), false);
  const device = read('default/ets/platform/SpeechService.ets');
  const emulator = read('emulator/ets/platform/SpeechService.ets');
  assert.match(device, /from '@kit\.CoreSpeechKit'/);
  assert.match(device, /static readonly supported\s*=\s*true/);
  assert.match(emulator, /static readonly supported:\s*boolean\s*=\s*false/);
  assert.doesNotMatch(emulator, /@kit\.(?:CoreSpeechKit|AudioKit)|requestPermissionsFromUser|createAudioCapturer|createEngine/);
  for (const operation of ['start', 'transcribe', 'speak']) {
    assert.match(emulator, new RegExp('async '+operation+'\\([^{}]*\\{\\s*throw this\\.unavailable\\(status\\);'));
  }
  for (const operation of ['foreground', 'background', 'finish', 'cancel', 'pauseSpeech', 'resumeSpeech', 'stopSpeaking']) {
    assert.match(device, new RegExp('\\b'+operation+'\\('));
    assert.match(emulator, new RegExp('\\b'+operation+'\\('));
  }
  assert.match(emulator, /status\(message\)/);
});
