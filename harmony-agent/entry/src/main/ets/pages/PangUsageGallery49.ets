// MainHub Android test usageScreenshots @ bc970716. No device routes or storage.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import { UsageScreen } from '../ui/pang/model/UsageScreen';
import { registerEtaFonts } from '../platform/EtaFonts';
import { LocalUsageTotals,LocalUsageSummary,LocalUsageDay } from '../core/eta/presentation/localUsage';
import { UsageLedger } from '../core/pang/model/usageLedger';
function totals(input:number,output:number,cached:number,runs:number):LocalUsageTotals{
  return {input:input,output:output,total:input+output,cached:cached,knownTurns:runs,unknownTurns:0};
}
function sample():LocalUsageSummary{
  const today=totals(182000,9400,120000,6);
  const days:LocalUsageDay[]=[];
  // Reference sample shows Sunday through Saturday, with the final day labelled Today.
  for(let i=0;i<7;i++){
    days.push({key:'2026-12-'+String(20+i),month:12,day:20+i,totals:totals(40000*(i%4+1),3000,10000,2)});
  }
  return {today:today,days:days,models:[{label:'示例模型',totals:today},{label:'备用模型',totals:totals(30000,2000,0,1)}]};
}
@Entry
@Component
struct PangUsageGallery49 {
  private saved:string='';
  private rejectFirst:boolean=true;
  private ledger:UsageLedger=new UsageLedger(()=>({
    read:async()=>this.saved,
    write:async(text:string)=>{
      if(this.rejectFirst){this.rejectFirst=false;throw Error('synthetic storage failure');}
      this.saved=text;
    }
  }),async()=>{});
  aboutToAppear():void{registerEtaFonts(this.getUIContext());}
  build(){
    Column(){
      UsageScreen({overrideSummary:()=>sample(),language:()=>'en-US',
      readLimit:()=>this.ledger.limit(),changeLimit:(tokens:number)=>this.ledger.setLimit(tokens)})
    }.width('100%').height('100%')
  }
}
