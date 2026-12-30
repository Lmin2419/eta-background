// 只复制到一次性安装包，和示例模型一样不调用外部服务。
// 仅扮演图像服务的响应方，不接触图片文件、图库索引或用户配置。
export class SampleImages {
  private requests: number = 0;
  reply(url: string, headers: Record<string, string>, body: Record<string, unknown>): string {
    if (url !== 'https://generativelanguage.googleapis.com/v1beta/interactions' ||
        headers['x-goog-api-key'] !== 'galleryexample' ||
        body.model !== 'gemini-nano-banana-2.1' || !Array.isArray(body.input) || !body.input.length ||
        body.store !== false) throw Error('unexpected image sample request');
    this.requests++;
    if (this.requests === 1) return '{"error":{"message":"sample request rejected"}}';
    // 第二次返回有效的 Base64，但文件只含 PNG 签名，交由 ImageKit 实际解码判错。
    const image = this.requests === 2 ? 'iVBORw0KGgo=' : this.requests === 3 ?
      'iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mNk+A8AAQUBAScY42YAAAAASUVORK5CYII=' :
      'iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mP8/x8AAwMCAO+ip1sAAAAASUVORK5CYII=';
    return `{"outputs":[{"type":"image","mime_type":"image/png","data":"${image}"}]}`;
  }
}
