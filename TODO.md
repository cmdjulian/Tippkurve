# To-dos

## Next
- [ ] Reminders of missing tips: see one arrive in the packaged app on macOS, and test Windows and Linux. Android and iOS
      work. Windows may need the shortcut with an app id that the installer has to create
- [ ] More notifications, each kind with its own switch in the settings
      - New chat messages. Kicktipp's push service only serves its own app, so ours has to look for them in the background:
        Android about every 15 minutes at best, iOS whenever the system allows it, desktop while the app runs
      - Maybe: results of a matchday, a new place in the ranking
      - Desktop: optionally start with the system and keep running in the menu bar or tray
- [ ] Zoom into the points curves, because some of them span several days: pinch on touch screens, mouse wheel or
      trackpad and keys on the desktop, move sideways while zoomed in, and a quick way back to the whole curve.

## Feature parity with Kicktipp
- [ ] Create, find and join groups
- [ ] Admin area ("Spielleiter")
- [ ] Chats
- [ ] Fixtures, league table and rules as pages
- [ ] "Wunschergebnis"

## Releases
- [ ] Release workflow on GitHub Actions that builds all packages for a version tag and publishes them as a GitHub release
      - macOS: DMG for Apple silicon only, not for Intel
      - Linux AppImage needs `appimagetool`, because Compose's own format of that name is only a folder
      - Leave out the native libraries of other systems, which every package contains so far
      - Windows: MSI for x64, and for arm64 if it takes little effort
      - Linux: DEB and AppImage, both for amd64 and arm64
- [ ] Shrink the desktop packages with ProGuard (`packageRelease...`), if it takes little effort
- [ ] Check the Java modules of the packaged app (`suggestRuntimeModules`) and start every package once
- [ ] Signing for macOS, and maybe Windows
- No GraalVM native image

## Later
- [ ] AI as a player of its own, to see whether it tips better than the user: a small service with its own Kicktipp
      account that joins the group, reads news, lineups, form and odds, and submits its tips by itself. It reuses the
      Kicktipp code of `shared`. One round of tips the day before, one shortly before the deadline with the lineups.
      It never touches the user's own tips. Open: provider (OpenAI, Claude, Gemini), where it runs, Kicktipp's terms.
- [ ] Test more competitions: DFB-Pokal, Premier League, Super League, Europa League, Champions League
- [ ] Test on Windows and Linux
- [ ] Ask Kicktipp for permission before publishing

## Known gaps
- [ ] Points curve "Saison" counts bonus points only at the end
- [ ] Analytics calls knockout rounds "15. Spieltag" instead of "Finale"
