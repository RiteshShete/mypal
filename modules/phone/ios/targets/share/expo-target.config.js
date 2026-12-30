/** @type {import('@bacons/apple-targets/app.plugin').Config} */
module.exports = {
  type: 'share',
  name: 'myPalShare',
  displayName: 'myPal', // the name in the share menu
  deploymentTarget: '16.4',
  entitlements: {}, // the App Group is copied from app.json
};
