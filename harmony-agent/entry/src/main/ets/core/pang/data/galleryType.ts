// Compose uses a non-linear font scale. Calibrated to LibraryScenes39Test
// (1x, 2x), retain user scaling at every size, including above 2x.
export function galleryType(size:number,scale:number):number{
  if(!Number.isFinite(scale)||scale<=1)return size;
  const large=size<13?size*1.56:size<=13?size*1.45:size*1.36;
  return (size+(scale-1)*(large-size))/scale;
}
