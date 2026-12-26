# To-dos

## Next
- [ ] Notifications: test on Windows, where toasts may need the shortcut with an app id that the installer has to create,
      and see new chat messages arrive in the background on Android and iOS
- [ ] Maybe more notifications, each with its own switch: results of a matchday, a new place in the ranking

## Feature parity with Kicktipp
- [ ] Create, find and join groups
- [ ] Admin area ("Spielleiter")
- [ ] Chats: read and write. So far there are only notifications of new messages, and a click just opens the app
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
- [ ] Info tab with general Bundesliga statistics, independent of the own tips
- [ ] Test more competitions: DFB-Pokal, Premier League, Super League, Europa League, Champions League
- [ ] Test on Windows, and on Linux with a real desktop (window, notification and autostart entry work in a container)
- [ ] Ask Kicktipp for permission before publishing
