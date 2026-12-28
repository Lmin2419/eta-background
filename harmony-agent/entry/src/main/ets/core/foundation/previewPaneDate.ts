import type { PaneDateContext } from '../eta/conversationDrawer';

// Keep the same calendar and labels for the ordinary and failure-fixture
// drawers. The app entry obtains its formatter from the device instead.
export function previewPaneDate():PaneDateContext{
  return {
    now:Date.now(),locale:'zh',timeZone:'UTC',use24HourClock:true,
    yesterdayLabel:'昨天',recentLabel:'最近',
    formatter:{
      calendarDate:(ms:number)=>{
        const d=new Date(ms);
        return {year:d.getUTCFullYear(),month:d.getUTCMonth()+1,day:d.getUTCDate()};
      },
      format:(ms:number)=>new Date(ms).toISOString().slice(11,16),
      mediumDate:(ms:number)=>new Date(ms).toISOString().slice(0,10)
    }
  };
}
