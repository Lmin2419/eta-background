// Ported from ui/screens/settings/AppearanceColorSection.kt, ui/theme/EtaGlow.kt,
// EtaColors.kt and EtaPresetColors.kt @ bc970716.
// Required Notice: Copyright © 2026 蛮吉 (Mangi-11).
import type { AppearanceSettings } from './appearanceSettings';

// EtaArtworkColors.HueSweep and darkInk are invariant across system modes.
export const HUE_SWEEP=['#FF4D4D','#FFC233','#5BD85B','#33C7FF','#6B6BFF','#E85BE8','#FF4D4D'];
export const ACCENTS = ['blue','purple','pink','red','orange','yellow','green','teal'];
export const GLOWS = ['follow','coral','aurora','ocean','forest'];
export const PRESETS = ['classic','celadon','tide','mulberry'];
export const INITIAL_ACCENT = 0xff3482ff;
const SEEDS: number[] = [INITIAL_ACCENT,0xff6750a4,0xffb0006d,0xffba1a1a,0xffb65d00,0xff7d5700,0xff006d3b,0xff006a6a];
const LIGHT = ['#D97757','#34775F','#336BA6','#965174'];
const DARK = ['#E38D6F','#91D5B3','#86BBF4','#E69CC3'];
const STOPS: string[][] = [
  ['#F2B8A2','#E38D6F','#D97757','#B85A3A'],
  ['#F6C177','#F2998A','#E2739F','#9B7BEA'],
  ['#A5E8F3','#5CC6E6','#3D8FE0','#4F5BD5'],
  ['#CDEB9C','#8CD28B','#4BB37B','#2C8A6A']
];

export function hexColor(argb: number): string {
  return '#' + (argb & 0xffffff).toString(16).toUpperCase().padStart(6,'0');
}
export function parseHex(text: string): number | null {
  const raw = text.trim().replace(/^#/,'');
  return /^[0-9A-Fa-f]{6}$/.test(raw) ? 0xff000000 + parseInt(raw,16) : null;
}
export function accentChoices(wallpaper: boolean): string[] {
  return (wallpaper ? ['caramel','wallpaper'] : ['caramel']).concat(ACCENTS, ['custom']);
}
export function chosenAccent(appearance: AppearanceSettings): string {
  if (appearance.accentColor !== 'system') return appearance.accentColor;
  return appearance.monetEnabled ? 'wallpaper' : 'caramel';
}
export function accentChange(key: string, custom?: number): Partial<AppearanceSettings> {
  const result: Partial<AppearanceSettings> = { monetEnabled:key==='wallpaper',
    accentColor:ACCENTS.includes(key)||key==='custom' ? key : 'system' };
  if (key==='custom' && custom!==undefined) result.customAccentArgb=custom;
  return result;
}
export function accentSample(key: string, settings: AppearanceSettings, wallpaper: number | null, dark=false): string {
  if (key==='custom') return hexColor(settings.customAccentArgb ?? INITIAL_ACCENT);
  if (key==='wallpaper' && wallpaper!==null) return hexColor(wallpaper);
  const i=ACCENTS.indexOf(key);
  if (i>=0) return hexColor(SEEDS[i]);
  return (dark ? DARK : LIGHT)[Math.max(0,PRESETS.indexOf(settings.themePreset || 'classic'))];
}
export function hslOf(argb: number): number[] {
  const r=((argb>>16)&255)/255, g=((argb>>8)&255)/255, b=(argb&255)/255;
  const hi=Math.max(r,g,b), lo=Math.min(r,g,b), l=(hi+lo)/2, d=hi-lo;
  if (d===0) return [0,0,l];
  const h=hi===r ? (g-b)/d : hi===g ? 2+(b-r)/d : 4+(r-g)/d;
  return [(h*60+360)%360,Math.min(1,d/(1-Math.abs(2*l-1))),l];
}
export function hslColor(hue: number, saturation: number, light: number): number {
  const c=(1-Math.abs(2*light-1))*saturation, h=((hue%360)+360)%360/60;
  const x=c*(1-Math.abs(h%2-1)), m=light-c/2;
  const rgb=h<1?[c,x,0]:h<2?[x,c,0]:h<3?[0,c,x]:h<4?[0,x,c]:h<5?[x,0,c]:[c,0,x];
  const bytes=rgb.map(v=>Math.max(0,Math.min(255,Math.round((v+m)*255))));
  return 0xff000000+65536*bytes[0]+256*bytes[1]+bytes[2];
}
export function seedGlow(seed: number): string[] {
  const hs=hslOf(seed);
  return [[.755,.79],[.674,.66],[.631,.60],[.52,.47]].map(tone=>
    hexColor(hslColor(hs[0],hs[1]<.2?hs[1]:tone[0],tone[1])));
}
export function glowColors(settings: AppearanceSettings, wallpaper: number | null, key=settings.glowPalette || 'follow'): string[] {
  const index=GLOWS.indexOf(key);
  if (index>0) return STOPS[index-1].slice();
  const accent=chosenAccent(settings);
  if (accent==='wallpaper' && wallpaper===null) return STOPS[0].slice();
  if (accent==='caramel' && (!settings.themePreset || settings.themePreset==='classic')) return STOPS[0].slice();
  return seedGlow(parseHex(accentSample(accent,settings,wallpaper)) ?? INITIAL_ACCENT);
}

/** A custom seed may be pure white or black. Preserve the seed in storage and
 * in the swatch, but keep the actual foreground distinct from the surface. */
export function accentInk(sample: string, dark: boolean): string {
  const value=parseHex(sample) ?? INITIAL_ACCENT;
  const hsl=hslOf(value);
  for (let i=0;i<=100;i++) {
    const ink=hslColor(hsl[0],hsl[1],hsl[2]);
    const rgb=[(ink>>16)&255,(ink>>8)&255,ink&255].map(byte=>{
      const n=byte/255;
      return n<=.04045 ? n/12.92 : Math.pow((n+.055)/1.055,2.4);
    });
    const y=rgb[0]*.2126+rgb[1]*.7152+rgb[2]*.0722;
    if (dark ? y>=.29 : y<=.148) return hexColor(ink);
    hsl[2]=Math.min(1,Math.max(0,hsl[2]+(dark?.01:-.01)));
  }
  return dark?'#FFFFFF':'#000000';
}

export function editBadgeInk(selected:boolean,color:number):string{
    if(!selected)return '#FFFFFF';
    const rgb=[(color>>16)&255,(color>>8)&255,color&255].map(byte=>{
      const c=byte/255;
      return c<=.04045?c/12.92:Math.pow((c+.055)/1.055,2.4);
    });
    return rgb[0]*.2126+rgb[1]*.7152+rgb[2]*.0722>.55?'#1A1A1A':'#FFFFFF';
  }

// AppearanceColorSection.kt, ColorBar. Track coordinates span the full width.
// Only the painted circle is kept eleven dp away from the edge.
export function colorBarFraction(hsl:number[],index:number):number{
  const value=index===0?hsl[0]/360:index===1?hsl[1]:(hsl[2]-.15)/.7;
  return Math.min(1,Math.max(0,value));
}
export function colorBarUpdate(hsl:number[],index:number,value:number):number[]{
  const next=hsl.slice();
  const fraction=Math.min(1,Math.max(0,value));
  next[index]=index===0?fraction*360:index===1?fraction:.15+.7*fraction;
  return next;
}
