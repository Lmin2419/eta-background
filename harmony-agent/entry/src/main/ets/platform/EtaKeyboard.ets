// PANG 原创代码：收起键盘并让输入框失去焦点，对应安卓的 keyboard?.hide()。
import { UIContext } from '@kit.ArkUI';
import { inputMethod } from '@kit.IMEKit';

export function hideKeyboard(ui: UIContext): void {
  try { ui.getFocusController().clearFocus(); } catch (_) {}
  try { inputMethod.getController().hideTextInput().catch(() => {}); } catch (_) {}
}
