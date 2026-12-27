// Synthetic static display-math only; no executable markup or external data.
// The fixed Android MarkdownMathTest.kt covers "n \\ge 10"; here render a bounded
// display block so the existing native math renderer can demonstrate the actual operator gaps.
import { MarkdownBlock } from '../../eta/markdown/markdownModel';
import { StreamingGfmParserSession } from '../../eta/markdown/streamingGfmParser';
export const MATH_OPERATOR_SAMPLE='$$n \\ge 10$$\n\n$$-x+1$$\n\n$$\\sqrt{w}$$';
export function mathOperatorFixtureBlocks():MarkdownBlock[]{
  return new StreamingGfmParserSession().parse(MATH_OPERATOR_SAMPLE,true).document.blocks;
}
