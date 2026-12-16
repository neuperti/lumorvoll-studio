# 4.0 addendum: YouTube thumbnails for each content item (Luca, 16 Dec 2026 09:23)

Ask: "use the YT thumbnails for each piece of content in both apps".

## Source (no API key needed)
For a content item with a YouTube post, take the video id from its URL (youtube.com/shorts/<id>, watch?v=<id>, youtu.be/<id>).
- Image: `https://i.ytimg.com/vi/<id>/maxresdefault.jpg` (1280x720). Fallback chain on 404 or the 120x90 placeholder: `hq720.jpg` → `hqdefault.jpg` (480x360, has letterbox bars: crop them).
- Shorts: maxresdefault is Luca's custom vertical thumbnail pillarboxed in 16:9 with blurred sides. Show the centre 9:16 crop (x from (W − H·9/16)/2, full height) → the clean vertical thumbnail. Do NOT use oardefault/oar2: those are an auto video frame, not his thumbnail (checked 16 Dec on soZAc3G4hhg).
- Long videos: maxresdefault as is (16:9).
- No YouTube post → no image; keep the current kind tile (monochrome glyph on raised surface), same size, so rows don't jump.

## Where
- Numbers › Top content rows (by content and by post): shorts 9:16 at 36x64, long 16:9 at 64x36, radius 8, left of the title.
- Content detail / post detail header: shorts 9:16 at ~96x170 left of title + hero numbers; long: full-width 16:9 banner (radius 18) above the title.
- Today › Latest reel card: 9:16 thumb ~52x92 left of the title block (Mac a bit larger).
- Schedule rows whose content already has a YouTube post: small thumb (24x42 short / 42x24 long) right of the time. Today's cue sheet stays without thumbnails (calm).
- Spotlight content results, Inbox focus card ("on <post>" line gets a 24x42 thumb), Hidden items, content picker sheets (link/merge).
- OS widgets: Latest reel M and Top content M/L show the thumb (pre-render into the snapshot as a small file next to widgets.json; widgets never fetch).

## Caching and behaviour
- Disk cache keyed by video id + variant, max-age 24 h (Luca refreshes thumbnails), revalidate with If-Modified-Since/ETag; memory cache for lists. Download the 9:16 crop once and store the cropped result.
- Load lazily, fade in 150 ms over the kind tile; never block a list.
- Rounded corners and a 1 px hairline border so dark thumbnails don't melt into the Stage background.
- Accessibility: decorative (no content description) because the title is next to it.
- Privacy: only i.ytimg.com is contacted, no cookies.

## Done means
Screenshots of Numbers, content detail (short + long), Today reel card, Spotlight with real thumbnails, dark and light. Add the version and folder to the usual message to this thread.
