// Xcode 26.3 is the newest for Macs that stop at macOS 15, and it refuses one line in Expo's code:
// "sending 'slot' risks causing data races". Expo has a helper for that, UncheckedSendable, and only misses it here.
// shortcut: changes the installed package, delete this file and "postinstall" once Expo has fixed withEncodedValue
import { readFileSync, writeFileSync } from 'node:fs';

const file = 'node_modules/expo-modules-jsi/apple/Sources/ExpoModulesJSI/Runtime/Values/JavaScriptObject.swift';
const before = `    try runtime._withUnsafeGuaranteedRef { runtime in
      try JavaScriptActor.assumeIsolated {
        try encode(JavaScriptValue.Slot(slot), runtime)`;
const after = `    let sendable = UncheckedSendable(slot)
    try runtime._withUnsafeGuaranteedRef { runtime in
      try JavaScriptActor.assumeIsolated {
        try encode(JavaScriptValue.Slot(sendable.value), runtime)`;

const code = readFileSync(file, 'utf8');
if (!code.includes(after)) {
  if (!code.includes(before)) throw new Error('Expo changed withEncodedValue: see the top of scripts/older-xcode.mjs');
  writeFileSync(file, code.replace(before, after));
}
