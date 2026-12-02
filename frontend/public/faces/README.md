# Interviewer faces

The local face catalog: 50 photo-realistic professional headshots, all AI-generated, so none of them is a real
person. They're listed with their origin, ethnicity, gender and apparent age in `index.json` here, which the app
loads at startup (`src/faces.ts`).

| Origin   | Women | Men | Ethnicities                 |
|----------|-------|-----|-----------------------------|
| American | 7     | 7   | white 3, Black 2, Latino 2  |
| British  | 5     | 5   | white                       |
| Indian   | 8     | 8   | Indian                      |
| Japanese | 5     | 5   | Japanese                    |

The faces, `index.json` and `interviewer.png` are committed; only the Gemini source grids (`gemini/`) are git-ignored.

## The current set (Gemini)

Made with Google Gemini, one new chat per group, each asking for a single 4 × 2 grid of square headshots ("2048 × 1024,
4 columns × 2 rows of 512 × 512 tiles, no gaps, ... a different Indian male IT professional, ages 28 to 55 ... plain
light grey background, business casual attire, photorealistic"; the American grids name the ethnicity tile by tile).
The grids are kept locally in `gemini/` (not committed). Each tile was cut out, picked by eye, and given an apparent age in `index.json`.
Gemini's small sparkle mark is left as it is. To redo a group, generate a new grid the same way, cut its tiles
(each is a quarter of the width by half the height) and update the matching entries in `index.json`.

`interviewer.png` is not part of the catalog: it's the demo candidate's camera picture, fed to the screenshot
browser as a fake camera.

## Free fallback (This Person Does Not Exist)

`python3 -I scripts/fetch-faces.py` (from `frontend/`) fills any missing slot with a GAN face from
https://this-person-does-not-exist.com. That site allows personal, non-commercial use, its filters are loose (its
Indian filter returns mostly children) and it repeats faces, so look through what you get and delete and refetch
what doesn't fit. Its faces have no `age`, so age matching is skipped for them.

## How a face is chosen

An interviewer with an uploaded photo always shows that photo. Otherwise the face follows their voice (or the default
voice the app gives them): the voice's gender, and its accent's origin (US and Canadian English: American; British,
Irish, Australian, New Zealand and South African English: British; Indian English: Indian; Japanese-accented English:
Japanese). Other accents match by ethnicity: other East and South-East Asian accents get Japanese faces, Nigerian,
Kenyan and Tanzanian English get Black faces, Latin American Spanish and Brazilian Portuguese get Latino faces, and
European, Russian and Turkish accents get white faces. Then the age: the three faces nearest 22 + the interviewer's
years of experience. Among those the pick is random but fixed by the interviewer's id, so a person keeps their face.
Without the catalog the app falls back to illustrated DiceBear avatars.
