// Ported from ui/components/EtaInlineDateTime.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
export function clockValue(n:number):string{return String(n).padStart(2,'0');}
export function hours():string[]{
  const list:string[]=[];
  for(let n=0;n<24;n++)list.push(clockValue(n));
  return list;
}
export function minutes(clock:string):string[]{
  const list:string[]=[];
  const current=Number(clock.slice(3,5));
  for(let n=0;n<60;n++)if(n%5===0||n===current)list.push(clockValue(n));
  return list;
}
export function monthOf(day:string,delta=0):Date{
  const date=new Date(day+'T12:00:00');
  const safe=Number.isFinite(date.getTime())?date:new Date();
  return new Date(safe.getFullYear(),safe.getMonth()+delta,1,12);
}
export function monthRows(month:Date,first:number):number[][]{
  const length=new Date(month.getFullYear(),month.getMonth()+1,0).getDate();
  const prefix=(month.getDay()+7-first)%7;
  const rows:number[][]=[];
  for(let i=0;i<length+prefix;i+=7){
    const row:number[]=[];
    for(let j=0;j<7;j++){
      const day=i+j-prefix+1;
      row.push(day>0&&day<=length?day:0);
    }
    rows.push(row);
  }
  return rows;
}
export function localDate(month:Date,day:number):string{
  return String(month.getFullYear()).padStart(4,'0')+'-'+clockValue(month.getMonth()+1)+'-'+clockValue(day);
}
export function intervalStep(value:string,delta:number):string{
  const n=Number(value);
  return String(Math.max(1,Math.min(99999,(Number.isSafeInteger(n)&&n>0?n:1)+delta)));
}
