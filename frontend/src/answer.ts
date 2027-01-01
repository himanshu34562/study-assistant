/** Splits an answer into plain text and source numbers: "Yes [2]." -> ["Yes ", 2, "."] */
export function splitCitations(answer: string): (string | number)[] {
  return answer
    .split(/(\[\d+\])/)
    .filter(part => part !== '')
    .map(part => (/^\[\d+\]$/.test(part) ? Number(part.slice(1, -1)) : part))
}
