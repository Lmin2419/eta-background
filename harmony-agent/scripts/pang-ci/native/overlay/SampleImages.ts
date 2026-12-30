// 只复制到一次性安装包，和示例模型一样不调用外部服务。
// 仅扮演图像服务的响应方，不接触图片文件、图库索引或用户配置。
export class SampleImages {
  private requests: number = 0;
  cancelledTrial: boolean = false;
  private abort?: () => void;
  cancel(): void { this.abort?.(); }
  async reply(url: string, headers: Record<string, string>, body: Record<string, unknown>): Promise<string> {
    if (url !== 'https://generativelanguage.googleapis.com/v1beta/interactions' ||
        headers['x-goog-api-key'] !== 'galleryexample' ||
        body.model !== 'gemini-nano-banana-2.1' || !Array.isArray(body.input) || !body.input.length ||
        body.store !== false) throw Error('unexpected image sample request');
    this.requests++;
    // 第五次用尚未完成的请求检查真实取消。超时只报错，不给成功结果。
    if (this.requests === 5) {
      return new Promise<string>((_resolve, reject) => {
        const timer = setTimeout(() => {
          this.abort = undefined;
          reject(Error('sample cancel timeout'));
        }, 30000);
        this.abort = () => {
          clearTimeout(timer);
          this.abort = undefined;
          this.cancelledTrial = true;
          reject(Error('sample cancelled'));
        };
      });
    }
    if (this.requests === 1) return '{"error":{"message":"sample request rejected"}}';
    // 第二次返回有效的 Base64，但文件只含 PNG 签名，交由 ImageKit 实际解码判错。
    const image = this.requests === 2 ? 'iVBORw0KGgo=' : this.requests === 3 ?
      'iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mNk+A8AAQUBAScY42YAAAAASUVORK5CYII=' :
      'iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mP8/x8AAwMCAO+ip1sAAAAASUVORK5CYII=';
    return `{"outputs":[{"type":"image","mime_type":"image/png","data":"${image}"}]}`;
  }
}
