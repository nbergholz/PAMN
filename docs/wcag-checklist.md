# WCAG 2.1 Checklist (Levels A and AA)

Status of Tripping against all 50 success criteria of
[WCAG 2.1](https://www.w3.org/TR/WCAG21/) at levels A and AA, the level that
Directive (EU) 2016/2102 and Real Decreto 1112/2018 require for public-sector apps.
WCAG was written for the web; for a native Android app, criteria are read the way
the W3C note [Guidance on Applying WCAG 2 to Non-Web ICT](https://www.w3.org/TR/wcag2ict/)
suggests (a "page" is a screen, "keyboard" includes hardware keyboards and Switch Access).

**Last reviewed:** 26/11/2026, after the TalkBack check of screen changes (see the course report,
section 7.4). Before that: the accessibility audit (section 7.5), the move of all texts to
`strings.xml` and the Spanish translation.

**How it was checked:** accessibility tree dumps of every screen in the emulator
(`uiautomator`, the data TalkBack reads), a script for touch targets and missing
labels, WCAG contrast calculation for every theme color pair, and a pass at 200 %
system font size. On 26/11/2026 TalkBack 17 itself was run in the emulator and its spoken output
was read from its verbose log while the screens were opened (section 7.4 of the course report). Swiping
from element to element could not be automated (adb's injected gestures and keys bypass TalkBack),
so the full swipe-through and the keyboard pass are still open; criteria that depend on them say
**Not tested** or **Partial**.

| Status | Meaning |
|---|---|
| ✅ Pass | Met, with evidence below |
| ⚠️ Partial | Mostly met; the gap is described |
| ❌ Fail | Not met |
| ➖ N/A | The app has no content of this kind |
| ❔ Not tested | Needs a manual test that has not been done yet |

## Summary

| | A (30) | AA (20) | Total |
|---|---|---|---|
| ✅ Pass | 19 | 16 | 35 |
| ⚠️ Partial | 1 | 0 | 1 |
| ❌ Fail | 0 | 0 | 0 |
| ➖ N/A | 7 | 3 | 10 |
| ❔ Not tested | 3 | 1 | 4 |

Open items, most important first:

1. **Keyboard and Switch Access** (2.1.1, 2.1.2, 2.4.3, 2.4.7): not tested yet.
2. **Full TalkBack swipe-through** (1.3.2, 2.4.3): reading order looked right in the dumps but
   has not been confirmed by swiping with TalkBack, including the map's "Show trip …" actions
   (TalkBack does announce "Actions available" on the map). Needs a person with the emulator or a
   phone.
3. **Focus after Back** (2.4.3): returning from a screen puts TalkBack's focus on the first element
   of the previous screen (back arrow, search field or activity bell), not on the element that
   opened the screen. Usable, but the user has to find their place again.

## 1. Perceivable

| # | Criterion | Level | Status | Evidence / notes |
|---|---|---|---|---|
| 1.1.1 | Non-text Content | A | ✅ Pass | Every meaningful icon and image has a `contentDescription`; decorative ones (avatar initial, avatar photo next to the username) are hidden. Photos are described by position, place and the user's caption. The map pins are drawn by MapLibre and invisible to TalkBack, so the map describes itself and offers each trip as an accessibility action (audit A2). |
| 1.2.1 | Audio-only and Video-only (Prerecorded) | A | ➖ N/A | No audio or video. |
| 1.2.2 | Captions (Prerecorded) | A | ➖ N/A | No video. |
| 1.2.3 | Audio Description or Media Alternative | A | ➖ N/A | No video. |
| 1.2.4 | Captions (Live) | AA | ➖ N/A | No live media. |
| 1.2.5 | Audio Description (Prerecorded) | AA | ➖ N/A | No video. |
| 1.3.1 | Info and Relationships | A | ✅ Pass | Screen and section titles and each stop are headings (A6); a label and its switch form one element (A4); the like count is the button's state (A8); form fields have labels. |
| 1.3.2 | Meaningful Sequence | A | ⚠️ Partial | The order of the accessibility tree follows the visual order on every screen dump; not yet confirmed by swiping through with TalkBack. |
| 1.3.3 | Sensory Characteristics | A | ✅ Pass | Instructions do not rely on shape, position or sound alone. The empty map's "Tap + to add your first trip" names the button by its visible symbol, and the button also has the label "Add trip or location". |
| 1.3.4 | Orientation | AA | ✅ Pass | The app does not lock the orientation (no `screenOrientation` in the manifest). The landscape layout has not been reviewed visually. |
| 1.3.5 | Identify Input Purpose | AA | ✅ Pass | The account fields declare their purpose to autofill services and password managers (`ContentType`): login (username or e-mail, password), register (full name, new username, e-mail, new password) and the profile and password fields in Settings. Trip and search fields hold no personal data, so they have none. |
| 1.4.1 | Use of Color | A | ✅ Pass | A selected trip on the map grows and gets a halo, not only a color; unread activity says "New"; the selected pin color shows a check mark; errors are written out. |
| 1.4.2 | Audio Control | A | ➖ N/A | The app plays no sound. |
| 1.4.3 | Contrast (Minimum) | AA | ✅ Pass | All text pairs of both themes measured at 4.5:1 or more (lowest: 4.64:1 for `OrangeDark` on `OrangeContainer`). Disabled controls are exempt. |
| 1.4.4 | Resize Text | AA | ✅ Pass | Every screen checked at 200 % system font size: nothing is lost; long texts end in "…" with the full text on the detail screen; the badge digit no longer gets cut off (A10). |
| 1.4.5 | Images of Text | AA | ✅ Pass | All text is real text. The onboarding screenshots contain text, but they illustrate the page, the same information is in the page text, and each has a description. |
| 1.4.10 | Reflow | AA | ✅ Pass | Screens scroll in one direction and reflow at 200 % font size without horizontal scrolling. The map is two-dimensional by nature (exception). |
| 1.4.11 | Non-text Contrast | AA | ✅ Pass | Borders of fields, switches and page dots raised to 3.5:1 (light) and 4.5:1 (dark) (A1); icons use `TextMuted` (5.3:1); pin colors keep 3:1 against their white ring. |
| 1.4.12 | Text Spacing | AA | ✅ Pass | Android has no user setting for letter or line spacing; layouts use flexible heights and grew correctly at 200 % font size, which is the closest test. |
| 1.4.13 | Content on Hover or Focus | AA | ➖ N/A | No tooltips or content that appears on hover or focus. |

## 2. Operable

| # | Criterion | Level | Status | Evidence / notes |
|---|---|---|---|---|
| 2.1.1 | Keyboard | A | ❔ Not tested | Not yet tried with a hardware keyboard or Switch Access. Every map action has a button alternative (zoom buttons, "+" instead of long-press, trip actions instead of pin taps). |
| 2.1.2 | No Keyboard Trap | A | ❔ Not tested | Same as 2.1.1. Dialogs and bottom sheets are Material components with a dismiss action. |
| 2.1.4 | Character Key Shortcuts | A | ➖ N/A | The app defines no single-key shortcuts. |
| 2.2.1 | Timing Adjustable | A | ✅ Pass | The only time limit is the "Undo" snackbar after a removal. It uses `SnackbarDuration.Long`, which Material stretches to the accessibility timeout the user chose in the system settings. |
| 2.2.2 | Pause, Stop, Hide | A | ✅ Pass | Nothing moves or updates on its own: the onboarding pages and photo galleries only change when the user swipes or taps. Loading spinners are exempt. |
| 2.3.1 | Three Flashes or Below Threshold | A | ✅ Pass | No flashing content. |
| 2.4.1 | Bypass Blocks | A | ✅ Pass | Screens are short and have headings (A6), so TalkBack users can jump past repeated content with heading navigation. |
| 2.4.2 | Page Titled | A | ✅ Pass | Every screen shows a title that is a heading. Screens opened on top of another one (new entry, trip, edit trip, someone else's profile, activity, settings, register) are panes (`semantics { paneTitle = … }` on their root), so TalkBack announces their title when they open ("Settings", "Trip", "Profile of niko"); selecting a tab announces the tab ("selected, Profile, Tab, 3 of 3"). Checked with TalkBack on 26/11/2026. |
| 2.4.3 | Focus Order | A | ❔ Not tested | The accessibility tree order is logical in the dumps; needs a keyboard and TalkBack pass. Known gap: after Back, TalkBack's focus starts at the top of the previous screen instead of on the element that opened the screen. |
| 2.4.4 | Link Purpose (In Context) | A | ✅ Pass | Buttons and rows say what they do ("View profile", "Edit trip Iceland", "Show list", "Open profile"). |
| 2.4.5 | Multiple Ways | AA | ✅ Pass | A trip can be reached from the map, the feed, the search, the profile and the activity list. |
| 2.4.6 | Headings and Labels | AA | ✅ Pass | Titles and section headings describe their content (A6); every field has a label. |
| 2.4.7 | Focus Visible | AA | ❔ Not tested | Material components draw a focus indicator; not yet checked with a keyboard. |
| 2.5.1 | Pointer Gestures | A | ✅ Pass | Pinch zoom has zoom buttons, swiping the tour has "Next", swiping photos has next/previous buttons. |
| 2.5.2 | Pointer Cancellation | A | ✅ Pass | All controls trigger on release (Compose `clickable`), so sliding the finger away cancels. |
| 2.5.3 | Label in Name | A | ✅ Pass | Accessible names contain the visible label (e.g. "2 followers" for the counter, "Private profile" for the switch row). |
| 2.5.4 | Motion Actuation | A | ➖ N/A | Nothing is triggered by shaking or tilting the device. |

## 3. Understandable

| # | Criterion | Level | Status | Evidence / notes |
|---|---|---|---|---|
| 3.1.1 | Language of Page | A | ✅ Pass | The app is fully translated into English and Spanish (`values/`, `values-es/`), so its texts match the language the system and TalkBack use. English is the default and Spanish can be chosen in Settings (Android 13+ stores it as the system's per-app language). |
| 3.1.2 | Language of Parts | AA | ✅ Pass | The app's own texts are in one language. In the language choice, "English" and "Español" are marked with their language, so TalkBack reads each in its own voice. Trip and place names are written by users in any language (proper names are an exception). |
| 3.2.1 | On Focus | A | ✅ Pass | Focusing a control never changes the screen. |
| 3.2.2 | On Input | A | ✅ Pass | Typing or toggling never navigates away. The search updates the result list on the same screen; switches apply their setting in place. |
| 3.2.3 | Consistent Navigation | AA | ✅ Pass | The bottom bar is the same on every main screen; back arrows are always top left. |
| 3.2.4 | Consistent Identification | AA | ✅ Pass | The same function has the same label everywhere (shared strings such as "Cancel", "Back", "Like trip"). |
| 3.3.1 | Error Identification | A | ✅ Pass | Field errors appear under the field ("This field is required"); form errors are written out and announced. |
| 3.3.2 | Labels or Instructions | A | ✅ Pass | Every field has a label; the new-entry form says what is still missing ("To save, name the trip, …"). |
| 3.3.3 | Error Suggestion | AA | ✅ Pass | Messages say how to fix the error ("The password needs at least 8 characters", "Enter a valid e-mail address"). |
| 3.3.4 | Error Prevention (Legal, Financial, Data) | AA | ✅ Pass | Deleting a trip, place or photo and logging out ask for confirmation; deleting a trip, removing the profile photo and declining a request can be undone. Deleting the account explains what will be lost and needs the password. |

## 4. Robust

| # | Criterion | Level | Status | Evidence / notes |
|---|---|---|---|---|
| 4.1.1 | Parsing | A | ➖ N/A | Applies to markup; removed in WCAG 2.2 and always met by native apps. |
| 4.1.2 | Name, Role, Value | A | ✅ Pass | Controls expose name, role and state: buttons, switches (A4), radio buttons for pin colors, the like button with its count (A8), the follower counters (A9). |
| 4.1.3 | Status Messages | AA | ✅ Pass | Login, register and Settings messages are live regions (A7); snackbars are announced by Material. |
