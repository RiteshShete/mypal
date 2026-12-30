import assert from 'node:assert/strict';
import { test } from 'node:test';
import { parseShared } from './share.ts';

const text = (...texts: string[]) => parseShared({ texts, links: [], said: [] });

// the same cases as the Kotlin app's ShareIntentParserTest
test('blank is nothing', () => assert.equal(text('  \n '), null));
test('a plain message', () => assert.deepEqual(text('great idea'), { text: 'great idea', title: null, url: null, type: 'message' }));
test('a link ends before punctuation', () => {
  const item = text('look (https://example.com/post).')!;
  assert.equal(item.url, 'https://example.com/post');
  assert.equal(item.type, 'article');
});
test('videos and podcasts', () => {
  assert.equal(text('https://youtu.be/abc')!.type, 'video_link');
  assert.equal(text('https://open.spotify.com/episode/1')!.type, 'podcast_link');
});
test('length is capped', () => assert.equal(text('a'.repeat(20_500))!.text.length, 20_000));

// how iPhone apps share
test('Safari: a link and the page title', () =>
  assert.deepEqual(parseShared({ texts: [], links: ['https://example.com/'], said: ['Example Domain'] }), { text: 'https://example.com/', title: 'Example Domain', url: 'https://example.com/', type: 'article' }));
test('an app that sends the same link as text and as a link', () =>
  assert.equal(parseShared({ texts: ['Watch this https://youtu.be/abc'], links: ['https://youtu.be/abc'], said: ['Watch this https://youtu.be/abc'] })!.text, 'Watch this https://youtu.be/abc'));
test('the same link twice', () => assert.equal(parseShared({ texts: ['https://a.b/c'], links: ['https://a.b/c'], said: [] })!.text, 'https://a.b/c'));
test('Notes: only what the app said', () => assert.deepEqual(parseShared({ texts: [], links: [], said: ['Buy milk'] }), { text: 'Buy milk', title: null, url: null, type: 'message' }));
