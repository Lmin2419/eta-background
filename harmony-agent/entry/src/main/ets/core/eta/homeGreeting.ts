// Ported from PANG HomeEmptyState.kt @ bc97071646536047e93e2c1f2ca8a19f68e89816.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
export type HomeGreetingPeriod='morning'|'afternoon'|'evening'|'late';
export function homeGreetingPeriod(hour:number):HomeGreetingPeriod{
  if(hour>=5&&hour<=11)return 'morning';
  if(hour>=12&&hour<=17)return 'afternoon';
  if(hour>=18&&hour<=23)return 'evening';
  return 'late';
}
