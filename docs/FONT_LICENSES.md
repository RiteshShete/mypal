# Bundled fonts

Both fonts are licensed under the SIL Open Font License 1.1 (free to use and bundle, including commercially, provided the license travels with them).

| File | Font | Source |
|---|---|---|
| `kotlin/app/src/main/res/font/oswald.ttf` | Oswald (variable, wght 200-700) | https://github.com/google/fonts/tree/main/ofl/oswald |
| `kotlin/app/src/main/res/font/mona_sans.ttf` | Mona Sans (variable, wdth 75-125, wght 200-900), by GitHub | https://github.com/github/mona-sans |
| `assets/fonts/Oswald-*.ttf` | Oswald, fixed at weights 300 and 400 | Made from `oswald.ttf` above |
| `assets/fonts/PalSans*.ttf` | Mona Sans, fixed at weights 400, 500 and 600, and at width 75 | Made from `mona_sans.ttf` above |

The files in `assets/fonts` are modified versions: React Native needs one file per weight. "Mona" is a reserved font name, so the licence doesn't allow a modified copy to use it; ours is called Pal Sans.

The type scale follows https://hermesagent.com/ (headings Oswald, body Mona Sans, labels Mona Sans at width 75). That site's third font, Aeonik Fono, is a trial-licence font and is deliberately not used.
