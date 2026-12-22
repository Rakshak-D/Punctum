# The point of the day

A *punctum* is the small hole made by a point. In medieval reckoning it was also a quarter of an hour, and in chant it is the plainest single note. Punctum is built on those three meanings: a commit is a hole, a quarter hour is a prick on the dial, and every hole can be played.

It also gives the app its one question. A count says how much was done. It does not say what mattered. So at the end of the day Punctum asks: **what was the point of today?** The answer is one commit, marked with a finger, and it is kept.

## Three ways to take in a day

- **Look.** The day is a disc, read like a clock with twenty-four hours.
- **Listen.** The disc is a music box. Turn it by hand, or let it play.
- **Mark.** Fill the ring beside the commit that was the point.

Everything in the app serves one of these. If it does not, it goes.

## The disc

- The hours run clockwise, in Indian Standard Time. A finished day rests with midnight under the comb. Today rests with the present there, so the disc is a clock as well.
- The day has eight watches of three hours, the eight *pahar*. In each, holes start near the hub and climb to the rim, so a full day draws eight arms. Minutes that are neighbours in time are neighbours on an arm.
- The fine pricks are quarter hours. The ones still to come are not there yet.
- A sliver of the disc is always left between two holes, so that each can be counted.
- The comb stands over midnight with eight teeth, long ones low and short ones high. It is the only thing on the page that does not turn.
- The point is the spot colour inside a ring. The spot colour is used for nothing else, except a refresh that needs attention on the widget.
- A day that has not been read is a dashed ring, never a zero.

## Paper

A sheet is one flat colour, printed in one ink, with one spot colour. There are twelve, one for each month, named for what is in flower or in the air in India: Mustard, Palash, Gulal and so on to Neel. The app wears the paper of the month being read, so the year can be seen from a distance on the roll. A single stock or the phone's wallpaper colours can be chosen instead.

By night the ink becomes the sheet and the paper colour does the printing. `ArtTest` holds every stock, by day and by night, to 4.5:1 for words and 3:1 for the point.

There are no cards, shadows, gradients or glass, and nothing is outlined except something that can be pressed.

## Letters and figures

- Words are **Atkinson Hyperlegible Next**, in sentence case. Times, repositories and hours are **Atkinson Hyperlegible Mono**. Both were made for the Braille Institute, for readers of small marks.
- Large figures are not a font. They are pricked hole by hole along a single stroke (`art/Prick.kt`), wide where the stroke runs down and fine where it runs across. When a number changes, its holes move to their new places.

## Sound

- Every sound is worked out on the phone from the way a clamped steel bar rings. Nothing is recorded.
- The time in a watch picks the note: later is higher. Each watch has the scale of a raga given to those hours in one common reading. Teachers differ, and About says so.
- Empty time is folded. A long gap is a rest, not a silence to sit through.
- Punctum sounds only when the disc is turned or played, never by itself. A phone on silent stays silent unless headphones are in, and the disc still turns and ticks.

## Motion

The disc has weight: it runs on when let go, and slows. A hole that passes the comb gives off a ring and its tooth shakes. The paper changes colour when the month does. That is all the movement there is, and each part has a still equivalent when animation is off. Widgets never move.

## Hands

- A stroke round the disc turns it. A stroke towards or away from its middle scrolls the page.
- The number plays the day. The ring marks the point. A commit opens on GitHub.
- Everything that can be pressed is at least 48 dp, says what it is, and has a visible keyboard focus. The disc offers previous and next commit, and previous and next day, to a screen reader.

## Words

Short, plain and literal. One heading, at most one line under it. Say what is known and what is not: "Not read yet" is not "A rest", and a number that may be too low has a +.
