// Disposable native acceptance only. The app still parses every service page,
// saves via its actual speech store, and requests confirmation for form input.
import { VoiceRequest } from '../core/speech/accountVoices';

export function sampleCatalogRequest(request:VoiceRequest):VoiceRequest {
  const root='http://10.0.2.2:18080/sample-voices/';
  const gemini='https://generativelanguage.googleapis.com/v1beta/voices';
  // Only these fixed examples can reach the loopback server. Never forward
  // the host, headers, or body from the incoming request.
  if (request.url==='https://api.minimax.cn/v1/get_voice'&&request.post==='{"voice_type":"all"}'&&
      request.headers['Authorization']==='Bearer sample') {
    return {url:root+'minimax',headers:{'Content-Type':'application/json'},post:'{"voice_type":"all"}'};
  }
  if (request.post===undefined&&request.headers['x-goog-api-key']==='exampleonly') {
    if (request.url===gemini) return {url:root+'first',headers:{}};
    if (request.url===gemini+'?pageToken=more') return {url:root+'more',headers:{}};
    if (request.url==='https://empty.example/v1beta/voices') return {url:root+'empty',headers:{}};
    if (request.url==='https://denied.example/v1beta/voices') return {url:root+'denied',headers:{}};
  }
  throw Error('Unexpected sample voice request');
}

// A single plain input on the local blank page. No network, frames, page
// permissions, passwords or prebuilt receipts. ArkWeb reads its actual DOM.
export const receiptPage = `(()=>{
  if (location.href!=='about:blank'||document.body.childElementCount!==0) throw Error('Expected empty page');
  const field=document.createElement('input');
  field.type='text';
  field.inputMode='none';
  field.setAttribute('aria-label','Sample note');
  document.body.appendChild(field);
})();`;

// The two reserved .example origins live entirely inside the acceptance
// WebView. A second visit, a redirect, or returning from history is not a
// reload. Only the browser's own navigation timing can trigger the change.
export function refreshDocument(url:string,method:string,main:boolean):string{
  if(!main||method!=='GET')return '';
  if(url==='https://first.example/')return `<!doctype html><title>First page</title><p>Original</p>
<script>
const nav = performance.getEntriesByType('navigation')[0];
if (nav ? nav.type === 'reload' : performance.navigation.type === 1) location.replace('https://again.example/');
</script>`;
  if(url==='https://again.example/')return '<!doctype html><title>Reloaded</title><p>Reloaded</p>';
  return '';
}

export function refreshResponse(request:WebResourceRequest|undefined):WebResourceResponse{
  const body=request?refreshDocument(request.getRequestUrl(),request.getRequestMethod(),request.isMainFrame()):'';
  const response=new WebResourceResponse();
  response.setResponseEncoding('utf-8');
  response.setResponseMimeType(body?'text/html':'text/plain');
  response.setResponseCode(body?200:403);
  response.setReasonMessage(body?'OK':'Blocked');
  response.setResponseHeader([{headerKey:'Cache-Control',headerValue:'no-store'}]);
  response.setResponseData(body);
  return response;
}
