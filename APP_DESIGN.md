# Interlude product and visual design

Interlude is a single-screen Android TV launcher for checking the time, finding apps, and opening them. It has no advertising, recommendations, accounts, news, themes, manual sorting, Dock, screensaver, or automatic launch of other apps. Most of the screen belongs to apps.

## Layout

The upper left shows the clock, Gregorian date, and Chinese lunar date. Inputs, Network, and Settings sit at the upper right. A five-column app grid sits below the header. Each app name appears once below its tile, on one line with ellipsis when necessary. There is no large selected-app title or reserved title area.

Moving down from a header button returns to the last selected app. When there are no displayed apps, the app area remains empty and Settings remains reachable. Initial loading is also blank, with no placeholder or loading text.

## Appearance and typography

The background is black with white and gray text. A soft radial glow follows the selected artwork's accent color, transitioning over 650ms; its main opacity is 28%, fading through 8% to transparent.

App tiles use 16dp continuous corners with 0.6 smoothing. Focus scales a tile to 1.1, lifts it by 3dp, and draws a 1.5dp white border at 96% opacity directly along the same outline, without a gap. At rest, the glass rim catches light at the upper left and lower right, with dimmer sides. A fine 0.5dp inner shade (15% black at rest, intensifying to 32% black on focus) keeps the edge readable over light banners. A restrained upper-left sheen and translucent dark substrate give tiles and header buttons a glass finish. Artwork stays sharp, and labels remain outside the glass. There is no live blur, refraction, wallpaper, or continuous shimmer. Tile names keep Normal (400) weight in both states, avoiding a change in glyph width; their opacity transitions from 78% to full white without a size change. Glass, lift, and label emphasis match the configured native TV Surface scale: 300ms on focus, 500ms on unfocus, using cubic-bezier (0, 0, 0.2, 1). Native pressed/released scaling remains under TV Surface control. Header buttons retain their circular shape, scale to 1.08, and use a 1.5dp white focus border at 90% opacity. Buttons are 44dp with 20dp icons and 12dp spacing; resting icons sit at 82% white and rise to full white on focus.

The glass finish combines [CleanYourTV](https://github.com/Gathin23/cleanyourtv/tree/main/launcher)'s restrained sheen and rim treatment with [Aerial](https://github.com/pengchujin/aerial-tv)'s continuous-corner construction. Native TV surfaces still handle focus, scaling, clicks, and long presses. No glass settings, theme framework, extra dependencies, or background work are added.

The header and grid share a unified 56dp horizontal safe margin, with 28dp top page padding. The grid uses 18dp horizontal and vertical spacing and 28dp bottom padding. A 10dp focus inset and a 36dp fade region form the grid's 46dp top padding directly below the header, keeping all resting edges aligned with the header while leaving 56dp horizontal clearance for focused scaling. When scrolled, the 36dp fade mask ends 10dp above the original first-row edge, while native TV focus scrolling keeps focused tiles below the top fade.

The clock uses bundled Inter Light at 48sp with a 60sp line height and -1.5sp tracking. Its OpenType tabular-number and case-sensitive punctuation features keep digits stable and center the colon without a manual baseline offset. The English date uses Inter Regular at 14sp, 20sp line height, 1sp tracking, and 75% white. Only these two unmodified font weights are bundled; no italic, variable font, or additional script font is included.

App names, fallback initials, and the Chinese lunar date use the Android system font without an explicit font family. The lunar date uses 14sp, 20sp line height, 0.5sp tracking, and 60% white. Date lines have a 4dp gap. The clock and date group are vertically centered; the 1dp by 32dp separator uses 20% white and has 16dp on either side. Font padding is disabled for clock/date text using the standard Compose text setting. Tile names use the system font at 16sp with a 24sp line height, centered line-height distribution, no extra font padding, and standard baseline padding of 25sp above / 5sp below; fallback initials use 36sp with a 44sp line height.

All sizes follow native Android sp scaling; there is no density or font-scale override. Screenshot comparisons use the default system font settings. Separate large-font checks are stress tests.

## Clock and calendar

Time uses 24-hour `HH:mm` without seconds. The Gregorian line shows an uppercase English weekday and date, such as `MONDAY 26 OCTOBER`. The lunar line retains traditional Chinese sexagenary-year, month, day, and leap-month notation. It handles lunar new year, month lengths, and leap months.

Time and date follow the system clock and time zone. Updates follow system minute ticks, time changes, and time zone changes while the home screen is STARTED and pause when it leaves that lifecycle state. Returning updates the display.

## App discovery, artwork, and sorting

The launcher shows one entry per launchable package, preferring TV entries over ordinary entries and excluding itself. Apps refresh on return and after package changes; a failed launch also refreshes the list.

Landscape TV banners fill the tile using proportional cropping. Square or portrait artwork declared as a banner is displayed like an ordinary icon, with 16dp padding and proportional fitting. Artwork retains its original aspect ratio when reduced to a thumbnail. Missing or unreadable artwork does not remove a launchable app: the first complete Unicode character of its name is used instead.

Apps opened from Interlude sort by most recent successful launch. For unused apps (or equal timestamps), package priority comes first: `com.gitvdemo.video` (银河奇异果), `com.cibn.tv` (酷喵), `com.ktcp.video` (云视听极光), then `com.hunantv.market` (芒果TV). Remaining names beginning with a Chinese character sort by Chinese pinyin collation, followed by other names in case-insensitive alphabetical order. Package identity resolves equal names deterministically. This is local launch history, not system-wide usage history. Apps removed from Home use the same ordering. Clock rollback and rapid launches cannot reverse recorded recency.

## Navigation and focus

Use the D-pad to move focus and short-press OK to open. Initial focus goes to the first visible app, or Settings if none exists. Moving up from the first app row reaches Inputs; moving down from a header button returns to the last selected app.

The list scrolls with focus. Scrolled-out tiles fade only above the first row's original top edge. Focus follows app identity across refreshes and reordering. If an app disappears, focus moves to an available app or Settings.

Home refreshes ordering and selects the first displayed app. It does not close an already expanded hidden section. Back preserves focus, scroll position, and expansion of all apps, consumes the event without exiting, and does not manipulate Toasts. Actual Home delivery depends on the TV's default-launcher settings and must be checked with its Home key.

## Home apps and all apps

Hold OK on a Home app to remove it from Home immediately, without a menu or confirmation. The app remains installed. Focus moves to the next Home app, then the previous app if necessary, or Settings when none remain. Remaining repeats and key-up from that long press cannot open or remove the next app.

Hold Settings to show all apps and focus the first app removed from Home in the existing sort order. Removed apps begin on a new row after Home apps separated by a subtle 1dp hairline divider (12% white), even if the preceding row is incomplete. Their artwork is grayscale with subdued resting opacity (72% rising to 92% on focus) and dimmed labels (54% rising to 92% on focus); a 3dp indicator dot below Settings marks the expanded state. Short-press still opens them without adding them back to Home. Hold OK to add one back; focus follows it to its position among Home apps. Adding the last removed app ends the expanded section.

Hold Settings again to return to Home apps and focus the first Home app, or Settings if Home is empty. Switching the displayed range is silent and does not cancel, replace, or retrigger any existing Toast. Explicit focus targets take priority over initial scrolling and transient focus events; an offscreen target is scrolled into layout before requesting focus.

When all apps are already on Home, holding Settings preserves the view and Settings focus and shows a native short Toast. Expansion is temporary and resets on process restart. Back preserves expansion, focus, and scroll position.

Project-owned action messages and spoken descriptions are English; app labels and the lunar calendar keep their original language. The only Toasts are `Removed from Home: <app>`, `Added to Home: <app>`, and `All apps are already on Home`. Header descriptions are Inputs, Network, and Settings; tiles use `Open <app>`.

Toasts are dismissed by Android. A subsequent operation that produces a Toast replaces the prior Toast; Back and range switching do not manipulate it. The last app uses the same wording as any other app. Opening failures are silent; failed app launches refresh the catalog and do not record successful use.

## System buttons

- Inputs calls only `com.android.tv.action.VIEW_INPUTS`. There is no fallback to an input configuration page.
- Network opens system network settings, falling back to general settings when unavailable. Ethernet uses its own icon; otherwise Wi-Fi is shown. Disconnection dims the icon (38% resting, 62% focused). There is no generated network-status text or Internet validation.
- Settings opens system settings on short press and manages expansion of all apps on long press.

System pages belong to the TV and vary by manufacturer. Returning preserves the relevant header focus. Icon buttons and app tiles retain short spoken descriptions that tests can reuse; no extra accessibility layer is added.

## Local data and permissions

Home selections and successful launch history stay on the device and survive app updates. Uninstalled apps leave no local records. Clearing app data removes this history. There is no account sync, database, or network backup.

There is no permanent service, app/network polling, Internet permission, usage-access permission, or accessibility permission. The stock launcher stays enabled. Engineering constraints, local record keys, cache rules, and license packaging are maintained in [AGENTS.md](AGENTS.md).

## App identity

The launcher mark shows two open stage curtains surrounding a quiet central opening, referring to an interlude between viewing sessions. The identity uses pale curtains on deep navy. Android uses an adaptive icon with the supplied mark centered inside its safe area; the system supplies the outer mask. The 16:9 TV banner shows the same mark on its supplied background. The packaged sizes in `app/src/main/res/mipmap-*` are lossless downscales of the supplied artwork without cropping, recolouring, or recompression, and the adaptive foreground keeps the mark inside the 66dp safe circle. The 256x256 `logo.png` at the repository root is the README mark only; it keeps the rounded navy square and drop shadow of the supplied artwork, downscaled without change.

The app is sideloaded, so no store upload asset is kept.
