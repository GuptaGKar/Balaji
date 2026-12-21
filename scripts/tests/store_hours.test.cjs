const { test } = require("node:test");
const assert = require("node:assert/strict");
const fs = require("node:fs");
const path = require("node:path");
const Module = require("node:module");
const ts = require("../../web/node_modules/typescript");

const filename = path.resolve(__dirname, "../../web/src/lib/store-hours.ts");
const compiled = ts.transpileModule(fs.readFileSync(filename, "utf8"), {
  compilerOptions: { module: ts.ModuleKind.CommonJS },
}).outputText;
const m = new Module(filename, module);
m.filename = filename;
m._compile(compiled, filename);
const { isReadableStoreTime } = m.exports;

// Same forms public.parse_store_time accepts (pgTAP 065).
test("times the database can read are accepted", () => {
  for (const ok of ["08:00 AM", "8:00 pm", "8 PM", "8pm", "20:00", "07:30"]) {
    assert.equal(isReadableStoreTime(ok), true, ok);
  }
});

test("anything else is refused before it can stop automatic hours", () => {
  for (const bad of ["", "soon", "25:00", "13 PM", "8.30 pm", "08:00 XM"]) {
    assert.equal(isReadableStoreTime(bad), false, bad);
  }
});
