// Static synthetic only. The reserved invalid domain is intentionally never opened.
export class MarkdownValueFixture{
  static readonly target:string='https://example.invalid/guide?q=1#part';
  static readonly markdown:string='[Synthetic web link]('+MarkdownValueFixture.target+')\n\n[Unsupported mail link](mailto:fixture@example.invalid)';
}
