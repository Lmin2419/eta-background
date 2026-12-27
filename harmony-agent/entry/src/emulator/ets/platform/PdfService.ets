// OpenHarmony lacks PDF Kit. Keep the selected file without reporting simulated pages.
import { PdfSource } from '../../../main/ets/core/pang/media/pdfPages';
export function openPdf(_path:string):PdfSource|undefined{return undefined;}
