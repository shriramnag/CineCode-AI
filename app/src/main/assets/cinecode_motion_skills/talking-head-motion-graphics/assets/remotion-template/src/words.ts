/** Word-timing helper. `words` is the JSON written by scripts/align_words.py: [["word", seconds], ...].
 *  const w = cue(WORDS);  ...  at={w(42, "income")}
 *  The word is asserted, so re-running the alignment (or editing the transcript) can never silently
 *  shift a cue onto the wrong word — the render fails loudly instead.
 *  lead = 1 frame at 25 fps: springs need a frame to become visible, so starting one frame early
 *  makes the graphic land ON the word rather than after it. */
export const cue = (words: unknown, defaultLead = 0.04) => {
  const WD = words as [string, number][];
  return (i: number, word: string, lead = defaultLead) => {
    if (!WD[i] || WD[i][0].toLowerCase() !== word.toLowerCase()) throw new Error(`word ${i} is "${WD[i]?.[0]}", expected "${word}"`);
    return WD[i][1] - lead;
  };
};
