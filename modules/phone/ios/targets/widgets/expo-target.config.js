const { light, dark } = require('../../../../../src/theme/tokens.ts');

const color = (pick) => ({ light: pick(light), dark: pick(dark) });

/** @type {import('@bacons/apple-targets/app.plugin').Config} */
module.exports = {
  type: 'widget',
  name: 'myPalWidgets',
  displayName: 'myPal',
  deploymentTarget: '16.4',
  entitlements: {}, // the App Group is copied from app.json
  colors: {
    $accent: color((c) => c.primary),
    surface: color((c) => c.surface),
    inset: color((c) => c.inset),
    track: color((c) => c.track),
    ring: color((c) => c.ring),
    primary: color((c) => c.primary),
    textPrimary: color((c) => c.textPrimary),
    textSecondary: color((c) => c.textSecondary),
    textTertiary: color((c) => c.textTertiary),
    error: color((c) => c.error),
  },
};
