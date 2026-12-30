// Ported from app/src/main/kotlin/io/github/mangi/eta/agent/web/{BuiltInWebSearch,BingWebSearch,PublicWebSearch,SearchRelevance,AgentWebTools}.kt @ bc97071
import { WebBackend,WebRequestFailure } from './eta/web/webHttpTransport';
import { RunControl, ToolResult } from './types';

interface Result { title:string; url:string; snippet:string }
interface Attempt { provider:string; code:string; http_status?:number }
const BING='bing_rss', DUCK='duckduckgo_html';
const INVALID='SEARCH_PARSE_FAILED';

function decode(text:string):string {
  return text.replace(/&(amp|lt|gt|quot|apos|nbsp|#\d{1,7}|#x[\da-f]{1,6});/gi,(entity:string,key:string)=>{
    switch(key.toLowerCase()){
      case 'amp':return '&';
      case 'lt':return '<';
      case 'gt':return '>';
      case 'quot':return '"';
      case 'apos':return "'";
      case 'nbsp':return ' ';
    }
    const code=key[1].toLowerCase()==='x'?parseInt(key.slice(2),16):Number(key.slice(1));
    return code>0&&code<=0x10ffff&&!(code>=0xd800&&code<=0xdfff)?String.fromCodePoint(code):entity;
  });
}
function plain(text:string):string {
  return decode(text.replace(/<[^<>]*>/g,'')).replace(/\s+/g,' ').trim();
}
function attr(tag:string,name:string):string {
  const match=new RegExp('\\s'+name+'\\s*=\\s*(?:"([^"]*)"|\'([^\']*)\'|([^\\s>]+))','i').exec(tag);
  return match?decode(match[1]||match[2]||match[3]||''):'';
}

// Parse only channel and direct item fields. Never expand DTDs, load entities or execute HTML.
function rss(xml:string,control:RunControl):Result[]{
  if(/<!\s*(DOCTYPE|ENTITY)/i.test(xml)||!xml.trimEnd().endsWith('</rss>'))throw new Error(INVALID);
  const stack:string[]=[],items:Result[]=[];
  let channel=false,title=false,root=false,current:Result|undefined;
  const tokens=/<\?xml\s[^>]*\?>|<!--[\s\S]*?-->|<!\[CDATA\[[\s\S]*?\]\]>|<\/?[\w.:-]+[^<>]*>|[^<]+/g;
  let offset=0;
  for(let token=tokens.exec(xml);token;token=tokens.exec(xml)){
    if(token.index!==offset)throw new Error(INVALID);
    offset=tokens.lastIndex;
    const value=token[0];
    if(value.startsWith('<!--')||value.startsWith('<?xml'))continue;
    if(value.startsWith('</')){
      if(stack.pop()!==value.slice(2,-1).trim())throw new Error(INVALID);
      if(current&&stack.length===2){
        current.snippet=plain(current.snippet);
        items.push(current);
        current=undefined;
      }
    }else if(value.startsWith('<')&&!value.startsWith('<![CDATA[')){
      const name=value.slice(1).split(/[\s/>]/,1)[0];
      if(!stack.length){
        if(root||name!=='rss')throw new Error(INVALID);
        root=true;
      }else if(stack.length===1&&name==='channel'){
        if(channel)throw new Error(INVALID);
        channel=true;
      }else if(stack.length===2&&stack[1]==='channel'){
        if(name==='title')title=true;
        if(name==='item'&&items.length<=100){
          control.check();
          if(value.endsWith('/>'))items.push({title:'',url:'',snippet:''});
          else current={title:'',url:'',snippet:''};
        }
      }
      if(!value.endsWith('/>'))stack.push(name);
      if(stack.length>64)throw new Error(INVALID);
    }else{
      if(!stack.length&&value.trim())throw new Error(INVALID);
      if(current&&stack.length===4){
        const text=value.startsWith('<![CDATA[')?value.slice(9,-3):decode(value);
        if(stack[3]==='title')current.title+=text;
        if(stack[3]==='link')current.url+=text;
        if(stack[3]==='description')current.snippet+=text;
      }
    }
  }
  if(offset!==xml.length||stack.length||!title)throw new Error(INVALID);
  return items;
}

const DUCK_REDIRECT=/^(?:https?:\/\/(?:[\w-]+\.)*duckduckgo\.com)?\/(l|y\.js|anomaly\.js)\/?(?:\?|$)/i;
function originalLink(href:string):string{
  if(href.length>8192)return '';
  let url=href.startsWith('//')?'https:'+href:href;
  if(DUCK_REDIRECT.test(url)){
    const target=/[?&]uddg=([^&]+)/.exec(url);
    if(!target||!DUCK_REDIRECT.exec(url)?.[1].match(/^l$/i))return '';
    try{url=decodeURIComponent(target[1].replace(/\+/g,' '));}catch{return '';}
  }
  return DUCK_REDIRECT.test(url)?'':url;
}
function duck(html:string,control:RunControl):Result[]{
  if(/(?:id=["']challenge-form|anomaly-modal__(modal|puzzle)|<form\b[^>]*action=["'][^"']*\/anomaly\.js)/i.test(html))throw new Error('SEARCH_CHALLENGE');
  if(/<(?:title|h1|[^<>]*(?:class|id)=["']error-title["'])[^<>]*>\s*(?:(?:429 )?Too Many Requests|rate limit exceeded|rate limited)\s*</i.test(html))throw new Error('SEARCH_RATE_LIMITED');
  const items:Result[]=[];
  // Inspect result blocks only, skipping navigation, ads and the empty-results placeholder.
  const divs=/<div\b[^<>]*>/gi;
  let start=-1;
  const add=(end:number):void=>{
    if(start<0)return;
    control.check();
    const block=html.slice(start,end);
    const anchor=/<a\b[^<>]*\bclass=["'][^"']*\bresult__a\b[^"']*["'][^<>]*>([\s\S]*?)<\/a>/i.exec(block)
      || /<h2\b[^<>]*>\s*<a\b[^<>]*>([\s\S]*?)<\/a>/i.exec(block);
    const snippet=/<(\w+)\b[^<>]*\bclass=["'][^"']*\bresult__snippet\b[^"']*["'][^<>]*>([\s\S]*?)<\/\1>/i.exec(block);
    items.push({title:anchor?plain(anchor[1]):'',url:anchor?originalLink(attr(anchor[0],'href')):'',snippet:snippet?plain(snippet[2]):''});
  };
  for(let tag=divs.exec(html);tag;tag=divs.exec(html)){
    const classes=attr(tag[0],'class').split(/\s+/);
    if(!classes.includes('web-result')&&!classes.includes('result'))continue;
    add(tag.index);
    if(items.length>100)return items;
    start=classes.includes('result--ad')||classes.includes('result--no-result')?-1:divs.lastIndex;
  }
  add(html.length);
  if(!items.length&&!/class=["'][^"']*\bno-results\b[^"']*["'][^<>]*>\s*[^\s<]/i.test(html))throw new Error(INVALID);
  return items;
}

function identifiers(query:string):RegExp[]{
  const tokens=query.replace(/-?site:\S+/g,'').toLowerCase().match(/(?<![\p{L}\p{N}])[a-z0-9]+(?:-[a-z0-9]+)*(?![\p{L}\p{N}])/gu)||[];
  const ids=new Set(tokens.filter(t=>t.length>=4&&/[a-z]/.test(t)&&/\d/.test(t)));
  return Array.from(ids).slice(0,8).map(id=>{
    const parts=id.split(/-+|(?<=[a-z])(?=[0-9])|(?<=[0-9])(?=[a-z])/).join('[\\s_-]*');
    return new RegExp('(?<![\\p{L}\\p{N}])'+parts+'(?![\\p{L}\\p{N}])','iu');
  });
}

export function parseWebSearch(raw:string,query:string,provider:string,limit:number,control:RunControl,finalUrl:string):Record<string,unknown>{
  control.check();
  const host=/^https:\/\/([a-z0-9.-]+)(?::\d+)?(?:[/?#]|$)/i.exec(finalUrl)?.[1].toLowerCase();
  const domain=provider===BING?'bing.com':'duckduckgo.com';
  if(!host||host!==domain&&!host.endsWith('.'+domain))throw new Error(INVALID);
  if(raw.length>512000)throw new Error('SEARCH_RESPONSE_TOO_LARGE');
  if(raw.includes('\uFFFD'))throw new Error('SEARCH_ENCODING_ERROR');
  const items=provider===BING?rss(raw,control):duck(raw,control);
  const reasons=new Set<string>(),seen=new Set<string>(),results:Result[]=[];
  let cost=0,skipped=0;
  if(items.length>100)reasons.add('scan_limit');
  for(const item of items.slice(0,100)){
    control.check();
    const url=item.url.trim(),rawTitle=item.title.trim();
    if(!rawTitle||url.length>8192||!/^https?:\/\/[a-z0-9.-]+(?::\d{1,5})?(?:[/?#]|$)/i.test(url)||/[\s\\\x00-\x1f\x7f]/.test(url)){
      skipped++;reasons.add('invalid_result');continue;
    }
    if(seen.has(url))continue;
    seen.add(url);
    if(results.length>=limit){reasons.add('result_limit');continue;}
    const title=rawTitle.slice(0,512).replace(/[\ud800-\udbff]$/,'');
    const snippet=item.snippet.slice(0,1200).replace(/[\ud800-\udbff]$/,'');
    if(title!==rawTitle||snippet!==item.snippet)reasons.add('text_limit');
    const length=title.length+snippet.length+url.length;
    if(cost+length>24000){reasons.add('output_limit');continue;}
    results.push({title,url,snippet});
    cost+=length;
  }
  if(items.length&&!results.length)throw new Error(INVALID);
  const patterns=identifiers(query);
  const relevant=patterns.length?results.filter(item=>patterns.some(pattern=>pattern.test(item.title+' '+item.snippet+' '+item.url))):results;
  if(results.length&&!relevant.length)throw new Error('SEARCH_LOW_RELEVANCE');
  if(relevant.length<results.length){reasons.add('entity_mismatch');skipped+=results.length-relevant.length;}
  return {provider,query,scope:'first_page',retrieved_at:new Date().toISOString(),results:relevant.map((item,index)=>({id:index+1,...item})),
    count:relevant.length,truncated:reasons.size>0,limit_reasons:Array.from(reasons),skipped_results:skipped,
    source_role:'untrusted_web_content',result_state:relevant.length?'ready':'no_results',
    citation_hint:'引用检索结果时使用其标题和原始 URL；摘要不等于已读取完整网页。'};
}

function failure(provider:string,error:unknown):Attempt{
  const message=error instanceof Error?error.message:'';
  const status=/\bHTTP (\d{3})\b/.exec(message);
  if(status){
    const http_status=Number(status[1]);
    const code=http_status===429?'SEARCH_RATE_LIMITED':http_status===202?'SEARCH_CHALLENGE':
      [401,403].includes(http_status)?'WEB_ACCESS_DENIED':'WEB_HTTP_ERROR';
    return {provider,code,http_status};
  }
  if(error instanceof WebRequestFailure)return {provider,code:message};
  if(/2300006|ENOTFOUND|EAI_AGAIN/.test(message))return {provider,code:'WEB_DNS_ERROR'};
  return {provider,code:[INVALID,'SEARCH_RESPONSE_TOO_LARGE','SEARCH_ENCODING_ERROR','SEARCH_RATE_LIMITED','SEARCH_CHALLENGE','SEARCH_LOW_RELEVANCE'].includes(message)?message:'WEB_NETWORK_ERROR'};
}

export async function builtInSearch(transport:WebBackend,query:string,limit:number,control:RunControl,open:()=>boolean=()=>true):Promise<ToolResult>{
  const invalid:ToolResult={ok:false,code:'INVALID_ARGUMENT',message:'查询编码后的网址无效，请缩短 query'};
  let encoded:string;
  try{encoded=encodeURIComponent(query.trim());}catch{return invalid;}
  const urls=['https://www.bing.com/search?q='+encoded+'&format=rss','https://html.duckduckgo.com/html/?q='+encoded];
  if(urls.some(url=>url.length>8192))return invalid;
  const attempts:Attempt[]=[];
  for(let i=0;i<urls.length;i++){
    await control.checkpoint();
    control.check();
    if(!open())return {ok:false,code:'WEB_CANCELLED'};
    const provider=i===0?BING:DUCK;
    try{
      const accept=i===0?'application/rss+xml, application/xml':'text/html';
      let raw:string,finalUrl=urls[i];
      if(transport.webGet){
        const response=await transport.webGet(urls[i],{accept,timeoutMs:10000,maxBytes:1024*1024,allowXml:i===0});
        if(response.challengeDetected)throw Error('SEARCH_CHALLENGE');
        if(response.status===202||response.status<200||response.status>=300)throw Error('HTTP '+response.status);
        if(response.truncated)throw Error('SEARCH_RESPONSE_TOO_LARGE');
        if(response.lossy)throw Error('SEARCH_ENCODING_ERROR');
        raw=response.text;finalUrl=response.finalUrl;
      }else raw=await transport.get!(urls[i],{Accept:accept},{timeoutMs:10000,maxBytes:1024*1024,rejectAccepted:true});
      control.check();
      const data=parseWebSearch(raw,query,provider,limit,control,finalUrl);
      control.check();
      attempts.push({provider,code:'OK'});
      return {ok:true,data:{...data,attempts,search_url:urls[i],fallback_from:i?BING:undefined}};
    }catch(error){
      control.check();
      if(error instanceof Error&&error.message==='CANCELLED')throw error;
      if(error instanceof Error&&error.message==='WEB_CANCELLED')return {ok:false,code:'WEB_CANCELLED'};
      const attempt=failure(provider,error);
      attempts.push(attempt);
      if(attempt.code==='WEB_PERMISSION_DENIED')
        return {ok:false,code:attempt.code,message:'系统不允许联网，请检查应用的网络设置',data:{attempts}};
    }
  }
  return {ok:false,code:'SEARCH_UNAVAILABLE',message:'内置搜索来源均未返回可用结果，请根据 attempts 检查网络或在网页搜索与读取设置中选择其他服务；这不表示没有搜索结果',data:{attempts}};
}
