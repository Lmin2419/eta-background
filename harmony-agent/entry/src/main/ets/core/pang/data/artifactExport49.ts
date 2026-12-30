// Ported from app/src/main/kotlin/io/github/mangi/eta/ui/artifact/{ArtifactExport,WebArtifactBar}.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { homeSpacing,homeTextLength } from '../shell/homeType50';
import { ReplyArtifact } from './artifactHistory49';
export interface ExportKind { mime:string; extension:string }

function hasTabSeparator(source:string):boolean{
  let quoted=false;
  const row=source.replace(/^[\r\n]+/,'').split(/[\r\n]/,1)[0];
  for(const char of row){
    if(char==='"')quoted=!quoted;
    if(char==='\t'&&!quoted)return true;
  }
  return false;
}

export function exportKind(card:ReplyArtifact):ExportKind{
  if(!card.complete)throw Error('incomplete artifact');
  switch(card.kind){
    case 'chart':return {mime:'image/png',extension:'png'};
    case 'svg':return {mime:'image/svg+xml',extension:'svg'};
    case 'html':return {mime:'text/html',extension:'html'};
    case 'csv':return hasTabSeparator(card.body)?{mime:'text/tab-separated-values',extension:'tsv'}:
      {mime:'text/csv',extension:'csv'};
    default:throw Error('unsupported artifact');
  }
}
export function validateCapture(width:number,height:number):void{
  if(!Number.isInteger(width)||!Number.isInteger(height)||width<1||height<1||width*height>12000000)
    throw Error('invalid chart export size');
}

export interface ArtifactBar {
  stack:boolean; title:string; version:string; button:string; minimum:number; titleRise:number;
}
// Android compares the space inside the 12dp margins. A narrow window
// stacks the actions, but does not itself imply that text is magnified.
export function artifactBar(width:number,scale:number):ArtifactBar{
  return {stack:width-24<300||scale>1.3,title:homeTextLength(17,17,scale),
    version:homeTextLength(13,13,scale),button:homeTextLength(16,16,scale),minimum:44+9*homeSpacing(scale),
    titleRise:2*homeSpacing(scale)};
}
