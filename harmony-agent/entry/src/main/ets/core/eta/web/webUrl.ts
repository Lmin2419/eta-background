// Ported from agent/web/WebHttpTransport.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
// Harmony keeps its HTTPS-only transport. Result links may also name HTTP pages.
export function webUrl(value:unknown,httpsOnly=true,stripFragment=true):string{
  if(typeof value!=='string'||value.length>8192||/[\\\s\x00-\x1f\x7f-\x9f]/.test(value))throw Error('INVALID_URL');
  const match=/^(https?):\/\/([^/?#]+)/i.exec(value);
  if(!match||httpsOnly&&match[1].toLowerCase()!=='https')throw Error('INVALID_URL');
  if(match[2].includes('@'))throw Error('URL_CREDENTIALS_UNSUPPORTED');
  const host=/^(?:[^:;\[\]<>"]+|\[[a-f0-9:.]+\])(?::(\d+))?$/i.exec(match[2]);
  if(!host||host[1]&&(Number(host[1])<1||Number(host[1])>65535))throw Error('INVALID_URL');
  const url=stripFragment?value.split('#')[0]:value;
  try{if(encodeURI(url).replace(/%25([a-f0-9]{2})/gi,'%$1').length>8192)throw Error('INVALID_URL');}
  catch{throw Error('INVALID_URL');}
  return url;
}
