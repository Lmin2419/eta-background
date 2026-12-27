// Adapted from agent/voice/VoiceConversation.kt @ bc97071.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
export const VOICE_SILENCE_MS=8000;
export type VoiceReply='close'|'confirm'|'ask';
export function voiceReply(text:string,interrupted=false):VoiceReply{
  if(interrupted)return 'confirm';
  const phrase=text.trim().replace(/[。！？.!?,，]+$/,'').trim().toLowerCase();
  if(['好了','没事了','沒事了',"that's all",'that’s all','never mind'].includes(phrase))return 'close';
  if(['好','好的','确认','確認','是','同意','可以','行','yes','ok','okay','confirm'].includes(phrase))return 'confirm';
  return 'ask';
}
