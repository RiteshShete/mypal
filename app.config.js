// The ios folder is made again after every pull, and would forget your Apple Team. It is read from .env.local, which isn't in Git: docs/IPHONE_BUILD.md, section 2.
module.exports = ({ config }) => ({ ...config, ios: { ...config.ios, appleTeamId: process.env.APPLE_TEAM_ID } });
