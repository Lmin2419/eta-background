// Ported from ui/pages/providers/CommunityCatalogScreens.kt @ 263f2bc56.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import type { CommunityCatalogModel } from '../../eta/communityCatalog';
import { renderKey } from '../../eta/renderKey';

export interface CatalogRow53 {
  model:CommunityCatalogModel;
  first:boolean;
  last:boolean;
}

/** ArkUI can retain a middle row when filtering changes its ordinal. The rounded
 * corners still have to refresh for a row becoming or ceasing to be an edge. */
export function catalogRows53(models:CommunityCatalogModel[]):CatalogRow53[]{
  return models.map((model,index)=>({model,first:index===0,last:index===models.length-1}));
}

export function catalogKey53(row:CatalogRow53):string{
  return renderKey(row.model.modelId,row);
}
