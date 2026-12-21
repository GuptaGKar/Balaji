const { test } = require("node:test");
const assert = require("node:assert/strict");
const fs = require("node:fs");
const path = require("node:path");
const Module = require("node:module");
const ts = require("../../web/node_modules/typescript");

function load(rel) {
  const filename = path.resolve(__dirname, rel);
  const compiled = ts.transpileModule(fs.readFileSync(filename, "utf8"), {
    compilerOptions: { module: ts.ModuleKind.CommonJS },
  }).outputText;
  const m = new Module(filename, module);
  m.filename = filename;
  m.paths = Module._nodeModulePaths(path.dirname(filename));
  m._compile(compiled, filename);
  return m.exports;
}

const { ORDER_STATUSES, orderStatusLabel } = load("../../web/src/lib/order-status.ts");
const { telHref, mapsHref, addressText } = load("../../web/src/lib/contact.ts");

test("web status names and sequence match the staff app", () => {
  const kotlin = fs.readFileSync(
    path.resolve(
      __dirname,
      "../../android/app/src/main/java/com/balaji/provision/ui/manager/OrdersTab.kt",
    ),
    "utf8",
  );
  const android = [...kotlin.matchAll(/"([a-z_]+)" to "[^"]+"/g)]
    .map((m) => m[1])
    .filter((s) => s !== "all");
  assert.deepEqual([...ORDER_STATUSES].slice(0, android.length), android);
  assert.equal(orderStatusLabel("out_for_delivery"), "Out for delivery");
  assert.equal(orderStatusLabel("something_new"), "Something new");
});

// Synthetic numbers and coordinates only.
test("tel links keep digits and a leading plus, and are absent without a number", () => {
  assert.equal(telHref(" +91 90000-00001 "), "tel:+919000000001");
  assert.equal(telHref("9000000001"), "tel:9000000001");
  for (const bad of [null, undefined, "", "not recorded"]) assert.equal(telHref(bad), null);
});

test("map links need both coordinates on the globe", () => {
  assert.equal(
    mapsHref(12.5, 77.5),
    "https://www.google.com/maps/dir/?api=1&destination=12.5,77.5",
  );
  for (const [lat, lng] of [
    [null, 77.5],
    [12.5, undefined],
    [91, 0],
    [0, 181],
    [NaN, 0],
  ]) {
    assert.equal(mapsHref(lat, lng), null);
  }
});

test("address text skips blank parts", () => {
  assert.equal(
    addressText({ address_lines: "1 Test Road", area: " ", city: "QA" }),
    "1 Test Road, QA",
  );
  assert.equal(addressText(null), "");
});
