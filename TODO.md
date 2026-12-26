# To-dos

## Next
- [ ] Bug: matches of a tournament's group stage show no results and points. Kicktipp adds a "Gruppe" column there, and
      `KicktippParser.overview` reads the result by its position. Read it by `td.ergebnis`, check the quota as well.
- [ ] Phone: in groups with a single season, the name at the top leads straight to the choice of groups.
- [ ] Beta test on the iPad: signing, first run in the simulator, then on the device.
- [ ] Reminders for missing tips (idea: 24 h and 2 h before the first match without a tip).

## Feature parity with Kicktipp
- [ ] Create, find and join groups
- [ ] Admin area ("Spielleiter")
- [ ] Chats
- [ ] Fixtures, league table and rules as pages
- [ ] "Wunschergebnis"

## Later
- [ ] AI tips with the user's own key; the user always submits them. Maybe a private server or an MCP app.
- [ ] Test more competitions: DFB-Pokal, Premier League, Super League, Europa League, Champions League
- [ ] Test on Windows and Linux
- [ ] Private GitHub repository as a backup
- [ ] Ask Kicktipp for permission before publishing
- [ ] GraalVM native image for the desktop app

## Known gaps
- [ ] Points curve "Saison" counts bonus points only at the end
- [ ] Analytics calls knockout rounds "15. Spieltag" instead of "Finale"
