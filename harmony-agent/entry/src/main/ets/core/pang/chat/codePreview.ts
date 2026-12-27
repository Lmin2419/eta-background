// Ported from ui/markdown/CodePreview.kt @ bc97071646536047e93e2c1f2ca8a19f68e89816.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
const PREVIEW_LINES=20;
/** Stop immediately at the first hidden line, including very large inputs.
 * Offsets remain UTF-16, exactly like the source Markdown model. */
export function codePreviewEnd(source:string):number {
  let start=0;
  for(let line=0;line<PREVIEW_LINES;line++){
    const end=source.indexOf('\n',start);
    if(end<0)return source.length;
    start=end+1;
  }
  return start-1;
}
export function ordinaryCodePreview(source:string,expanded:boolean):string {
  return expanded?source:source.slice(0,codePreviewEnd(source));
}
