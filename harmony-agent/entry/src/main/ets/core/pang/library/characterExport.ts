// CharacterDetailScreen.kt and CharacterRepository.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
export type CardFormat='png'|'json';

export function characterFileName(name:string,format:CardFormat,fallback:string):string{
  const clean=name.replace(/[\u0000-\u001f\u007f-\u009f\\/:*?"<>|]/g,'_').trim().replace(/\.+$/,'');
  const prefix=clean.slice(0,64).replace(/[\ud800-\udbff]$/,'');
  return (prefix.trim()?prefix:fallback)+'.'+format;
}

export interface CharacterImageSize {width:number;height:number}
export function characterPictureSize(width:number,height:number):CharacterImageSize{
  if(!Number.isSafeInteger(width)||!Number.isSafeInteger(height)||width<=0||height<=0||width*height>64000000)
    throw Error('CARD_INVALID_PNG');
  let sample=1;
  while(Math.floor(Math.max(width,height)/sample)>1024)sample*=2;
  return {width:Math.max(1,Math.floor(width/sample)),height:Math.max(1,Math.floor(height/sample))};
}
