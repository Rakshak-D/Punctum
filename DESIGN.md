# The reading desk, lit

Punctum is a pocket version of a teleprinter operator's desk: a sheet of punched paper moving through a reader, lit from behind. Time runs down the sheet and dates run across it. The paper is real: its holes are cut clean through, and whatever lies behind the sheet shows through them.

## Atmosphere

- The field behind the paper is a **dusk of colour**: a quiet ground (#0B0A09 in dark, #E9E1D3 in light) lit by three soft lights drawn from the palette's accent, its second accent and their mix. It is a pure function of position (`Aurora`), so it is drawn from a 36-column grid and stretched, shifts a few pixels as pages change, and can be unit-tested for contrast.
- The masthead is printed straight on the dusk. Its ink and a thin scrim at the very top are chosen by calculation so every palette keeps at least 4.5:1 against the brightest light (`AtmosphereDeviceTest`). Nothing else is printed on the field: every other mark sits on paper.
- The paper is opaque everywhere except the holes. Never back it with a flat fill; a hole that shows black is a bug. Each hole carries a hairline ink rim so it still reads where the dusk and the paper happen to match.
- Gradients live only in this field and in the widget picker's miniatures of it. Cards, shadows and glass are not used: paper, holes, pawls and ink.

## Materials

- Ember uses paper #F4EEE3, ink #1C1A16, vermilion #B73717 and muted ink at 72%. Dark reverses to #181612, #F1EBDF and #FF7A4A. Alternate stocks use the existing palette pairs and system tones.
- Fraunces for figures and headlines, JetBrains Mono for the scale and mechanical labels, Instrument Sans for prose and commit titles. A 1.25 type scale from 10 sp with optical adjustments for the variable numerals.
- A 4 dp unit, 24 dp sheet margins, 12 dp gutters and 28 dp sheet corners. Hairlines only at material boundaries.

## The language of the tape

A first-time viewer should be able to read the tape from the tape alone.

- **A column is a day. Eight rows are three hours each**, midnight at the top, in Indian Standard Time.
- **A hole is an interval with commits; its size is how many** (one to four). A faint dimple is a quiet interval. A **dashed strip** is a day not read yet, which is not the same as quiet.
- **Two fine round marks register the weekend at the upper edge.** A notch at the top and bottom edge marks every Monday, with its date beneath. There is no centre line: nothing on the tape suggests a track to follow.
- **The reader.** Two pawls close on the day being read and its holes fill with the accent. Touching a hole reads that interval alone; the other intervals dim. Today keeps a solid tick at the edge when another day is being read, and its count stays printed.
- A number ending in + counts what is indexed so far. A dash means nothing is known.

## The Disc

The widget's second design rolls the tape into a reel. Its outer ring is the newest visible day. Each ring has a 24-hour dial (midnight at the top, as on the tape). A single punch sits at its minute. Neighbouring punches join into round-ended slots, including across midnight. Count every commit in the figure. Leave at least 6 dp between ring centres and use one ring when space is tight. The reader follows the selected groove in accent ink. It is stepped with ‹ › and returns with the label between them. Everything the tape widget promises (real holes, per-widget day, truthful unread days, accessible labels) the Disc keeps.

## Words

Pictures first. A screen carries a headline, at most one line of explanation, and the state it needs to be honest (offline, partial, unread). Method, privacy, limits and licences belong in **About**, drawn as a key in the tape's own language. Empty and waiting states are drawn with the same feeding tape as the rest, not described.

## Motion

Movement shows a change of reading, an arrival or an opening, and nothing else: holes punch in when the day reader opens, a reading head sweeps the tape when a sync finishes, a new commit's hole pulses once, the Rhythm reader glides to the busiest hour, and the dusk drifts as pages change. Each has a static equivalent when animation is off. Widgets never animate and never refresh on a timer: they redraw on a sync, a tap, a size change and at IST midnight.

## Accessibility

A two-tone keyboard focus outline stays visible on both sides of the sheet. Every drawn control has a spoken label and an action; every chart reads out on touch or by custom action. Check narrow and wide captures, landscape, launcher resizing and enlarged type.

## Handling the paper

Reserve the margins for registration and keep readouts clear of the holes. Trail prints each topic and count on a line above its punches. Its key stays in reach while the paper moves underneath. Vertical movement feeds the sheet, horizontal movement reads a row and a tap chooses on release. Bound the moving light to the extra paper width, and centre it when motion is off.

## Rhythm · maintenance 1.0.1

Give the 24 columns a single hour scale, from 00 through 23. Keep every hourly stack directly under its column. Set the seven weekday totals as right-aligned figures behind a fine registration rule headed TOTAL. The punched grid and the numbers share a baseline per day. Use the existing muted scale ink and the stock's accent for the reading. Reserve a row for the key so the paper never jumps. At narrow widths, trim the margins before compressing the grid and show fewer intermediate hour labels.

A stroke may turn from inspection into scrolling. Release the reader on a turn, keep the paper moving under the finger and let the pager handle blank margins. A manual choice takes precedence over the arrival glide and survives scrolling off the sheet. Retain all three existing typefaces and the stock, atmosphere, radii and spacing above.
