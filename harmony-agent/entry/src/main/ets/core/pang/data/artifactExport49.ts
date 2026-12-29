// Ported from app/src/main/kotlin/io/github/mangi/eta/ui/artifact/ArtifactExport.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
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
