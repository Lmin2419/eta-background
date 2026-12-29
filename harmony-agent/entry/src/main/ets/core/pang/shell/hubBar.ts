// Ported from ui/app/hub/MainHubModel.kt (HubBar) @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
// The Android terminal requires the Linux deployment. Other destinations
// use the same persisted names and order as HubBar.PREF_KEY (bar_slots3).
export const HUB_BAR_CHOICES = ['Projects','Desktop','Tasks','Scheduled','Characters','Skills','Memory','Images'] as const;
export type BarDestination = typeof HUB_BAR_CHOICES[number];
export type BarSlot = BarDestination | null;
export const DEFAULT_BAR = 'Projects,Desktop,Tasks';

export function decodeBar(value?:string):BarSlot[]{
  const parts=typeof value==='string'?value.split(','):[];
  if(parts.length!==3)return ['Projects','Desktop','Tasks'];
  const seen=new Set<BarDestination>();
  return parts.map(name=>{
    const destination=HUB_BAR_CHOICES.find(key=>key===name);
    if(!destination||seen.has(destination))return null;
    seen.add(destination);
    return destination;
  });
}
export function encodeBar(slots:readonly BarSlot[]):string {
  return slots.map(slot=>slot??'-').join(',');
}
export function pickBar(slots:readonly BarSlot[],index:number,choice:BarSlot):BarSlot[]{
  const next=slots.slice();
  if(!Number.isInteger(index)||index<0||index>=slots.length)return next;
  const other=choice===null?-1:slots.indexOf(choice);
  if(other>=0)next[other]=slots[index];
  next[index]=choice;
  return next;
}
export function pinBar(slots:readonly BarSlot[],choice:BarDestination):BarSlot[]{
  if(slots.includes(choice))return slots.slice();
  const available=slots.indexOf(null);
  return pickBar(slots,available<0?slots.length-1:available,choice);
}

export type CustomTab = 'scheduled'|'characters'|'skills'|'memory'|'images';
export type BarTab = 'chat'|'projects'|'desktop'|'tasks'|CustomTab;
export function barTabs(slots:readonly BarSlot[]):BarTab[]{
  const tabs:BarTab[]=['chat'];
  for(const tab of slots)if(tab!==null)tabs.push(tab.toLowerCase() as BarTab);
  return tabs;
}

// AgentAppRoot.sidebarEntries: images, scheduled, skills, memory and
// characters remain discoverable in More after being pinned.
export function sidebarDestinations(encoded?:string):BarDestination[]{
  const slots=decodeBar(encoded);
  const core:BarDestination[]=['Projects','Desktop','Tasks'];
  return [...core.filter(tab=>!slots.includes(tab)),'Images','Scheduled','Skills','Memory','Characters'];
}
