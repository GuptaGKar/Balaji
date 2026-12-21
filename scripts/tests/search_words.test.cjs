// The admin's preview of which products a list of names reaches.
const assert = require("node:assert/strict");
const { readFileSync } = require("node:fs");
const { join } = require("node:path");
const { test } = require("node:test");
const ts = require("../../web/node_modules/typescript");

const source = readFileSync(join(__dirname, "../../web/src/lib/search-words.ts"), "utf8");
const { outputText } = ts.transpileModule(source, {
  compilerOptions: { module: ts.ModuleKind.CommonJS, target: ts.ScriptTarget.ES2022 },
});
const loaded = { exports: {} };
new Function("module", "exports", outputText)(loaded, loaded.exports);
const { splitNames, productsReached, namesFor } = loaded.exports;

test("names are split, tidied and kept once", () => {
  assert.deepEqual(splitNames(" Sugar,  CHINI \nchini;; चीनी , "), ["sugar", "chini", "चीनी"]);
  assert.deepEqual(splitNames("chawal   ka atta"), ["chawal ka atta"]);
  assert.deepEqual(splitNames(" , "), []);
});

test("a list reaches products by whole words and by their other names", () => {
  const products = [
    { name: "Sugar Loose" },
    { name: "Dalchini" },
    { name: "Aashirvaad Atta 5kg", other_names: ["gehu ka atta"] },
    { name: "Aluminium Foil" },
  ];
  const names = (words) => productsReached(words, products).map((p) => p.name);
  assert.deepEqual(names(["sugar", "chini"]), ["Sugar Loose"]);
  assert.deepEqual(names(["gehu ka atta"]), ["Aashirvaad Atta 5kg"]);
  assert.deepEqual(names(["oil"]), []);
  assert.deepEqual(names([]), []);
});

test("a new product gets names from the rules, without what is already covered", () => {
  const lists = [
    ["sugar", "chini"],
    ["shampoo", "hair cleanser"],
  ];
  const rules = [
    { match: ["harpic", "toilet cleaner"], names: ["toilet cleaner", "toilet saaf karne wala"] },
    { match: ["shampoo"], names: ["hair cleanser", "kesh shampoo"] },
  ];
  assert.deepEqual(namesFor("Harpic Power 500ml", lists, rules), {
    covered: [],
    suggested: ["toilet cleaner", "toilet saaf karne wala"],
  });
  assert.deepEqual(namesFor("Harpic Toilet Cleaner", lists, rules).suggested, ["toilet saaf karne wala"]);
  assert.deepEqual(namesFor("Brown Sugar 1kg", lists, rules), { covered: ["chini"], suggested: [] });
  assert.deepEqual(namesFor("Dove Shampoo", lists, rules), {
    covered: ["hair cleanser"],
    suggested: ["kesh shampoo"],
  });
  assert.deepEqual(namesFor("  ", lists, rules), { covered: [], suggested: [] });
});
