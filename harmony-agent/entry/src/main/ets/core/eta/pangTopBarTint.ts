// PANG Harmony: preserve Eta's existing 0xCC (Gaussian) / 0x4D (progressive) alpha,
// while using the actual page's generated color role rather than the legacy pure black/grey.
export function pangTopBarTint(canvas:number,progressive:boolean):string {
  return '#'+(progressive?'4D':'CC')+(canvas&0x00ffffff).toString(16).padStart(6,'0');
}
