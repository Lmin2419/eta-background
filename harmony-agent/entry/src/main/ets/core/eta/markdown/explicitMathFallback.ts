// Raw-source fallback only; no TeX rendering or evaluation.
import { Fence, fenceMarker, runLength, sourceLines } from "./sourceLines";
interface TickRun { start: number; length: number; escaped: boolean; }
interface ClosedCodeSpan { start: number; end: number; }

/** Match original backtick runs, not projected virtual closers. Closed inline
 * code outranks a raw math opener within it. Reverse indexing avoids repeated
 * scans of unmatched or differently-sized runs. Blank lines/fences delimit
 * this conservative guard; ordinary blocks still use the legacy parser. */
function closedCodeSpans(original: string): ClosedCodeSpan[] {
  const result: ClosedCodeSpan[] = [];
  let runs: TickRun[] = [];
  let fence: Fence | null = null;
  const flush = (): void => {
    const next = new Map<number, number>();
    const closing: Array<number | undefined> = [];
    for (let i = runs.length - 1; i >= 0; i--) {
      const openLength = runs[i].length - (runs[i].escaped ? 1 : 0);
      closing[i] = openLength > 0 ? next.get(openLength) : undefined;
      next.set(runs[i].length, i);
    }
    for (let i = 0; i < runs.length; i++) {
      const end = closing[i];
      if (end !== undefined) {
        result.push({ start: runs[i].start + (runs[i].escaped ? 1 : 0), end: runs[end].start + runs[end].length });
        i = end;
      }
    }
    runs = [];
  };
  for (const line of sourceLines(original)) {
    const marker = fenceMarker(line.text);
    if (marker) {
      flush();
      if (!fence) fence = marker;
      else if (marker.marker === fence.marker && marker.length >= fence.length && marker.isClosing) fence = null;
      continue;
    }
    if (fence) continue;
    if (!line.text.trim()) { flush(); continue; }
    let escaped = false;
    for (let i = 0; i < line.text.length;) {
      if (line.text[i] === "`") {
        const length = runLength(line.text, i, "`");
        runs.push({ start: line.start + i, length, escaped });
        i += length;
        escaped = false;
      } else {
        escaped = !escaped && line.text[i] === "\\";
        i++;
      }
    }
  }
  flush();
  return result;
}
export interface ExplicitMathRange {
  end: number;
  rawSource: string;
  innerText: string;
}
/** Conservative column-zero, literal, closed $$ blocks only. A fence or
 * malformed unescaped dollar run rejects the current candidate. Each line
 * is visited once; rejected/unclosed ranges remain in the legacy parser. */
export function explicitMathRanges(original: string, projected: string): Map<number, ExplicitMathRange> {
  const result = new Map<number, ExplicitMathRange>();
  if (!original.includes("$$")) return result;
  const code = original.includes("`") ? closedCodeSpans(original) : [];
  let spanIndex = 0;
  let fence: Fence | null = null;
  let open: number | null = null;
  let nonblank = false;
  for (const line of sourceLines(original)) {
    const marker = fenceMarker(line.text);
    if (marker) {
      open = null;
      if (!fence) fence = marker;
      else if (marker.marker === fence.marker && marker.length >= fence.length && marker.isClosing) fence = null;
      continue;
    }
    if (fence) continue;
    let index = 0;
    if (open === null) {
      if (!line.text.startsWith("$$") || line.text[2] === "$") continue;
      while (spanIndex < code.length && code[spanIndex].end <= line.start) spanIndex++;
      if (spanIndex < code.length && code[spanIndex].start < line.start) continue;
      open = line.start;
      nonblank = false;
      index = 2;
    }
    while (index < line.text.length) {
      const char = line.text[index];
      if (char === "\\") {
        nonblank = true;
        index += 2;
        continue;
      }
      if (char === "$") {
        const run = runLength(line.text, index, "$");
        if (run >= 2) {
          const end = line.start + index + run;
          if (run === 2 && line.text[index - 1] !== "$" && nonblank && !line.text.slice(index + run).trim() &&
              end <= projected.length && projected.slice(open, open + 2) === "$$" && projected.slice(end - 2, end) === "$$") {
            const rawSource = original.slice(open, end);
            result.set(open, { end, rawSource, innerText: rawSource.slice(2, -2).replace(/\r\n/g, "\n").trim() });
          }
          open = null;
          break;
        }
      }
      if (!/\s/.test(char)) nonblank = true;
      index++;
    }
  }
  return result;
}
