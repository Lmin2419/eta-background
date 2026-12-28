// Ported from agent/web/WebReadQuality.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import {WebPageDocument} from './webPageContent';

export function webReadProblem(status:number,doc:WebPageDocument,raw:string,challenge=false):string{
  if(challenge)return 'WEB_CHALLENGE';
  if(status===401)return 'WEB_LOGIN_REQUIRED';
  if(status===403)return 'WEB_ACCESS_DENIED';
  if(status===404||status===410)return 'WEB_NOT_FOUND';
  if(status===429)return 'WEB_RATE_LIMITED';
  if(status<200||status>=300)return 'WEB_HTTP_ERROR';
  const body=doc.content.trim();
  if(doc.format==='html'&&body.length<1200){
    const title=(doc.title||'').toLowerCase(),markup=raw.slice(0,512000);
    if(['just a moment...','just a moment','attention required! | cloudflare'].includes(title)||
      /\bid\s*=\s*["']?(?:challenge-running|challenge-stage|cf-challenge-running|challenge-form)\b/i.test(markup)||
      body.length<500&&/<script\b[^>]*\/cdn-cgi\/challenge-platform\//i.test(markup))return 'WEB_CHALLENGE';
    if(/^(404(?:\s*[-:|]?\s*(?:page (?:is )?not found|not found))?|page not found|not found|页面不存在|页面未找到)$/.test(title)||
      /<h1\b[^>]*>\s*(?:404|404 not found|page not found)\s*<\/h1>/i.test(markup))return 'WEB_NOT_FOUND';
    if(/<input\b[^>]*\btype\s*=\s*["']?password\b/i.test(markup)&&/^(sign in|log in|login|登录)(\s*[-|·]\s*.+)?$/.test(title))return 'WEB_LOGIN_REQUIRED';
    if(body.length<120&&/<script\b[^>]*\bsrc\s*=/i.test(markup)&&
      (!body||/\bid\s*=\s*["']?(?:root|app|__next)\b|<app-root\b|<noscript\b[^>]*>[^<]*javascript/i.test(markup)))return 'WEB_JAVASCRIPT_REQUIRED';
  }
  return body?'':'WEB_EMPTY_CONTENT';
}
