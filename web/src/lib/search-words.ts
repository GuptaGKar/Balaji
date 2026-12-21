/** Splits "chini, cheeni" or one name per line into tidy names, without repeats. */
export function splitNames(text: string): string[] {
  const names = text
    .normalize("NFC")
    .toLowerCase()
    .split(/[,\n;|]+/)
    .map((name) => name.trim().replace(/\s+/g, " ").slice(0, 60).trim())
    .filter(Boolean);
  return Array.from(new Set(names));
}

type Searchable = { name: string; other_names?: string[] | null };

const spaced = (text: string) =>
  ` ${text
    .normalize("NFC")
    .toLowerCase()
    .replace(/[^\p{L}\p{M}\p{N}]+/gu, " ")
    .trim()} `;

/** Products a list of names reaches: any name that appears as whole words. */
export function productsReached<T extends Searchable>(words: string[], products: T[]): T[] {
  const wanted = words.map(spaced).filter((word) => word.trim());
  return products.filter((product) =>
    [product.name, ...(product.other_names ?? [])]
      .map(spaced)
      .some((name) => wanted.some((word) => name.includes(word))),
  );
}

export type NameRule = { id: string; match: string[]; names: string[] };

const has = (name: string, word: string) => Boolean(word.trim()) && name.includes(spaced(word));

/**
 * What a product can be searched by besides its name.
 *
 * `covered` comes from the word lists and needs no saving: the app applies those lists to every
 * product itself. `suggested` comes from the automatic rules and is meant to be saved with the
 * product, without anything its name or the lists already say.
 */
export function namesFor(
  productName: string,
  lists: string[][],
  rules: Pick<NameRule, "match" | "names">[],
): { covered: string[]; suggested: string[] } {
  const name = spaced(productName);
  if (!name.trim()) return { covered: [], suggested: [] };
  const covered = new Set<string>();
  for (const words of lists)
    if (words.some((word) => has(name, word)))
      for (const word of words) if (!has(name, word)) covered.add(word);
  const suggested = new Set<string>();
  for (const rule of rules)
    if (rule.match.some((word) => has(name, word)))
      for (const word of rule.names)
        if (!has(name, word) && !covered.has(word)) suggested.add(word);
  return { covered: Array.from(covered), suggested: Array.from(suggested).slice(0, 20) };
}
