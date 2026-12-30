const MAX_CHARS = 20_000;

/** What the share screen passes on: the text and links of the item, and what the other app said about it. */
export type Shared = { texts: string[]; links: string[]; said: string[] };

/** The text to keep, its link, a title and the type, or null if there is nothing in it. Shared text is untrusted: it is only stored. */
export function parseShared({ texts, links, said }: Shared) {
  const parts = [...texts, ...links].filter((p, i, all) => !all.some((other, j) => j !== i && other.includes(p) && (other !== p || j < i))); // apps often send the link twice
  // beside a link, what the app said is the page's title; without one it is the message itself
  const about = said.map((s) => s.trim()).filter((s) => s && !parts.some((p) => p.includes(s)));
  const title = parts.length && links.length && !about.some((s) => s.includes('://')) ? about.join(' ') || null : null;
  const text = (title ? parts : [...about, ...parts]).join('\n').replace(/[ \t]+/g, ' ').replace(/\n{3,}/g, '\n\n').trim().slice(0, MAX_CHARS);
  if (!text) return null;
  const url = text.match(/https?:\/\/[^\s<>"]+/)?.[0].replace(/[.,;:!?)\]}'"]+$/, '') ?? null;
  return { text, title, url, type: typeOf(url) };
}

function typeOf(url: string | null) {
  if (!url) return 'message';
  const host = url.split('/')[2].replace(/^www\./, '').toLowerCase();
  if (host === 'youtu.be' || host.endsWith('youtube.com') || host.endsWith('vimeo.com')) return 'video_link';
  if (['spotify.com', 'podcasts.apple.com', 'pca.st', 'overcast.fm'].some((h) => host.endsWith(h))) return 'podcast_link';
  return 'article';
}
