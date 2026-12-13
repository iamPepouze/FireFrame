# FireFrame

A home screen for Fire TV that takes the place of Amazon's. This glossary covers the words used for what the user arranges on it.

## Language

### The dock

**Dock**:
The row of apps and folders the user keeps on the home screen, in the order they chose. The interface shows it to users as "Home" ("Add to Home", "Remove from Home").
_Avoid_: Home row, favourites, launcher bar

**Dock entry**:
One place on the Dock: an app or a Folder.
_Avoid_: Tile (a tile is how an entry is drawn), slot, item

**Full order**:
The Dock's saved order, Hidden apps included.
_Avoid_: Saved dock, real dock

**Shown dock**:
The Full order minus Hidden apps and minus Folders with nothing to show: what the user actually sees.
_Avoid_: Visible dock, current dock

**Folder**:
A Dock entry that groups apps under a name. An unnamed Folder is called "Folder N", in the user's language. Folders never contain other Folders.
_Avoid_: Group, stack

**Hidden app**:
An installed app the user has taken out of all of FireFrame's lists. It keeps its place in the Full order, so it comes back there when shown again.
_Avoid_: Removed app, disabled app

**Remove from Home**:
Taking an app off the Dock for good. Unlike a Hidden app, it stays in the app drawer and keeps no place.
_Avoid_: Hide (a different action), delete

**App drawer**:
The full list of installed apps, Hidden apps left out. It opens from the grid button at the top right of Home.
"All apps" is only an on-screen label (the drawer's header, the "Down opens all apps" setting): don't use it as a term in the docs.
_Avoid_: All apps, app list, launcher grid

**Move mode**:
The state, started by holding OK on a Dock entry, in which that entry is picked up and moved or merged into a Folder.
_Avoid_: Edit mode, drag

### The two home screens

**Overlay**:
The copy of the home screen FireFrame draws over Amazon's home screen the instant it opens, before the FireFrame app itself can appear.
_Avoid_: Cover (that's the act of showing it), popup

**App screen**:
The home screen inside the FireFrame app itself. It and the Overlay must always show the same Dock.
_Avoid_: Main activity, launcher

### Keeping Home on FireFrame

**Amazon home screen**:
Amazon's own launcher, which Fire TV won't let anyone replace or turn off. FireFrame keeps it out of sight.
_Avoid_: Stock launcher, Fire TV home

**Home takeover**:
Everything FireFrame does so that Home, or leaving an app, lands on FireFrame and not on the Amazon home screen.
_Avoid_: Home hijack, launcher replacement

**Cover**:
To show the Overlay over the Amazon home screen the moment it comes to the front, and open the App screen behind it.
_Avoid_: Block, hide Amazon

**Pause**:
A stretch of time in which FireFrame doesn't Cover, started on purpose (for example "Amazon home screen" or Fire TV settings in FireFrame's menu). It ends on Home, when another app opens, or after ten minutes.
_Avoid_: Disable, safe mode

**Crash guard**:
After 3 crashes within 5 minutes, FireFrame stops Covering, the Quick menu and the Boot start for one hour, or until the user opens it from the app list or it is updated. This is not a Pause: it lasts an hour, not ten minutes, and Home doesn't end it.
_Avoid_: Safe mode, pause

**Boot start**:
FireFrame opening itself once the TV has finished starting up, but only if the Amazon home screen is still in front (or nothing is known yet): it never jumps over an app the user has already opened. It is not a Cover, and the Crash guard stops it. After an update, FireFrame opens itself whatever is in front.
_Avoid_: Autostart, boot launch

**Quick menu**:
FireFrame's own menu for a long press on Home, shown over Amazon's (profiles, apps, sleep, mirroring, settings).
_Avoid_: HUD, Home menu

### Night mode

**Night mode**:
A warm, dark veil over FireFrame (and, if chosen, over other apps) for the evening. Off, Manual (on and off with the moon button), Schedule (on between two hours) or Sunset (on from sunset to sunrise in the City, all day in a polar night, never in a midnight sun).
_Avoid_: Dark mode, dimming, night veil (the veil is how it is drawn)

**Moon override**:
On Schedule or Sunset, a press of the moon button that goes against the schedule until the current night or day ends. Then the schedule is followed again.
_Avoid_: Manual night, toggle

### From the internet

**City**:
The one place the user picked, from the places that match a name they typed, for what depends on where the TV is: the Weather line and Night mode's Sunset. Shown with its region and country, so two places with the same name ("Vienna, Austria" and "Vienna, Virginia, United States") are different Cities. Its name, region and country are in FireFrame's language. Picking it turns neither on.
_Avoid_: Weather city, location

**Weather line**:
The current weather shown after the date ("Cloudy  12°C"), for the City. Hidden when weather is off, no city is set, or the reading is too old to trust.
_Avoid_: Forecast, weather widget

**Sun times**:
Sunrise and sunset in the City for the next 16 days, asked for once a day while Night mode is on Sunset. Until they are known, Sunset follows Night from and Night until.
_Avoid_: Sun schedule, daylight

**Picture of the day**:
A wallpaper source: one new picture a day from Wikimedia Commons or from NASA, shown with a credit line. Only pictures wide and big enough for the TV are kept.
_Avoid_: Daily, APOD, wallpaper of the day

**Release**:
A numbered version of FireFrame published on GitHub with its APK, signed with the key of the repo that publishes it. A TV only takes Releases signed with the same key as the FireFrame it has. This fork's Releases are numbered as the upstream version they are built on plus a fork counter (1.2.0.1).
_Avoid_: Build (one is made on every compile), version (a Release has one)

**Release draft**:
A Release prepared from a version tag but not yet published. TVs can't see it and the Update check ignores it. It becomes a Release only when published, after it has been tried on a TV.
_Avoid_: Pre-release, unpublished release

**Update check**:
FireFrame asking its Releases whether a newer version is out: about once a day by itself, or at once from the Settings menu. It only tells the user; installing always takes their OK.
_Avoid_: Updater, auto-update

### Settings

**Setting**:
A choice the user makes about how FireFrame looks or behaves, with a default: a value from a fixed list (night mode, dock size, language) or typed in (the weather city). What FireFrame keeps for itself (a moon-button override, when the weather was last fetched) is not a Setting.
_Avoid_: Preference, config

**Settings menu**:
FireFrame's own settings screen, opened top right: pages of Settings, plus action rows that do something when pressed (Hidden apps, Check for updates, Install update, Setup guide) and hold no value.
_Avoid_: Preferences screen, Fire TV settings (Amazon's, a different thing)

**Setup guide**:
The step-by-step introduction on a fresh install that offers a few Settings one at a time. There is also a version on the computer (`fireframe.sh setup`).
_Avoid_: Welcome, onboarding, wizard

### From the computer

**Debloat**:
Turning off Amazon's built-in apps from the computer, one Debloat group at a time. Apps are disabled, never deleted, and a record of each one is kept on the TV and on the computer.
_Avoid_: Uninstall, remove, cleanup

**Debloat group**:
A named set of Amazon apps that Debloat can turn off together (for example safe, telemetry, alexa, primevideo). "safe" is always included; the others only when chosen.
_Avoid_: Tier, category

**Undo**:
Putting the TV back: turning on again what Debloat turned off, and giving Home back to the Amazon home screen. It can also remove FireFrame.
_Avoid_: Restore, reset
