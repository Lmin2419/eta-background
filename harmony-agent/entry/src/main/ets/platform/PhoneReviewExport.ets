// 复盘导出：只写到用户在系统文件选择器里选的位置。
import { fileIo as fs, picker } from '@kit.CoreFileKit';
/** 用户没选位置时返回 false。 */
export async function saveReview(context: Context | undefined, text: string): Promise<boolean> {
  if (context === undefined) return false;
  const options = new picker.DocumentSaveOptions();
  options.newFileNames = ['eta-screen-review.json'];
  const chosen = await new picker.DocumentViewPicker(context).save(options);
  if (!Array.isArray(chosen) || chosen.length === 0) return false;
  const file = await fs.open(chosen[0], fs.OpenMode.READ_WRITE | fs.OpenMode.TRUNC);
  try { await fs.write(file.fd, text); } finally { await fs.close(file); }
  return true;
}
