// Ported from app/src/main/kotlin/io/github/mangi/eta/ui/screens/browser/BrowserAddressBar.kt,
// agent/browser/BrowserWebViewController.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
export interface DesktopViewport {width:number;height:number;scale:number;}

// The Android desktop canvas is 1280 x 800 and grows downwards up to 1600
// logical pixels on tall phones. Scale the complete page, including touch
// coordinates, rather than changing only the address bar icon.
export function desktopViewport(width:number,height:number):DesktopViewport {
  if(!Number.isFinite(width)||!Number.isFinite(height)||width<=0||height<=0)return {width:1280,height:800,scale:1};
  const logical=Math.min(1600,Math.max(800,Math.floor(1280*height/width/2)*2));
  return {width:1280,height:logical,scale:Math.min(width/1280,height/logical)};
}
export function browserAgentForMode(original:string,desktop:boolean):string {
  // Keep ArkWeb and its actual platform and version. Only the mobile hint changes.
  if(!original.trim()||/[\r\n\0]/.test(original))throw Error('BROWSER_ENGINE_UNAVAILABLE');
  return desktop?original.replace(/\bMobile\b/gi,'').replace(/ +/g,' ').trim():original;
}

// BrowserAddressBar.kt and AgentBrowserScreen.kt @ 263f2bc56. In the
// inline dock a separate close button shares the measured bar width.
export function compactAddressBar(width:number,inline:boolean):boolean{
  return width-(inline?40:0)<320;
}
export function shortBrowserPage(height:number,fontScale:number):boolean{
  return height>0&&height<136*(Number.isFinite(fontScale)&&fontScale>0?fontScale:1);
}

// BrowserAddressBar.kt:81. The editable draft may have a URL on a blank
// page, or be empty while the current page is still open.
export function canRefreshPage(pageUrl:string,focused:boolean,loading:boolean,actionPending:boolean):boolean{
  return !focused&&!!pageUrl.trim()&&pageUrl!=='about:blank'&&(loading||!actionPending);
}
