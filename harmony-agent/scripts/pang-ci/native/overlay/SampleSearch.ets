// Installed in the disposable emulator copy only. Feed the real RSS parser,
// relevance checks and fallback logic. Do not synthesize completed tool rows.
import { WebText, WebOptions } from '../core/eta/web/webHttpTransport';
import { HarmonyHttpTransport } from './ModelHttp';

export class SampleSearch extends HarmonyHttpTransport {
  async webGet(url:string,options:WebOptions):Promise<WebText>{
    const success=url==='https://www.bing.com/search?q=Fixture%20weather&format=rss';
    const failure=url==='https://www.bing.com/search?q=Fixture%20unavailable&format=rss'||
      url==='https://html.duckduckgo.com/html/?q=Fixture%20unavailable';
    if(!success&&!failure)return super.webGet(url,options);
    if(success)await new Promise<void>(resolve=>setTimeout(resolve,2200));
    const text=success?'<rss version="2.0"><channel><title>Fixture weather</title><item>'+
      '<title>Fixture forecast: sunny</title><link>https://weather.example/fixture</link>'+
      '<description>Fixture weather forecast</description></item></channel></rss>':'';
    return {text:text,contentType:'application/rss+xml',charset:'utf-8',lossy:false,
      status:success?200:503,finalUrl:url,challengeDetected:false,truncated:false};
  }
}
