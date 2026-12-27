// Static synthetic only. The reserved invalid domain is intentionally never opened.
import { MarkdownText } from '../../eta/markdown/markdownModel';
import { StreamingGfmParserSession } from '../../eta/markdown/streamingGfmParser';
export class MarkdownValueFixture{
  static readonly target:string='https://example.invalid/guide?q=1#part';
  static readonly markdown:string='[Synthetic web link]('+MarkdownValueFixture.target+')\n\n[Unsupported mail link](mailto:fixture@example.invalid)';
}

// Match MarkdownBlocks' actual paragraph split. Inspector gives child Spans
// the enclosing native Text bounds; distinct paragraphs must have distinct Texts.
export interface MarkdownLinkFixtureParagraphs{web:MarkdownText;unsupported:MarkdownText}
export function markdownLinkFixtureParagraphs():MarkdownLinkFixtureParagraphs{
  const blocks=new StreamingGfmParserSession().parse(MarkdownValueFixture.markdown,true).document.blocks;
  if(blocks.length!==2||blocks[0].kind!=='paragraph'||blocks[1].kind!=='paragraph')
    throw Error('Expected two separate synthetic Markdown paragraphs');
  return {web:blocks[0].text,unsupported:blocks[1].text};
}
