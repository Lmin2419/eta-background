// Inert, test-only static Markdown text for the actual code-card renderer.
// No executable snippets, links, script, network, or provider calls.
import { MarkdownBlock } from '../../eta/markdown/markdownModel';
import { StreamingGfmParserSession } from '../../eta/markdown/streamingGfmParser';
export function codeViewportFixtureText():string{
  const lines:string[]=[];
  for(let n=1;n<=22;n++){
    const number=String(n).padStart(2,'0');
    lines.push('Code fixture line '+number+(n===3?' | '+ 'wide-text '.repeat(15)+'LONG-END-MARKER':''));
  }
  return lines.join('\n');
}
export function codeViewportFixtureBlocks():MarkdownBlock[]{
  return new StreamingGfmParserSession().parse('~~~text\n'+codeViewportFixtureText()+'\n~~~',true).document.blocks;
}

/** Separate inert static sample for the same actual MarkdownBlocks display path. */
export function displayMathFixtureBlocks():MarkdownBlock[]{
  return new StreamingGfmParserSession().parse('$$\\frac{x^2}{y_1}$$\n\n$$\\sqrt{z}$$',true).document.blocks;
}
