# World End

An Android app for when the power, the internet, the phone network or the systems we lean on stop working. It needs no internet, ever. The app is about 8 MB, nearly all of it the map.

**Install:** download [WorldEnd.apk](release/WorldEnd.apk) on your phone, open it, and allow installing from that source. Android 6 or newer. After that it can be passed from phone to phone with *Tools > Give this app to someone*.

## What is in it

- **Now:** daylight left, battery left, torch, SOS, and "What is wrong?" answered in one tap. Once something has started, it counts the days and shows the advice for that stage.
- **Offline map** of Cranleigh, Surrey: every road, path, stream and wood for 25 km around, and main roads, railways, towns and hospitals across the South East. It finds the nearest water tap, hospital, pharmacy, defibrillator and more, and any street by name. It does not plan routes.
- **55 guides** with search: first hours, systems down, faked messages, water, first aid, warmth, food, sanitation, people, radio, navigation, power, and hazards.
- **17 tools:** map, place finder, torch, SOS light and whistle, Morse, big sign, compass, GPS position and saved places, sun and moon, CPR beat, time log, bleach doses, days of supplies left, stock list, battery plan, storm distance with air pressure, and sharing the app.
- **My plan:** medical card, contacts, code word, checklist, notes, and backup. All of it stays on the phone.


## How it saves battery

- No services, background work, notifications, or network permission. When it is not on screen, it does nothing.
- Pages are still. A page being read draws no frames, which the device test measures.
- *Saver* colours are pure black and yellow with a blue channel of zero, so OLED screens leave blue pixels off. *Night* is red and dims the screen. *Daylight* is black on white, for bright sun.
- It asks for the screen's lowest refresh rate. GPS, compass, pressure, sound and light run only while you use them, and GPS stops by itself.

## Where the advice comes from

First aid follows the Resuscitation Council UK and European Resuscitation Council 2025 guidelines, and NHS advice on burns. Water, food and carbon monoxide advice follows US CDC, EPA and Ready.gov. Guides checked against a named source say so at the bottom. The rest is widely taught general practice and has not been reviewed by a professional. It does not replace training or a doctor.

## The map

`tools/make_map.py` turns OpenStreetMap files into `map.bin` and `places.txt`. To refresh it or move it elsewhere, run *Actions > Make the offline map*, then build a release. Map data © OpenStreetMap contributors, under the [Open Database License](https://www.openstreetmap.org/copyright). Volunteers make it, so check anything vital in person first. Emergency department labels are theirs too.

## Changing it

- `app/assets/guides.txt` holds every guide in plain text. `@` starts a guide (id | category | title | search words), `=` is the summary, `#` a heading, `+` a numbered step, `-` a point, `!` a warning, `?` a source, `>` a link to a guide, `$` a link to a tool.
- `./build.sh` checks the calculations and every link, then builds the app. It uses no Gradle and no libraries, and it refuses to build if a network permission gets in.
- Each push builds the app and drives it on Android 6 and Android 15 emulators (`app/test/device.py`). Screenshots go to the [`screens`](../../tree/screens) branch.
- To release: raise `VERSION`, then run `build.sh` with `KEYSTORE` and `KEYSTORE_PASS` set. The key is not in this repository. Without the same key, a new version cannot install over the old one; use *My plan > Back up and restore* first, then uninstall.

Font: Atkinson Hyperlegible Next, by the Braille Institute, under the SIL Open Font License (`app/assets/font-license.txt`).
