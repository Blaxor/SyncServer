# Syncthing bugs that do not apply

NodeFileSync has no equivalent feature (web UI, Android, relays, discovery, versioning, Syncthing config or packaging, and so on).

| Issue | Title | State | Reason |
|---|---|---|---|
| [#267](https://github.com/syncthing/syncthing/issues/267) | OSX: No discovery possible (listed udp :21025: address already in use) | closed | local UDP discovery not built |
| [#274](https://github.com/syncthing/syncthing/issues/274) | web gui doesn't notice when syncthing is back up after a shutdown | closed | no web UI |
| [#286](https://github.com/syncthing/syncthing/issues/286) | Prevent XSS injections | closed | no web UI |
| [#287](https://github.com/syncthing/syncthing/issues/287) | Prevent CSRF requests | closed | no web UI and no REST API |
| [#289](https://github.com/syncthing/syncthing/issues/289) | Tilde ~ does not get expanded on Windows as it should | closed | GUI and config path entry not in NodeFileSync |
| [#315](https://github.com/syncthing/syncthing/issues/315) | Synced data total wrapping signed int | closed | byte counters are 64-bit longs and the agent shows no byte totals |
| [#317](https://github.com/syncthing/syncthing/issues/317) | Information in WebGUI not displayed properly (Repository Name Limitation) | closed | web UI display |
| [#346](https://github.com/syncthing/syncthing/issues/346) | Local discovery should use ipv6 multicast, not last address of subnet | closed | no local discovery in NodeFileSync |
| [#356](https://github.com/syncthing/syncthing/issues/356) | Master sure it's not finished, peer sure it is | closed | the client never reports completion; it compares the server's version with the one it synced |
| [#378](https://github.com/syncthing/syncthing/issues/378) | Web GUI: Out of sync item list is messed up in Firefox 30 | closed | web UI rendering |
| [#427](https://github.com/syncthing/syncthing/issues/427) | Sync percentage on remote node freezes, needs reload the page | closed | web UI |
| [#431](https://github.com/syncthing/syncthing/issues/431) | No UPnP gateway detected on a UPnP enabled device | closed | no UPnP |
| [#437](https://github.com/syncthing/syncthing/issues/437) | 22:34:01: EOF in gui log (0.9-beta3) | closed | GUI log |
| [#453](https://github.com/syncthing/syncthing/issues/453) | No percentage on webseite | closed | web UI |
| [#460](https://github.com/syncthing/syncthing/issues/460) | Preview anonymous report | closed | no usage report |
| [#466](https://github.com/syncthing/syncthing/issues/466) | Node ID validation message is confusing / wrong | closed | no node IDs in NodeFileSync |
| [#469](https://github.com/syncthing/syncthing/issues/469) | TLS handshake: EOF | closed | log noise only, not a sync failure |
| [#475](https://github.com/syncthing/syncthing/issues/475) | Auto correct interferes with entering node id | closed | no node ID entry UI |
| [#479](https://github.com/syncthing/syncthing/issues/479) | http: panic serving 127.0.0.1:41692: leveldb: not found | closed | GUI panic on leveldb key; NodeFileSync has no leveldb |
| [#482](https://github.com/syncthing/syncthing/issues/482) | Problem updating v0.9.0 to v0.9.1 on Raspberry Pi | closed | auto-update packaging |
| [#493](https://github.com/syncthing/syncthing/issues/493) | Ugly looking font for Turkish | closed | web UI font |
| [#496](https://github.com/syncthing/syncthing/issues/496) | TLS handshake ... connection reset by peer | closed | NAT and relay setup not built |
| [#530](https://github.com/syncthing/syncthing/issues/530) | ST tries to create Sync folder before creating config file while first start | closed | config file default path behaviour |
| [#535](https://github.com/syncthing/syncthing/issues/535) | not sucesfull restart after update | closed | auto-update restart |
| [#543](https://github.com/syncthing/syncthing/issues/543) | Translation variables broken on IE | closed | web UI i18n |
| [#551](https://github.com/syncthing/syncthing/issues/551) | Syncthing don't start anymore | closed | report lacks full error text |
| [#558](https://github.com/syncthing/syncthing/issues/558) | GUI Error using IPv6 Addresses | closed | web UI |
| [#577](https://github.com/syncthing/syncthing/issues/577) | Web GUI doesn't restart on restart (minor bug) | closed | web UI |
| [#579](https://github.com/syncthing/syncthing/issues/579) | Save button not enabled when adding a share | closed | web UI |
| [#592](https://github.com/syncthing/syncthing/issues/592) | Sync progress can show negative percentages | closed | web UI |
| [#598](https://github.com/syncthing/syncthing/issues/598) | Gui text only | closed | web UI |
| [#602](https://github.com/syncthing/syncthing/issues/602) | Crash on node connection | closed | stats code, no equivalent |
| [#623](https://github.com/syncthing/syncthing/issues/623) | Devices with ignored files stay "syncing" forever | closed | no per-device ignore lists in NodeFileSync |
| [#627](https://github.com/syncthing/syncthing/issues/627) | Minor UPnP renewal weirdness | closed | UPnP |
| [#636](https://github.com/syncthing/syncthing/issues/636) | Syncthing opens browser again on restart, when it shouldn't (v0.9.11) | closed | browser launch |
| [#637](https://github.com/syncthing/syncthing/issues/637) | Syncthing exits when it wants to restart | closed | monitor process and GUI restart |
| [#642](https://github.com/syncthing/syncthing/issues/642) | 0.9.13 - no child processes | closed | monitor process |
| [#652](https://github.com/syncthing/syncthing/issues/652) | http: panic serving 127.0.0.1:56243: leveldb: not found | closed | leveldb-specific |
| [#653](https://github.com/syncthing/syncthing/issues/653) | panic: runtime error: close of nil channel | closed | excerpt lacks trace; discovery code absent |
| [#656](https://github.com/syncthing/syncthing/issues/656) | Panic windows 7 | closed | excerpt has no panic trace |
| [#659](https://github.com/syncthing/syncthing/issues/659) | New "Add Repository" button doesn't show up when the screen is narrow | closed | web UI layout |
| [#663](https://github.com/syncthing/syncthing/issues/663) | Panic after changing the repository settings (staggered versioning) | closed | versioning not built |
| [#700](https://github.com/syncthing/syncthing/issues/700) | Connection error on web GUI after a while | closed | web GUI |
| [#702](https://github.com/syncthing/syncthing/issues/702) | enabling https gives a browser error page | closed | web GUI HTTPS |
| [#710](https://github.com/syncthing/syncthing/issues/710) | GUI calls repoRefresh continuously (and profiling on OSX fails) | closed | web GUI |
| [#718](https://github.com/syncthing/syncthing/issues/718) | panic when syncing large repo on samba share | closed | versioning not built |
| [#725](https://github.com/syncthing/syncthing/issues/725) | panic: runtime error: invalid memory address or nil pointer dereference | closed | no trace in excerpt; restart path |
| [#729](https://github.com/syncthing/syncthing/issues/729) | "CPU Utilization" in web UI is missing on Windows | closed | web UI |
| [#732](https://github.com/syncthing/syncthing/issues/732) | Browser is not opened if syncthing's web-ui listens to an IPv6 address | closed | browser launch and web UI |
| [#733](https://github.com/syncthing/syncthing/issues/733) | panic: runtime error: invalid memory address or nil pointer dereference [recovered] | closed | trace and node ID code |
| [#740](https://github.com/syncthing/syncthing/issues/740) | panic: leveldb: not found | closed | leveldb-specific |
| [#745](https://github.com/syncthing/syncthing/issues/745) | Node introducer adds duplicate nodes | closed | introducer not built |
| [#764](https://github.com/syncthing/syncthing/issues/764) | Panic in FreeBSD 10 with  v0.9.19 | closed | platform-specific |
| [#772](https://github.com/syncthing/syncthing/issues/772) | Could not to add repository to 0.10 | closed | web UI |
| [#796](https://github.com/syncthing/syncthing/issues/796) | panic: leveldb: not found | closed | leveldb-specific |
| [#809](https://github.com/syncthing/syncthing/issues/809) | Open Browser after automatic update? | closed | browser launch |
| [#811](https://github.com/syncthing/syncthing/issues/811) | Panic Log : "panic: leveldb: not found" | closed | leveldb-specific |
| [#817](https://github.com/syncthing/syncthing/issues/817) | Not visible checkbox autoupdate | closed | Windows GUI |
| [#846](https://github.com/syncthing/syncthing/issues/846) | Crash on Android | closed | Android |
| [#862](https://github.com/syncthing/syncthing/issues/862) | panic: runtime error: invalid memory address or nil pointer dereference | closed | usage reporting not built |
| [#866](https://github.com/syncthing/syncthing/issues/866) | Editing an introduced node fails | closed | web GUI and introducer |
| [#867](https://github.com/syncthing/syncthing/issues/867) | Syncing slow when web gui open | closed | web GUI |
| [#877](https://github.com/syncthing/syncthing/issues/877) | Regression - Failed to create UPnP port mapping - Invalid SOAP Packet - Vigor | closed | UPnP |
| [#879](https://github.com/syncthing/syncthing/issues/879) | Maximum amount of peer | closed | Syncthing index bitmask |
| [#902](https://github.com/syncthing/syncthing/issues/902) | Panic: ldbWithNeed, leveldb.go:698 | closed | leveldb-specific |
| [#915](https://github.com/syncthing/syncthing/issues/915) | Folder: "shared with" shows own device | closed | web GUI |
| [#917](https://github.com/syncthing/syncthing/issues/917) | When clicking adding new device: panic 2014/10/28 17:01:41 http: panic serving 127.0.0.1:40289: runtime error: invalid memory address or nil pointer dereference | closed | web GUI |
| [#918](https://github.com/syncthing/syncthing/issues/918) | Windows -logfile parameter | closed | Syncthing monitor flags |
| [#980](https://github.com/syncthing/syncthing/issues/980) | Future Bug | closed | updater not built |
| [#994](https://github.com/syncthing/syncthing/issues/994) | Staggered file versioning - files missing in .stversions | closed | versioning and history not in v1 scope |
| [#996](https://github.com/syncthing/syncthing/issues/996) | Empty ignore patterns on startup | closed | Syncthing REST API |
| [#1008](https://github.com/syncthing/syncthing/issues/1008) | gui: CSRF cookie expiring can cause UI to remain out of sync but look "live" | closed | GUI status and CSRF cookies |
| [#1016](https://github.com/syncthing/syncthing/issues/1016) | v0.10.7: WinXP x86 panic: Failed to find CreateSymbolicLinkW procedure in kernel32.dll | closed | Windows symlink privilege; Windows behaviour is a manual check |
| [#1023](https://github.com/syncthing/syncthing/issues/1023) | Versioner doesn't like files with ~ in them | closed | versioner filename parsing |
| [#1025](https://github.com/syncthing/syncthing/issues/1025) | Panic detected | closed | panic report with no repro detail |
| [#1035](https://github.com/syncthing/syncthing/issues/1035) | WebGUI port stops listening | closed | web GUI port; no GUI in NodeFileSync |
| [#1054](https://github.com/syncthing/syncthing/issues/1054) | Small issues in 0.10.9 | closed | GUI layout and language files |
| [#1063](https://github.com/syncthing/syncthing/issues/1063) | Staggered versioner fails to keep files that have no extension | closed | staggered versioning |
| [#1080](https://github.com/syncthing/syncthing/issues/1080) | Fixing unexpected behaviour with switching Languages via URL | closed | GUI locale handling |
| [#1084](https://github.com/syncthing/syncthing/issues/1084) | v0.10.9 Status disappears when the window gets smaller | closed | GUI layout |
| [#1103](https://github.com/syncthing/syncthing/issues/1103) | Initial certificate generation takes two startups...? | closed | HTTPS certificate generation on first GUI start |
| [#1105](https://github.com/syncthing/syncthing/issues/1105) | Signal 2 received; exiting when syncing with android | closed | Android app and signal handling |
| [#1113](https://github.com/syncthing/syncthing/issues/1113) | Flaky UPnP | closed | UPnP discovery |
| [#1117](https://github.com/syncthing/syncthing/issues/1117) | Bug with versioner pattern matching | closed | versioner pattern matching |
| [#1119](https://github.com/syncthing/syncthing/issues/1119) | Scroll Wheel Does Not Work On Ignore Patterns Pop-Up | closed | GUI popup scrolling |
| [#1124](https://github.com/syncthing/syncthing/issues/1124) | Apparent lockup writing log output on Windows | closed | Syncthing logging lockup report; no reproducible detail |
| [#1129](https://github.com/syncthing/syncthing/issues/1129) | Fatal eror invalid heap pointer on windows 7 32 Bits | closed | Go runtime heap error on 32-bit Windows |
| [#1138](https://github.com/syncthing/syncthing/issues/1138) | Syncthing autoupgrade does not check downloaded binary is correct | closed | binary self-upgrade |
| [#1143](https://github.com/syncthing/syncthing/issues/1143) | Transfer rates are broken | closed | GUI transfer-rate counter |
| [#1144](https://github.com/syncthing/syncthing/issues/1144) | "Override changes" button causes line break | closed | GUI button layout |
| [#1187](https://github.com/syncthing/syncthing/issues/1187) | UPnP service URL parsing | closed | UPnP |
| [#1201](https://github.com/syncthing/syncthing/issues/1201) | Multiple entries of the same file appear in the receiving host transfer list | closed | GUI transfer list |
| [#1203](https://github.com/syncthing/syncthing/issues/1203) | File addition to sender host does not update "Global State" until browser refresh | closed | GUI global state refresh |
| [#1248](https://github.com/syncthing/syncthing/issues/1248) | Better restart message during auto-upgrade | closed | GUI upgrade message |
| [#1262](https://github.com/syncthing/syncthing/issues/1262) | Append path separator to folder paths | closed | Rechecked: Windows drive-root path handling is done by Java NIO; no own normaliser in code |
| [#1281](https://github.com/syncthing/syncthing/issues/1281) | Many old.old.old... files | closed | versioning copies and self-upgrade |
| [#1353](https://github.com/syncthing/syncthing/issues/1353) | Fix bug introduced by b87ed97 | closed | commit-level fix; no reportable behaviour |
| [#1385](https://github.com/syncthing/syncthing/issues/1385) | Synchronizing progress cannot reach 100%. | closed | GUI progress percentage |
| [#1388](https://github.com/syncthing/syncthing/issues/1388) | WARNING: multicast interfaces: netlink rib: invalid argument | closed | IPv6 netlink warning in local discovery |
| [#1414](https://github.com/syncthing/syncthing/issues/1414) | panic: interface conversion: *iterator.emptyIterator is not iterator.ErrorCallbackSetter: missing method SetErrorCallback | closed | Go interface panic |
| [#1418](https://github.com/syncthing/syncthing/issues/1418) | "GetAddrInfoW: No such host is known" right after upgrade to 10.25 | closed | global discovery DNS |
| [#1430](https://github.com/syncthing/syncthing/issues/1430) | Missing translate entry on Transifex | closed | translation strings |
| [#1434](https://github.com/syncthing/syncthing/issues/1434) | Syncthing GUI can inundate Syncthing with pending requests | closed | GUI poll flooding |
| [#1469](https://github.com/syncthing/syncthing/issues/1469) | dst source address reported incorrectly | closed | network address reporting |
| [#1478](https://github.com/syncthing/syncthing/issues/1478) | Autocompletion does not work with "~" | closed | shell completion |
| [#1506](https://github.com/syncthing/syncthing/issues/1506) | Logo renders as question mark in v0.10.28 | closed | logo asset |
| [#1534](https://github.com/syncthing/syncthing/issues/1534) | Panic with v0.11.0-beta0+31-gc67e2c2 on linux i386 | closed | Go i386 panic |
| [#1563](https://github.com/syncthing/syncthing/issues/1563) | OSX: Local discovery over IPv6 unavailable | closed | IPv6 local discovery |
| [#1564](https://github.com/syncthing/syncthing/issues/1564) | "Override" doesn't work in v0.11 beta | closed | GUI override |
| [#1567](https://github.com/syncthing/syncthing/issues/1567) | Negative sync percentages in v0.11-beta1 | closed | GUI percentages |
| [#1602](https://github.com/syncthing/syncthing/issues/1602) | QR Code not fully visible on small Android screen | closed | GUI QR code layout |
| [#1606](https://github.com/syncthing/syncthing/issues/1606) | panic: runtime error: slice bounds out of range with v0.11.0-beta4 | closed | REST config call |
| [#1610](https://github.com/syncthing/syncthing/issues/1610) | Read-only files not deletable on Windows | closed | Windows read-only attribute; the Linux read-only file is D4-137, the Windows case is manual D4-M14 |
| [#1615](https://github.com/syncthing/syncthing/issues/1615) | Total transfer rate not updating (v0.11) | closed | GUI transfer rate |
| [#1632](https://github.com/syncthing/syncthing/issues/1632) | TypeError: Cannot read property 'SYN_LANG' of null (GUI) | closed | GUI locale in webview |
| [#1680](https://github.com/syncthing/syncthing/issues/1680) | v0.10.30 doesn't show upgrade button for v0.11.0 | closed | GUI upgrade button |
| [#1690](https://github.com/syncthing/syncthing/issues/1690) | File versioning on Windows | closed | Windows versioning |
| [#1710](https://github.com/syncthing/syncthing/issues/1710) | Fails to delete files after rename failed | closed | Windows rename failure; a rename here is a create plus a delete, checked by D4-064 and the manual list |
| [#1721](https://github.com/syncthing/syncthing/issues/1721) | Panic repeatedly on version 0.11.1 | closed | Go panic with UPnP |
| [#1722](https://github.com/syncthing/syncthing/issues/1722) | Incorrect handling of conflicts on locally deleted files | closed | conflict copies; v1 has no conflict copies |
| [#1738](https://github.com/syncthing/syncthing/issues/1738) | Wrong deleting old files with "Staggered File Versioning" option | closed | staggered versioning |
| [#1740](https://github.com/syncthing/syncthing/issues/1740) | Red "up to date" | closed | GUI colour |
| [#1759](https://github.com/syncthing/syncthing/issues/1759) | Strange Sync Stats Calculations / more than 100% / negative percentage | closed | GUI sync statistics |
| [#1768](https://github.com/syncthing/syncthing/issues/1768) | FAIL: TestReset, file in use [Windows] | closed | Rechecked: Windows file-in-use on reset; no reset command, index is replaced by rename, no open handle kept |
| [#1782](https://github.com/syncthing/syncthing/issues/1782) | panic: upnpSvc cannot stop | closed | UPnP service |
| [#1795](https://github.com/syncthing/syncthing/issues/1795) | Conflicts with one-way edit | closed | conflict copies in one-way mode; v1 has no conflict copies |
| [#1799](https://github.com/syncthing/syncthing/issues/1799) | Global Announcement after Disabling Option | closed | global discovery |
| [#1814](https://github.com/syncthing/syncthing/issues/1814) | Fatal crash with 11.4 | closed | crash with no reproducer |
| [#1817](https://github.com/syncthing/syncthing/issues/1817) | Windows 7: Local discovery over IPv6 unavailable | closed | IPv6 local discovery |
| [#1822](https://github.com/syncthing/syncthing/issues/1822) | Creating a new folder on C:\ fails (Windows 7) | closed | Rechecked: Windows drive-root path handling is done by Java NIO; no own normaliser in code |
| [#1824](https://github.com/syncthing/syncthing/issues/1824) | Adding UPnP mapping which already exists causes UPnP logic to fail | open | UPnP |
| [#1845](https://github.com/syncthing/syncthing/issues/1845) | Files on deduplicated NTFS volumes are ignored by scanner | closed | Rechecked: Windows reparse-point detection; Linux uses Files.isSymbolicLink, covered by link tests |
| [#1858](https://github.com/syncthing/syncthing/issues/1858) | Race condition in UPnP code | closed | UPnP data race |
| [#1876](https://github.com/syncthing/syncthing/issues/1876) | SIGILL during shutdown | closed | SIGILL on ARM NAS |
| [#1894](https://github.com/syncthing/syncthing/issues/1894) | Tests not passing on i686? | closed | Go tests on i686 |
| [#1902](https://github.com/syncthing/syncthing/issues/1902) | Loss of languages in 0.11.7 | closed | GUI languages |
| [#1907](https://github.com/syncthing/syncthing/issues/1907) | Server stops receiving local announcements from other devices | closed | local discovery announcements |
| [#1918](https://github.com/syncthing/syncthing/issues/1918) | syncthing panic v0.11.8 windows x64 | closed | Go panic on Windows |
| [#1921](https://github.com/syncthing/syncthing/issues/1921) | Verbose logging fails after a while | closed | verbose logging |
| [#1938](https://github.com/syncthing/syncthing/issues/1938) | Blockmap updates can cause too high memory usage | closed | Rechecked: Manifest is built whole in memory by design |
| [#1950](https://github.com/syncthing/syncthing/issues/1950) | 'Add Device' button is overlapped by footer if 767px< width <1000px | closed | GUI CSS |
| [#1969](https://github.com/syncthing/syncthing/issues/1969) | Data race in trashcan versioning | closed | versioning/trash: v1 has no history |
| [#1976](https://github.com/syncthing/syncthing/issues/1976) | /rest/system/reset call generates invalid json | closed | REST endpoint JSON; NodeFileSync has no REST API |
| [#1980](https://github.com/syncthing/syncthing/issues/1980) | Ignore patters not editable from "remote" client | closed | GUI ignore-pattern editor |
| [#2009](https://github.com/syncthing/syncthing/issues/2009) | TestPOSTWithoutCSRF needs fix for new CSRF token cookie name | closed | test fixture for Syncthing CSRF token |
| [#2034](https://github.com/syncthing/syncthing/issues/2034) | Syncthing appears to generate two DeviceConnected events per connection | closed | events API; NodeFileSync has no event stream |
| [#2041](https://github.com/syncthing/syncthing/issues/2041) | "Ignore Patterns" panel Save/Close buttons not always accessible | closed | GUI panel layout |
| [#2042](https://github.com/syncthing/syncthing/issues/2042) | advanced settings page close button not working correctly | closed | GUI close button saves settings |
| [#2050](https://github.com/syncthing/syncthing/issues/2050) | Adding new folder: Autocompleted path not applied | closed | GUI autocompleted path in browser |
| [#2059](https://github.com/syncthing/syncthing/issues/2059) | Advanced Configuration dialog: impossibility to show parameters of folders with dot in name | closed | GUI advanced config dialog |
| [#2063](https://github.com/syncthing/syncthing/issues/2063) | Attempting to fetch ignores for a new folder 500's | closed | GUI REST call for unloaded folder; no equivalent |
| [#2090](https://github.com/syncthing/syncthing/issues/2090) | IPv6 Multicast Address | closed | IPv6 multicast discovery; NodeFileSync has no discovery |
| [#2129](https://github.com/syncthing/syncthing/issues/2129) | GUI Regression: cannot update device address | closed | GUI device address editing |
| [#2130](https://github.com/syncthing/syncthing/issues/2130) | GUI Regression: cannot check devices when sharing a folder | closed | GUI device checkboxes |
| [#2151](https://github.com/syncthing/syncthing/issues/2151) | Requesting scan of ignored file scans parent | closed | a sync always scans the whole folder; scan speed is the rehash-every-scan bug |
| [#2155](https://github.com/syncthing/syncthing/issues/2155) | Logging stops when syncthing restarts after an automatic update | closed | auto-update restart and logging |
| [#2161](https://github.com/syncthing/syncthing/issues/2161) | pull order: newest first doesn't seem to work | closed | no pull-order setting in v1 |
| [#2172](https://github.com/syncthing/syncthing/issues/2172) | [relaying] Tries relay connection when already connected via relay | closed | relay connections; no relays |
| [#2176](https://github.com/syncthing/syncthing/issues/2176) | WARNING: DATA RACE in master branch | closed | Go race detector report in Syncthing tests |
| [#2178](https://github.com/syncthing/syncthing/issues/2178) | hostname resolution error (DNS) | closed | DNS resolution for discovery servers |
| [#2186](https://github.com/syncthing/syncthing/issues/2186) | v0.11.21 web GUI refreshes endlessly | closed | GUI refresh loop |
| [#2191](https://github.com/syncthing/syncthing/issues/2191) | Syncthing 0.11.21 No Sync with info: No UPNP device detected | closed | UPnP discovery; no UPnP |
| [#2246](https://github.com/syncthing/syncthing/issues/2246) | Relay stuff panics when disabled | closed | relays do not exist in NodeFileSync |
| [#2290](https://github.com/syncthing/syncthing/issues/2290) | Android needs special handling for the relay pool thing | closed | Android and relay pool |
| [#2294](https://github.com/syncthing/syncthing/issues/2294) | syncthing -upgrade is teh bork | closed | self-upgrade command; not in NodeFileSync |
| [#2298](https://github.com/syncthing/syncthing/issues/2298) | Some web gui dialogs are not closable with ESC | closed | GUI dialog ESC handling |
| [#2316](https://github.com/syncthing/syncthing/issues/2316) | Hexadecimal escape in host | closed | NodeFileSync uses gRPC over Tailscale, no connection URLs |
| [#2321](https://github.com/syncthing/syncthing/issues/2321) | Duplicate relays and addresses with the new discovery | closed | discovery duplicate relays; no discovery |
| [#2329](https://github.com/syncthing/syncthing/issues/2329) | Event ids not continuous | closed | event id sequence for API; no event API |
| [#2335](https://github.com/syncthing/syncthing/issues/2335) | STGUIAPIKEY and friends is broken | closed | API key env override; no Syncthing API key |
| [#2339](https://github.com/syncthing/syncthing/issues/2339) | Prefer local link | closed | local link preference in discovery |
| [#2344](https://github.com/syncthing/syncthing/issues/2344) | Discovery tooltip looks ugly | closed | GUI tooltip |
| [#2345](https://github.com/syncthing/syncthing/issues/2345) | There may be something weird with the upgrade old file handling | closed | self-upgrade old-binary cleanup |
| [#2361](https://github.com/syncthing/syncthing/issues/2361) | Broken aria tags | closed | web GUI aria tags |
| [#2369](https://github.com/syncthing/syncthing/issues/2369) | Wrong loglevels | closed | Syncthing log levels and flags; no equivalent |
| [#2371](https://github.com/syncthing/syncthing/issues/2371) | v0.12: -gui-address no longer accepts a scheme (http:// or https://) | closed | gui-address CLI flag |
| [#2373](https://github.com/syncthing/syncthing/issues/2373) | [v0.12] panic: runtime error: integer divide by zero | closed | Rechecked: No progress rate math in core scan path |
| [#2389](https://github.com/syncthing/syncthing/issues/2389) | global discovery v12beta4 | closed | global discovery; no discovery |
| [#2392](https://github.com/syncthing/syncthing/issues/2392) | Entering negative numbers in advanced config is impossible | closed | GUI numeric field |
| [#2394](https://github.com/syncthing/syncthing/issues/2394) | Race in tests | closed | Go race report in progress emitter tests |
| [#2431](https://github.com/syncthing/syncthing/issues/2431) | discoveryFailed.join and relaysFailed.join | closed | discovery and relay join errors |
| [#2434](https://github.com/syncthing/syncthing/issues/2434) | Global discovery negative caching not working | closed | global discovery negative cache |
| [#2444](https://github.com/syncthing/syncthing/issues/2444) | Failed to parse connection url: hexadecimal escape in host | closed | link-local URL parse; NodeFileSync uses gRPC addresses |
| [#2446](https://github.com/syncthing/syncthing/issues/2446) | Upgrade code needs to be smarter | closed | self-upgrade binary selection |
| [#2472](https://github.com/syncthing/syncthing/issues/2472) | Cannot write .stignore on Android devices | closed | Android chmod for .stignore; no Android |
| [#2509](https://github.com/syncthing/syncthing/issues/2509) | Upgrade can delete previous version config file if it is "old" | closed | self-upgrade config cleanup |
| [#2561](https://github.com/syncthing/syncthing/issues/2561) | Syncthing switches off verbose logging after receiving sync event | closed | logging verbosity; no equivalent |
| [#2589](https://github.com/syncthing/syncthing/issues/2589) | Disconnects leak goroutines (sendIndexes) | closed | Rechecked: No per-connection worker threads; calls are stateless gRPC |
| [#2608](https://github.com/syncthing/syncthing/issues/2608) | Version 0.12.9 Windows: panic: runtime error: invalid memory address or nil pointer dereference | closed | Go Windows startup nil pointer; Go runtime crash |
| [#2621](https://github.com/syncthing/syncthing/issues/2621) | Cannot override GUI assets | closed | GUI asset override |
| [#2652](https://github.com/syncthing/syncthing/issues/2652) | gui: In sync percentage can be incorrect for empty folders with deleted files | closed | GUI in-sync percentage |
| [#2663](https://github.com/syncthing/syncthing/issues/2663) | Footer is ugly in narrow windows with not a lot of folder/devices | closed | GUI footer layout |
| [#2671](https://github.com/syncthing/syncthing/issues/2671) | Connecting to Tor sites over SOCKS proxy doesn't work | closed | SOCKS and Tor DNS; no proxy support |
| [#2694](https://github.com/syncthing/syncthing/issues/2694) | 0.12.12 Windows: invalid memory address or nil pointer dereference | closed | Go runtime crash after Windows sleep |
| [#2697](https://github.com/syncthing/syncthing/issues/2697) | Folder status "box" character not readable by screen readers / not color blindness friendly | closed | GUI status text accessibility |
| [#2704](https://github.com/syncthing/syncthing/issues/2704) | Do not require restart when accepting/rejecting request for sharing usage data | closed | usage data consent dialog; no usage reporting |
| [#2709](https://github.com/syncthing/syncthing/issues/2709) | invalid URL escape "%20" on Windows 7 | closed | connection URL escaping; no connection URLs |
| [#2714](https://github.com/syncthing/syncthing/issues/2714) | delete: mkdir Access is denied. | closed | versioning directory on Windows; no versioning in v1 |
| [#2732](https://github.com/syncthing/syncthing/issues/2732) | Relays get connection refused behind a SOCKS proxy | closed | relay latency check over SOCKS; no relays |
| [#2788](https://github.com/syncthing/syncthing/issues/2788) | panic in CommitConfiguration | closed | web GUI config save panic |
| [#2820](https://github.com/syncthing/syncthing/issues/2820) | GUI Theme Dark: Some texts are too dark | closed | GUI dark theme |
| [#2827](https://github.com/syncthing/syncthing/issues/2827) | STGUIASSETS should work when pointed to gui dir | closed | GUI assets env var |
| [#2840](https://github.com/syncthing/syncthing/issues/2840) | Folder label change should not trigger restart prompt | closed | GUI label restart prompt |
| [#2882](https://github.com/syncthing/syncthing/issues/2882) | Performance regression in memory use | closed | Rechecked: Manifest is built whole in memory by design |
| [#2890](https://github.com/syncthing/syncthing/issues/2890) | Panic/crash when relaysEnabled=false, localAnnounceEnabled=true | closed | relays and local discovery; not in NodeFileSync |
| [#2961](https://github.com/syncthing/syncthing/issues/2961) | gui: Connection error dialog not visible | closed | GUI connection dialog |
| [#2987](https://github.com/syncthing/syncthing/issues/2987) | lib/connections, lib/model: Deadlock on new connection when it tries to set the name | closed | device-name config update on connect; no equivalent |
| [#3001](https://github.com/syncthing/syncthing/issues/3001) | Paused/resume device API calls can hang for long periods | closed | REST pause/resume; no REST API or pause endpoint |
| [#3035](https://github.com/syncthing/syncthing/issues/3035) | Adding a device/folder throws JS errors | closed | GUI add-device JS error |
| [#3038](https://github.com/syncthing/syncthing/issues/3038) | Adding a new device and/or folder or toggling listen addresses or NAT settings should not require restart | closed | live config reload; NodeFileSync has no GUI config |
| [#3042](https://github.com/syncthing/syncthing/issues/3042) | Commas in the .stignore files need to be escaped | closed | Syncthing include syntax in ignore file; NodeFileSync uses gitignore style |
| [#3044](https://github.com/syncthing/syncthing/issues/3044) | A man-in-the-middle attacker can cause clients to downgrade | closed | Self-upgrade feature; NodeFileSync has none |
| [#3045](https://github.com/syncthing/syncthing/issues/3045) | A specially crafted download package can cause DoS | closed | Self-upgrade download; no equivalent |
| [#3074](https://github.com/syncthing/syncthing/issues/3074) | Disabling relays is ignored | closed | Relays do not exist in NodeFileSync |
| [#3086](https://github.com/syncthing/syncthing/issues/3086) | Automatic upgrade: no version to select | closed | No auto-upgrade in NodeFileSync |
| [#3100](https://github.com/syncthing/syncthing/issues/3100) | Missing license notices | closed | Syncthing web GUI assets; no equivalent |
| [#3102](https://github.com/syncthing/syncthing/issues/3102) | In sync percentage > 100% | closed | no progress percentage is shown |
| [#3103](https://github.com/syncthing/syncthing/issues/3103) | Discovery server aliases default-v4 and default-v6 get v2/ prefix added on to them in migration v0.12->v0.13 | closed | Discovery server; not in scope |
| [#3115](https://github.com/syncthing/syncthing/issues/3115) | Connections with static addresses without port fail | closed | Syncthing listen address syntax; no equivalent |
| [#3118](https://github.com/syncthing/syncthing/issues/3118) | Race condition with relay/direct dial | closed | Relays and NAT traversal not in scope |
| [#3120](https://github.com/syncthing/syncthing/issues/3120) | Sharing Folders via Device menu not syncing with folder itself | closed | No GUI |
| [#3136](https://github.com/syncthing/syncthing/issues/3136) | Toggling HTTP/HTTPS breaks GUI/API | closed | No GUI or HTTP listener |
| [#3138](https://github.com/syncthing/syncthing/issues/3138) | gui: CSRF/CORS preventing initial ajax calls (403 Forbidden) | closed | No web UI |
| [#3142](https://github.com/syncthing/syncthing/issues/3142) | Panic in jackpal/gateway.DiscoverGateway | closed | NAT gateway discovery not in scope |
| [#3165](https://github.com/syncthing/syncthing/issues/3165) | Syncthing uses incorrect timezone for Last-Modified header | closed | Web GUI HTTP headers; no equivalent |
| [#3183](https://github.com/syncthing/syncthing/issues/3183) | lib/model: overwriting protected files warning doesn't properly take ignores into account | closed | Rechecked: na: no protected-path warning in v1; anchored/relative equality covered under 9554 |
| [#3193](https://github.com/syncthing/syncthing/issues/3193) | Upgrading a running syncthing from CLI doesn't work | closed | No upgrade feature |
| [#3201](https://github.com/syncthing/syncthing/issues/3201) | api: /rest/system/browse behaves strangely on Windows | closed | REST browse API; server runs on Linux |
| [#3204](https://github.com/syncthing/syncthing/issues/3204) | gui: Allow Anon usage Reporting dialogue shows html code | closed | No GUI |
| [#3218](https://github.com/syncthing/syncthing/issues/3218) | gui: Mobile top bar is (still) crap | closed | No GUI or Android |
| [#3223](https://github.com/syncthing/syncthing/issues/3223) | Panic when connecting to relay via SOCKS proxy | closed | Relays and proxies not in scope |
| [#3226](https://github.com/syncthing/syncthing/issues/3226) | Relay via SOCKS5 proxy doesn't work | closed | Relays not in scope |
| [#3236](https://github.com/syncthing/syncthing/issues/3236) | gui: Editing a device duplicates it on the folder | closed | No GUI |
| [#3267](https://github.com/syncthing/syncthing/issues/3267) | Favicon should not be animated | closed | No GUI |
| [#3301](https://github.com/syncthing/syncthing/issues/3301) | Usage reporting prompt doesn't display properly, greying out the UI | closed | No GUI or usage reporting |
| [#3310](https://github.com/syncthing/syncthing/issues/3310) | Folders should be sorted by label, not ID | closed | No GUI |
| [#3337](https://github.com/syncthing/syncthing/issues/3337) | lib/nat: Data race | closed | NAT traversal not in scope |
| [#3346](https://github.com/syncthing/syncthing/issues/3346) | Listen address expansion does not respect specified scheme | closed | Listen address syntax; no equivalent |
| [#3347](https://github.com/syncthing/syncthing/issues/3347) | 32-bit builds of v0.13.8 panic (386, arm) | closed | Go 32-bit atomics; Java 25 server only |
| [#3362](https://github.com/syncthing/syncthing/issues/3362) | TestGithubRelease fails on arm64 | closed | Upgrade feature and Debian CI |
| [#3394](https://github.com/syncthing/syncthing/issues/3394) | Reloading ignores is hugely inefficient | closed | Rechecked: na: matcher compiled per scan, no cache or reload-by-mtime in v1 |
| [#3409](https://github.com/syncthing/syncthing/issues/3409) | gui: Refresh loop can start twice | closed | No GUI |
| [#3432](https://github.com/syncthing/syncthing/issues/3432) | Crash at startup, Windows, Exception 0xc0000005 0x0 | closed | Syncthing monitor and native build; not applicable |
| [#3433](https://github.com/syncthing/syncthing/issues/3433) | gui: Warning path is a subdirectory of other folder persists between dialogs | closed | No GUI |
| [#3448](https://github.com/syncthing/syncthing/issues/3448) | v0.14.2 crashes a few minutes after start | closed | Relay switching and delta indexes do not exist |
| [#3449](https://github.com/syncthing/syncthing/issues/3449) | Index sorting should spill in home dir. | closed | Syncthing index-sort DB; no equivalent |
| [#3466](https://github.com/syncthing/syncthing/issues/3466) | Connection switching (relay->direct) causes crash in index sender | closed | Relay switching does not exist |
| [#3468](https://github.com/syncthing/syncthing/issues/3468) | Old indexes not properly removed | closed | Rechecked: no versioned cache directories exist; index is one file per share |
| [#3492](https://github.com/syncthing/syncthing/issues/3492) | gui: Completion broken | closed | No GUI |
| [#3496](https://github.com/syncthing/syncthing/issues/3496) | Percentage shown parenthetically after the word syncing can be a very large negative number | closed | no progress percentage is shown |
| [#3499](https://github.com/syncthing/syncthing/issues/3499) | discosrv: Database field length issue | closed | Discovery server; no equivalent |
| [#3500](https://github.com/syncthing/syncthing/issues/3500) | Auto-update failure -> syncthing binary gone | closed | No self-update |
| [#3503](https://github.com/syncthing/syncthing/issues/3503) | Relaysrv: panic: send on closed channel | closed | Relay server not in scope |
| [#3509](https://github.com/syncthing/syncthing/issues/3509) | cmd/stdiscosrv: Discovery server returns Seen field value in local time zone | closed | Discovery server; no equivalent |
| [#3513](https://github.com/syncthing/syncthing/issues/3513) | Tests fail on Windows with Go 1.7 | closed | Windows read-only directory; checked by hand, see D4-M14 |
| [#3517](https://github.com/syncthing/syncthing/issues/3517) | lib/model: Progress emitter runs way too often | closed | Syncthing progress event emitter; not applicable |
| [#3530](https://github.com/syncthing/syncthing/issues/3530) | Failed upgrade leaves a syncthing number file in program folder | closed | No self-upgrade |
| [#3577](https://github.com/syncthing/syncthing/issues/3577) | Adding folder using Long UNC path causes stack overflow | closed | Rechecked: No long-path or UNC prefix code exists; Java NIO handles it |
| [#3578](https://github.com/syncthing/syncthing/issues/3578) | UPnP not doing port mapping on all discovered routers | closed | UPnP not in scope |
| [#3613](https://github.com/syncthing/syncthing/issues/3613) | v0.14.7 crashes on Arm64 | closed | No self-update; Java build |
| [#3614](https://github.com/syncthing/syncthing/issues/3614) | v0.14.7 huge hash performance degradation | closed | Rechecked: Throughput benchmark is not a reliable unit test |
| [#3619](https://github.com/syncthing/syncthing/issues/3619) | Browser error on first startup | closed | No GUI |
| [#3625](https://github.com/syncthing/syncthing/issues/3625) | cmd/strelaypoolsrv: Deal with statusAddr having more than just a port | closed | Relay pool not in scope |
| [#3633](https://github.com/syncthing/syncthing/issues/3633) | lib/model: panic: bug: ClusterConfig called on closed or nonexistent connection | closed | Rechecked: No session objects to close; each call is independent |
| [#3647](https://github.com/syncthing/syncthing/issues/3647) | GUI does not show Failed Items if the puller isn't running? | closed | No GUI |
| [#3718](https://github.com/syncthing/syncthing/issues/3718) | strelaysrv: panic: send on closed channel | closed | Relay server not in scope |
| [#3726](https://github.com/syncthing/syncthing/issues/3726) | strelaysrv: Static client does not reconnect on failure | closed | Relays not in scope |
| [#3735](https://github.com/syncthing/syncthing/issues/3735) | Tests sometimes fail with WARNING: DATA RACE on v0.14.11 | closed | Rechecked: CI/race-detector process item, not product behaviour |
| [#3744](https://github.com/syncthing/syncthing/issues/3744) | Folders with custom icons not deletable on Windows | closed | Windows read-only folder attribute; checked by hand, see D4-M14 |
| [#3753](https://github.com/syncthing/syncthing/issues/3753) | build: strelaysrv requires Go 1.7 | closed | Relay server build; not applicable |
| [#3808](https://github.com/syncthing/syncthing/issues/3808) | gui: Number of days must be number flashes red then disappears | closed | No GUI |
| [#3817](https://github.com/syncthing/syncthing/issues/3817) | missing port in address error since v0.14.15 | closed | Syncthing dial addresses; no equivalent |
| [#3834](https://github.com/syncthing/syncthing/issues/3834) | lib/config: TestReplaceCommit fails randomly | closed | Syncthing config wrapper; no equivalent |
| [#3843](https://github.com/syncthing/syncthing/issues/3843) | lib/model: TestNoRequestsFromPausedDevices is failing | closed | No paused-device state |
| [#3850](https://github.com/syncthing/syncthing/issues/3850) | Ignore Patterns button disabled | closed | No GUI |
| [#3868](https://github.com/syncthing/syncthing/issues/3868) | gui: Auto select of device ID is broken on Internet Explorer | closed | No GUI |
| [#3884](https://github.com/syncthing/syncthing/issues/3884) | lib/sync: Race in non-standard mutexes | closed | Rechecked: no custom mutex wrapper in the code |
| [#3895](https://github.com/syncthing/syncthing/issues/3895) | Improve Global Changes Time column formatting | closed | No GUI |
| [#3921](https://github.com/syncthing/syncthing/issues/3921) | Rate limiting is broken on ARM64 | closed | No rate limiter in scope |
| [#3924](https://github.com/syncthing/syncthing/issues/3924) | UPnP port numbers backwards | closed | UPnP not in scope |
| [#3930](https://github.com/syncthing/syncthing/issues/3930) | Filesystems larger than 2^63-1 bytes fail the free space check | open | Rechecked: No free-space percentage; bytes compared as long values |
| [#3935](https://github.com/syncthing/syncthing/issues/3935) | Leading and trailing spaces stripped from GUI password | closed | GUI password; NodeFileSync has no GUI |
| [#3938](https://github.com/syncthing/syncthing/issues/3938) | Weak hashing is extremely slow on ARMv8 (Android) | closed | No weak hash in NodeFileSync |
| [#3952](https://github.com/syncthing/syncthing/issues/3952) | lib/events: TestBufferedSub fails spuriously | closed | Syncthing internal event bus |
| [#3958](https://github.com/syncthing/syncthing/issues/3958) | lib/fs: nil pointer dereference | closed | Syncthing MtimeFS wrapper only |
| [#4017](https://github.com/syncthing/syncthing/issues/4017) | lib/model: Spurious TestDeregisterOnFailInCopy failure | closed | Syncthing internal test race |
| [#4022](https://github.com/syncthing/syncthing/issues/4022) | Setting password causes continuous restart of GUI server (bind: address already in use) | closed | GUI server; NodeFileSync has no GUI |
| [#4046](https://github.com/syncthing/syncthing/issues/4046) | Android, SD card: Large files fail to transfer with "truncate: invalid argument" | closed | Rechecked: Assembler does not pre-size temp files |
| [#4072](https://github.com/syncthing/syncthing/issues/4072) | KCP connection attempts block the connection service | closed | the client has one server channel and no peer connection loop |
| [#4082](https://github.com/syncthing/syncthing/issues/4082) | Transfer rates don't change on remote devices | closed | UI transfer-rate display |
| [#4094](https://github.com/syncthing/syncthing/issues/4094) | When adding ignores at folder creation time, .stignore file can't be created | closed | GUI share setup flow |
| [#4098](https://github.com/syncthing/syncthing/issues/4098) | toggle 'pause' button multiple times on share, seems to confuse synthings | closed | No pause feature in the roadmap |
| [#4109](https://github.com/syncthing/syncthing/issues/4109) | Accessibility issue on chrome | closed | Web UI accessibility |
| [#4127](https://github.com/syncthing/syncthing/issues/4127) | Theme change results in "Decoding posted config: unexpected EOF" | closed | GUI config POST; no web API |
| [#4133](https://github.com/syncthing/syncthing/issues/4133) | Large negative CPU utilization at startup (win7 64) | closed | Syncthing GUI CPU meter |
| [#4143](https://github.com/syncthing/syncthing/issues/4143) | Missing slash between folder path and file path in "failed items" dialog | closed | Rechecked: No code joins root and path for display; manifest joins with a single slash |
| [#4164](https://github.com/syncthing/syncthing/issues/4164) | Changed system name requires restart to take effect in outgoing hello messages | closed | Rechecked: device name is set once at enroll; no hello message or rename command |
| [#4170](https://github.com/syncthing/syncthing/issues/4170) | panic: bug: ClusterConfig called on closed or nonexistent connection | closed | Rechecked: No session handlers; calls are stateless |
| [#4177](https://github.com/syncthing/syncthing/issues/4177) | KCP: Data races in STUN stuff | closed | NodeFileSync has no NAT traversal |
| [#4183](https://github.com/syncthing/syncthing/issues/4183) | Shows zero CPU usage when started with -no-restart | closed | No monitor process in NodeFileSync |
| [#4213](https://github.com/syncthing/syncthing/issues/4213) | lib/sync: Spurious TestRWMutex failure on windows | closed | Syncthing sync-lib test timing |
| [#4216](https://github.com/syncthing/syncthing/issues/4216) | "Automatic upgrades" web GUI option in pre-release versions is misleading | closed | No auto-upgrade in NodeFileSync |
| [#4245](https://github.com/syncthing/syncthing/issues/4245) | relay server eats ram | closed | No relay server in NodeFileSync |
| [#4249](https://github.com/syncthing/syncthing/issues/4249) | Ignores editing modal shows lines from included files | closed | No include lines in NodeFileSync excludes |
| [#4255](https://github.com/syncthing/syncthing/issues/4255) | Log file grows too large | closed | Log rotation is in no deliverable |
| [#4278](https://github.com/syncthing/syncthing/issues/4278) | Port 0 listen address gets announced to discovery servers | closed | No global discovery in NodeFileSync |
| [#4279](https://github.com/syncthing/syncthing/issues/4279) | Devices "auto-unpause" after restart | closed | No pause feature in the roadmap |
| [#4297](https://github.com/syncthing/syncthing/issues/4297) | Default path set when editing existing folder without label | closed | GUI folder edit dialog |
| [#4351](https://github.com/syncthing/syncthing/issues/4351) | TestTrashcanCleanout fails randomly (v0.14.37) | closed | No versioning in NodeFileSync |
| [#4370](https://github.com/syncthing/syncthing/issues/4370) | lib/model:TestIgnores mysteriously fails on s390x architecture (0.14.37) | closed | Syncthing test on rare architecture |
| [#4377](https://github.com/syncthing/syncthing/issues/4377) | Chromium doesn't show the shared folder in popup (on device) | closed | Web UI popup |
| [#4414](https://github.com/syncthing/syncthing/issues/4414) | Broadcast beacon should not exit after single write error | closed | No local discovery beacon |
| [#4418](https://github.com/syncthing/syncthing/issues/4418) | No Global Discovery without Sync Protocol Listen Address | closed | No global discovery in NodeFileSync |
| [#4421](https://github.com/syncthing/syncthing/issues/4421) | Local network classification doesn't always work | closed | No LAN classification in NodeFileSync |
| [#4431](https://github.com/syncthing/syncthing/issues/4431) | Log output related to initial config loading is misleading | closed | Syncthing startup log wording |
| [#4432](https://github.com/syncthing/syncthing/issues/4432) | Fsync errors should not be reported to the console | closed | Rechecked: AtomicFiles does not fsync the directory; nothing to tolerate |
| [#4443](https://github.com/syncthing/syncthing/issues/4443) | lib/model: Filter out invalid symlinks on windows | closed | unsupported names are refused by the scan and reported (earlier lessons) |
| [#4444](https://github.com/syncthing/syncthing/issues/4444) | Spurious "allow usage reporting?" dialog when I've already said no | closed | No usage reporting in NodeFileSync |
| [#4453](https://github.com/syncthing/syncthing/issues/4453) | KCP keeps getting new NAT mappings | closed | NodeFileSync has no NAT traversal |
| [#4458](https://github.com/syncthing/syncthing/issues/4458) | Hashed GUI password should not be rehashed | closed | GUI password; no GUI |
| [#4474](https://github.com/syncthing/syncthing/issues/4474) | Spurious "allow anonymous usage reporting?" dialog on RC | closed | No usage reporting in NodeFileSync |
| [#4510](https://github.com/syncthing/syncthing/issues/4510) | Logging at info level and above should always include context | closed | Log style; no specific defect to guard |
| [#4526](https://github.com/syncthing/syncthing/issues/4526) | Parallel dial doesn't dial all addresses | closed | NodeFileSync has one server address |
| [#4528](https://github.com/syncthing/syncthing/issues/4528) | KCP gets confused which side it's on | closed | No KCP transport in NodeFileSync |
| [#4537](https://github.com/syncthing/syncthing/issues/4537) | Panic in "pfilter" package on 32 bit architectures | closed | Syncthing packet filter; no such package |
| [#4560](https://github.com/syncthing/syncthing/issues/4560) | Windows - External File Versioning Command path requires \\ instead of \ | closed | No versioning hooks in NodeFileSync |
| [#4569](https://github.com/syncthing/syncthing/issues/4569) | Advanced config doesn't handle arrays of objects | open | GUI config editor |
| [#4570](https://github.com/syncthing/syncthing/issues/4570) | Negative percentage and data to sync | closed | No progress bar in NodeFileSync |
| [#4581](https://github.com/syncthing/syncthing/issues/4581) | Doesn't build on Darwin with Go 1.10 | closed | Syncthing macOS build dependency |
| [#4590](https://github.com/syncthing/syncthing/issues/4590) | Path completion in new folder dialog does not work anymore | closed | No web UI |
| [#4593](https://github.com/syncthing/syncthing/issues/4593) | Fd leak when temp file cannot be truncated | closed | Rechecked: Handle closing on error paths uses try-with-resources; not observable in a unit test |
| [#4605](https://github.com/syncthing/syncthing/issues/4605) | Panic: runtime error related to KCP | closed | KCP transport; NodeFileSync uses gRPC |
| [#4613](https://github.com/syncthing/syncthing/issues/4613) | Progress emitter doesn't start from config change if disabled at startup | closed | No progress emitter in NodeFileSync |
| [#4616](https://github.com/syncthing/syncthing/issues/4616) | Send only folder out of sync due to ignored items | closed | No receive-only folders or override; read-only devices come with D7 |
| [#4634](https://github.com/syncthing/syncthing/issues/4634) | Panic when connecting to device with auto accept and paused folders | closed | NodeFileSync has no auto-accept |
| [#4636](https://github.com/syncthing/syncthing/issues/4636) | List of files needed on remote is not wrapped at word boundaries | closed | No web UI |
| [#4644](https://github.com/syncthing/syncthing/issues/4644) | Impossible to run non-release builds without deadlock detectors | closed | Syncthing debug env flags |
| [#4649](https://github.com/syncthing/syncthing/issues/4649) | UTF-8 normalization does not work correctly on ZFS. | closed | Rechecked: No collision check via stat exists; names are not normalised on disk |
| [#4654](https://github.com/syncthing/syncthing/issues/4654) | Upgrade system shows an error on RCs in some cases | closed | No auto-upgrade in NodeFileSync |
| [#4676](https://github.com/syncthing/syncthing/issues/4676) | Panic: fatal error: unexpected signal during runtime execution, Windows 7 32 bit | closed | Platform runtime crash |
| [#4679](https://github.com/syncthing/syncthing/issues/4679) | "Failed to lower process priority: set process group: operation not permitted" when session leader | closed | No priority tuning in NodeFileSync |
| [#4681](https://github.com/syncthing/syncthing/issues/4681) | "Failed to lower process priority: set niceness: permission denied" when already niced | closed | No priority tuning in NodeFileSync |
| [#4689](https://github.com/syncthing/syncthing/issues/4689) | Ignore patterns in web UI aren't reloaded if only comments change | closed | Rechecked: na: no reload cache in v1, excludes read fresh each scan |
| [#4738](https://github.com/syncthing/syncthing/issues/4738) | File restore doesn't work on one folder | closed | No versioning in NodeFileSync |
| [#4745](https://github.com/syncthing/syncthing/issues/4745) | Relay server doesn’t make outgoing HTTPS requests from its bind address | closed | No relay server in NodeFileSync |
| [#4755](https://github.com/syncthing/syncthing/issues/4755) | Date selector dialog on restore versions partially hidden | open | Web UI layout; no versioning |
| [#4759](https://github.com/syncthing/syncthing/issues/4759) | List of out of sync items from remote device is not displayed | closed | Web UI list |
| [#4762](https://github.com/syncthing/syncthing/issues/4762) | Fails to create folder root directory on Windows | closed | Rechecked: No Windows root creation code; Java NIO handles it |
| [#4764](https://github.com/syncthing/syncthing/issues/4764) | Env var for db metadata in help text differs from code | closed | Syncthing env var docs |
| [#4774](https://github.com/syncthing/syncthing/issues/4774) | Doesn't react to Ctrl-C when run in a subshell with -no-restart (Linux) | closed | No monitor process in NodeFileSync |
| [#4778](https://github.com/syncthing/syncthing/issues/4778) | Doesn't connect when multiple remote devices are using the same relay | closed | No relay in NodeFileSync |
| [#4780](https://github.com/syncthing/syncthing/issues/4780) | Logging debugging flags stay after disabling all debug facilities in the web UI | closed | Syncthing debug UI |
| [#4795](https://github.com/syncthing/syncthing/issues/4795) | Download rate shows zero even though there is activity | open | GUI rate display; no web UI. |
| [#4815](https://github.com/syncthing/syncthing/issues/4815) | Local host header check is too restrictive | closed | Web UI host header check; no web UI. |
| [#4840](https://github.com/syncthing/syncthing/issues/4840) | UPnP parse: Malformed root device description: not an InternetGatewayDevice. | open | UPnP; not in NodeFileSync. |
| [#4885](https://github.com/syncthing/syncthing/issues/4885) | . | closed | Report has no content; not a bug. |
| [#4897](https://github.com/syncthing/syncthing/issues/4897) | Pausing on introducer removes device on other devices | closed | Introducer feature; none in NodeFileSync. |
| [#4901](https://github.com/syncthing/syncthing/issues/4901) | API returns empty response if non-existing files are #included | closed | Syncthing #include directive; not in NodeFileSync. |
| [#4915](https://github.com/syncthing/syncthing/issues/4915) | .stignore is accidentaly overwritten by web UI on slow machines | closed | Web UI config save; no web UI. |
| [#4918](https://github.com/syncthing/syncthing/issues/4918) | GUI unresponsive or unusable with many folders or devices | closed | Web UI performance; no web UI. |
| [#4941](https://github.com/syncthing/syncthing/issues/4941) | "Watching for Changes" dialog undismissable | closed | Web UI dialog; no web UI. |
| [#4944](https://github.com/syncthing/syncthing/issues/4944) | Edit Folder UI displays default "Full Rescan Interval (s)" value instead of the actual one | closed | Web UI edit-folder dialog; no web UI. |
| [#4947](https://github.com/syncthing/syncthing/issues/4947) | Recent Changes shows empty folder label | closed | Web UI recent changes label; no web UI. |
| [#5012](https://github.com/syncthing/syncthing/issues/5012) | Cannot add new devices | closed | Web UI device dialog; no web UI. |
| [#5017](https://github.com/syncthing/syncthing/issues/5017) | "kiB" should be "KiB" | closed | Web UI unit label; no web UI. |
| [#5028](https://github.com/syncthing/syncthing/issues/5028) | RestartFolder deadlock | closed | no long-running folder restart: a sync is one command |
| [#5038](https://github.com/syncthing/syncthing/issues/5038) | Repeating INFO: UPnP parse: unrecognized UPnP device of type upnp:rootdevice | closed | UPnP; not in NodeFileSync. |
| [#5073](https://github.com/syncthing/syncthing/issues/5073) | lib/logger: tests fail due to compilation error with go 1.11 | closed | Go vet print-format build error; Go only. |
| [#5078](https://github.com/syncthing/syncthing/issues/5078) | panic: nil pointer dereference when unpausing folders | closed | Folder pause/resume not in NodeFileSync. |
| [#5092](https://github.com/syncthing/syncthing/issues/5092) | . | closed | Report has no content; not a bug. |
| [#5102](https://github.com/syncthing/syncthing/issues/5102) | GUI "Out of sync" modal oscillates between pages after rapid page switches | open | Web UI modal; no web UI. |
| [#5117](https://github.com/syncthing/syncthing/issues/5117) | cmd/stdiscosrv: Not enough traffic breaks replication between discovery servers | closed | Discovery server replication; no discovery. |
| [#5130](https://github.com/syncthing/syncthing/issues/5130) | "Revert Local Changes" button stays when the file causing it is deleted | closed | Receive-only folders not built. |
| [#5131](https://github.com/syncthing/syncthing/issues/5131) | Progress updates are ignored for send only folders | closed | the agent status shows no byte progress |
| [#5151](https://github.com/syncthing/syncthing/issues/5151) | cmd/stdiscosrv: Should not allow localhost addresses | closed | Discovery server; no discovery. |
| [#5180](https://github.com/syncthing/syncthing/issues/5180) | Docker image fails when PGID set to existing group | closed | Docker packaging; not NodeFileSync. |
| [#5182](https://github.com/syncthing/syncthing/issues/5182) | Outgoing Rate Limit showing twice on remote devices | closed | Web UI rate limit label; no web UI. |
| [#5185](https://github.com/syncthing/syncthing/issues/5185) | New folder banner does not appear | closed | Pending folder banner; discovery and web UI. |
| [#5190](https://github.com/syncthing/syncthing/issues/5190) | Javascript error in connection with new device notification | closed | Web UI JavaScript error; no web UI. |
| [#5213](https://github.com/syncthing/syncthing/issues/5213) | Decoding posted config: “undefined”: device ID invalid: incorrect length | closed | REST config POST; no REST API or web UI. |
| [#5223](https://github.com/syncthing/syncthing/issues/5223) | gui: "Restore Versions": Error: $scope.restoreVersions.tree.filterNodes is not a function | closed | Versioning restore UI; no versioning. |
| [#5226](https://github.com/syncthing/syncthing/issues/5226) | Watcher fails due to filepath.EvalSymlinks error (FindFirstFile) | closed | Windows path prefix; covered by the manual checklist |
| [#5234](https://github.com/syncthing/syncthing/issues/5234) | Panic: sequence index corruption | closed | LevelDB sequence index; no sequences in NodeFileSync. |
| [#5245](https://github.com/syncthing/syncthing/issues/5245) | `TestInternalScan` fails on OpenBSD | closed | BSD-only flaky test. |
| [#5249](https://github.com/syncthing/syncthing/issues/5249) | Impossible to change device name from web UI | closed | Web UI device name; no web UI. |
| [#5253](https://github.com/syncthing/syncthing/issues/5253) | GUI is messed up | closed | Web UI layout; no web UI. |
| [#5257](https://github.com/syncthing/syncthing/issues/5257) | Sequence index is defective | closed | Sequence index checker; no sequences in NodeFileSync. |
| [#5270](https://github.com/syncthing/syncthing/issues/5270) | panic: interface conversion: interface {} is map[string]string, not map[string]interface {} | closed | Syncthing config XML; not in NodeFileSync. |
| [#5288](https://github.com/syncthing/syncthing/issues/5288) | Errors running "ip" and "route" as snap package | closed | Snap packaging; not NodeFileSync. |
| [#5296](https://github.com/syncthing/syncthing/issues/5296) | strelaypoolsrv, cmd/ursrv: Google maps issue in the GUI | closed | Web UI map key; no web UI. |
| [#5308](https://github.com/syncthing/syncthing/issues/5308) | FreeBSD: Create new file does not generate a fs event. | closed | FreeBSD watcher; BSD-only. |
| [#5324](https://github.com/syncthing/syncthing/issues/5324) | Incorrect warning when --home and path on same directory level | closed | Syncthing --home warning; not in NodeFileSync. |
| [#5330](https://github.com/syncthing/syncthing/issues/5330) | Version in about dialog doesn't update on upgrade | open | Web UI about dialog; no web UI. |
| [#5332](https://github.com/syncthing/syncthing/issues/5332) | Duplicate Files Names in Out of Sync List | closed | Web UI out-of-sync list; no web UI. |
| [#5338](https://github.com/syncthing/syncthing/issues/5338) | Version restore not possible with custom versioning path set | closed | Versioning; not in NodeFileSync. |
| [#5340](https://github.com/syncthing/syncthing/issues/5340) | Incorrectly out of sync, sequence number oddness. | closed | BEP sequence numbers; not in NodeFileSync. |
| [#5348](https://github.com/syncthing/syncthing/issues/5348) | Web GUI doesn't work in older browsers | closed | Web UI in old browsers; no web UI. |
| [#5354](https://github.com/syncthing/syncthing/issues/5354) | WebUI updated even if server has not processed changes | closed | Web UI settings save; no web UI. |
| [#5372](https://github.com/syncthing/syncthing/issues/5372) | Event system can cause deadlock | closed | Event bus; not in NodeFileSync. |
| [#5389](https://github.com/syncthing/syncthing/issues/5389) | gui: Missing icon in footer | closed | Web UI icon; no web UI. |
| [#5390](https://github.com/syncthing/syncthing/issues/5390) | gui: Current file not on top of list (out of sync items) | open | Web UI out-of-sync order; no web UI. |
| [#5400](https://github.com/syncthing/syncthing/issues/5400) | gui: Impossible to change upgrade policy on an RC | closed | Web UI upgrade policy; no auto-upgrade. |
| [#5401](https://github.com/syncthing/syncthing/issues/5401) | panic: runtime error: invalid memory address or nil pointer dereference in ignore.go | closed | Rechecked: na: no async matcher init; matcher built before the scan |
| [#5403](https://github.com/syncthing/syncthing/issues/5403) | lib/rc: Unreleased lock | closed | Syncthing rc lib; not in NodeFileSync. |
| [#5408](https://github.com/syncthing/syncthing/issues/5408) | Selection of time in versions GUI not possible without editing the string inside the textfield | closed | Web UI time picker; no web UI. |
| [#5421](https://github.com/syncthing/syncthing/issues/5421) | WebGui: Locally Changed Items vanish when clicking 10\|25\|50 | closed | Web UI list; no web UI. |
| [#5425](https://github.com/syncthing/syncthing/issues/5425) | Allow editing ignore patterns texterea in GUI's folder dialog even when #include fails | closed | Web UI ignore editor; no web UI. |
| [#5426](https://github.com/syncthing/syncthing/issues/5426) | Old device removed from introducer isn't removable from other devices | closed | Introducer; not in NodeFileSync. |
| [#5482](https://github.com/syncthing/syncthing/issues/5482) | . | closed | Report has no content; not a bug. |
| [#5493](https://github.com/syncthing/syncthing/issues/5493) | Monitor bug: TERM signaling not passed to syncthing process | closed | Monitor launcher signals; not built. |
| [#5531](https://github.com/syncthing/syncthing/issues/5531) | Flush to database based on size instead of entries | closed | Rechecked: no batched database writes; each state file is written whole and atomically |
| [#5541](https://github.com/syncthing/syncthing/issues/5541) | Emit "added" instead of "modified" event when a deleted files is created again | closed | Syncthing event API, no equivalent |
| [#5557](https://github.com/syncthing/syncthing/issues/5557) | Hashing performance degradation when using large blocks | closed | Rechecked: Throughput benchmark is not a reliable unit test |
| [#5599](https://github.com/syncthing/syncthing/issues/5599) | . | closed | No content, not a bug report |
| [#5624](https://github.com/syncthing/syncthing/issues/5624) | Simple Syncthing invocations take a long time to run | closed | Go CLI startup on MIPS, no equivalent |
| [#5652](https://github.com/syncthing/syncthing/issues/5652) | Connection error after closing failed items list and opening another list | closed | GUI, not in NodeFileSync |
| [#5656](https://github.com/syncthing/syncthing/issues/5656) | undesired renames of folders when using auto-accept | closed | Auto-accept folders, not in v1 |
| [#5674](https://github.com/syncthing/syncthing/issues/5674) | panic: close of closed channel | closed | Go channel semantics, Java codebase |
| [#5676](https://github.com/syncthing/syncthing/issues/5676) | Systemd circular dependency prevents startup | closed | Systemd packaging |
| [#5678](https://github.com/syncthing/syncthing/issues/5678) | Connection closing deadlocks on send error | closed | Rechecked: No server-side stream sender that can block; responses go through gRPC |
| [#5704](https://github.com/syncthing/syncthing/issues/5704) | Failure to fsync() files should not be fatal | closed | Rechecked: No directory fsync and no fsync fallback to mock; AtomicFiles fsyncs only its temp file |
| [#5765](https://github.com/syncthing/syncthing/issues/5765) | Verioner cleanup looks at the wrong time | closed | Versioning, not in v1 |
| [#5766](https://github.com/syncthing/syncthing/issues/5766) | Support bundle doesn't include errors list, instead printing `Support bundle: failed to create errors.json: <nil>` | closed | No support bundle feature |
| [#5767](https://github.com/syncthing/syncthing/issues/5767) | Runs out of file descriptors since QUIC addition | closed | QUIC transport, not in NodeFileSync |
| [#5777](https://github.com/syncthing/syncthing/issues/5777) | Spurious need to "revert" nonexistent changes with Receive Only folder on Android | closed | Android, receive-only mode not in v1 |
| [#5794](https://github.com/syncthing/syncthing/issues/5794) | "Auto accept folders" doesn't work, deadlocks. | closed | Auto-accept folders, not in v1 |
| [#5801](https://github.com/syncthing/syncthing/issues/5801) | panic: close of nil channel in relay client stop | closed | Relay, not in NodeFileSync |
| [#5803](https://github.com/syncthing/syncthing/issues/5803) | . | closed | No content, not a bug report |
| [#5807](https://github.com/syncthing/syncthing/issues/5807) | Staggered ver: WARNING: versioner: lstat … no such file or directory | closed | Versioning, not in v1 |
| [#5809](https://github.com/syncthing/syncthing/issues/5809) | stdiscosrv failed to load keypair without proper error message | closed | Discovery server, not in NodeFileSync |
| [#5810](https://github.com/syncthing/syncthing/issues/5810) | GUI theme not changing on WebKit-based/like browsers | closed | GUI, not in NodeFileSync |
| [#5820](https://github.com/syncthing/syncthing/issues/5820) | panic: slice bounds out of range in github.com/!audrius!butkevicius/pfilter | closed | QUIC transport, not in NodeFileSync |
| [#5824](https://github.com/syncthing/syncthing/issues/5824) | Sync Protocol Listen Address in Actions behaves badly | closed | GUI, not in NodeFileSync |
| [#5827](https://github.com/syncthing/syncthing/issues/5827) | IPv6 interface suffix in remote device address doesn't work | closed | Dialer address parsing, not applicable |
| [#5839](https://github.com/syncthing/syncthing/issues/5839) | Prevent leaking log info into stack traces | closed | Rechecked: Product wants paths in errors, opposite lesson |
| [#5849](https://github.com/syncthing/syncthing/issues/5849) | Cannot concatenate external versioner template variables ("%FOLDER_PATH%/%FILE_PATH%") | closed | Versioning, not in v1 |
| [#5859](https://github.com/syncthing/syncthing/issues/5859) | Duplicate local device (1.2.1-rc.1) | closed | GUI and device config, not in NodeFileSync |
| [#5861](https://github.com/syncthing/syncthing/issues/5861) | Relay connecting is broken (1.2.1-rc.1) | closed | Relay, not in NodeFileSync |
| [#5866](https://github.com/syncthing/syncthing/issues/5866) | No indication in GUI that Syncthing has been shut down | closed | GUI, not in NodeFileSync |
| [#5867](https://github.com/syncthing/syncthing/issues/5867) | Progress bar not visible | closed | GUI, not in NodeFileSync |
| [#5869](https://github.com/syncthing/syncthing/issues/5869) | v1.2.1-rc2 no client restart on upgrade | closed | Auto-upgrade and packaging |
| [#5872](https://github.com/syncthing/syncthing/issues/5872) | Panic in 1.2.1 rc-2 | closed | GUI HTTP server, not in NodeFileSync |
| [#5880](https://github.com/syncthing/syncthing/issues/5880) | panic: runtime error: invalid memory address or nil pointer dereference in loadIgnoreFile | closed | Rechecked: na: no null filesystem handle; FolderRecord rejects null path |
| [#5888](https://github.com/syncthing/syncthing/issues/5888) | Adding/updating pending folders is inefficient | closed | Pending folders, auto-accept not in v1 |
| [#5891](https://github.com/syncthing/syncthing/issues/5891) | Version output is not always the first log line | closed | Crash reporter specific |
| [#5908](https://github.com/syncthing/syncthing/issues/5908) | panic: close of closed channel in lib/syncthing when shutting down | closed | Go channel semantics, Java codebase |
| [#5932](https://github.com/syncthing/syncthing/issues/5932) | panic: close of closed channel in utils/service.Stop() | closed | Go channel semantics, Java codebase |
| [#5933](https://github.com/syncthing/syncthing/issues/5933) | panic: close of closed channel in app.Stop() | closed | Go channel semantics, Java codebase |
| [#5934](https://github.com/syncthing/syncthing/issues/5934) | Dialing regards any established connection as successful / does not check device ID | closed | BEP dialer, not in NodeFileSync |
| [#5955](https://github.com/syncthing/syncthing/issues/5955) | . | closed | No content, not a bug report |
| [#5970](https://github.com/syncthing/syncthing/issues/5970) | Crashes in initial scan | closed | Rechecked: ManifestBuilder has no event logger dependency |
| [#5980](https://github.com/syncthing/syncthing/issues/5980) | (De)select all not working in add device dialog | closed | GUI, not in NodeFileSync |
| [#5985](https://github.com/syncthing/syncthing/issues/5985) | Log spam and high CPU use if #include path is wrong in .stignore | closed | Syncthing #include directive, not in NodeFileSync |
| [#5993](https://github.com/syncthing/syncthing/issues/5993) | Build information missing in discovery and relay server binaries | closed | Packaging, discovery and relay |
| [#5995](https://github.com/syncthing/syncthing/issues/5995) | Usage-reported transfer stats are meaningless | closed | Usage reporting, not in NodeFileSync |
| [#6008](https://github.com/syncthing/syncthing/issues/6008) | . | closed | No content, not a bug report |
| [#6017](https://github.com/syncthing/syncthing/issues/6017) | Encoding issue with folder-label and folder-id | closed | Rechecked: No folder-name logging to check; no log format built |
| [#6019](https://github.com/syncthing/syncthing/issues/6019) | panic: sync: WaitGroup is reused before previous Wait has returned | closed | Go sync primitives, Java codebase |
| [#6040](https://github.com/syncthing/syncthing/issues/6040) | Shows authentication warning when listening on UNIX socket | closed | Admin web interface, not in NodeFileSync |
| [#6044](https://github.com/syncthing/syncthing/issues/6044) | Clicking "Save" in options says "You have unsaved changes" when changing automatic upgrade setting | closed | GUI, not in NodeFileSync |
| [#6049](https://github.com/syncthing/syncthing/issues/6049) | Hostnames resolving to localhost are not considered 'local' in remote access warning | closed | GUI, not in NodeFileSync |
| [#6050](https://github.com/syncthing/syncthing/issues/6050) | No indication in GUI that Syncthing has been shut down | closed | GUI, not in NodeFileSync |
| [#6058](https://github.com/syncthing/syncthing/issues/6058) | After-icon line breaks in GUI | closed | GUI, not in NodeFileSync |
| [#6081](https://github.com/syncthing/syncthing/issues/6081) | QUIC accept error loops too quickly, causing excessive log output | closed | QUIC transport, not in NodeFileSync |
| [#6086](https://github.com/syncthing/syncthing/issues/6086) | Default Folder uses different config than user-created folders | closed | GUI and config defaults |
| [#6093](https://github.com/syncthing/syncthing/issues/6093) | cmd/stdiscosrv: Data race in replication | closed | Discovery server, not in NodeFileSync |
| [#6104](https://github.com/syncthing/syncthing/issues/6104) | Windows: Syncthing log file filling up primary drive. | closed | Rechecked: No file logging in core |
| [#6136](https://github.com/syncthing/syncthing/issues/6136) | API + UI device last seen is empty/Never | closed | Syncthing REST API, not in NodeFileSync |
| [#6206](https://github.com/syncthing/syncthing/issues/6206) | Soft limit for maxfiles is NOT increased to the hard one on macOS | closed | macOS-only |
| [#6213](https://github.com/syncthing/syncthing/issues/6213) | Tone down STUN logging a bit | closed | NAT traversal, not in NodeFileSync |
| [#6222](https://github.com/syncthing/syncthing/issues/6222) | Connection Error on Listing More Locally Changed Files | closed | GUI, not in NodeFileSync |
| [#6234](https://github.com/syncthing/syncthing/issues/6234) | Docker image uses wrong path for default folder | closed | Packaging, Docker image |
| [#6240](https://github.com/syncthing/syncthing/issues/6240) | GUI: ignore patterns path is one row too low | closed | GUI, not in NodeFileSync |
| [#6268](https://github.com/syncthing/syncthing/issues/6268) | Out of sync panel layout overflows | closed | GUI, not in NodeFileSync |
| [#6281](https://github.com/syncthing/syncthing/issues/6281) | Progress emitter uses 100% CPU | closed | there is no progress emitter |
| [#6289](https://github.com/syncthing/syncthing/issues/6289) | "general SOCKS server failure" since syncthing 1.3.3 | closed | Relay and SOCKS, not in NodeFileSync |
| [#6304](https://github.com/syncthing/syncthing/issues/6304) | Syncing issues, database missing sequence entries | closed | Rechecked: no sequence numbers in index |
| [#6335](https://github.com/syncthing/syncthing/issues/6335) | Crash or hard shutdown can case database inconsistency, out of sync | closed | Rechecked: no sequence numbers in index |
| [#6365](https://github.com/syncthing/syncthing/issues/6365) | Connection errors not shown in GUI | closed | GUI and address annotation, no GUI in NodeFileSync |
| [#6368](https://github.com/syncthing/syncthing/issues/6368) | Nil dereference panic in dialer | closed | Relay and TCP ping dialer, no relays |
| [#6381](https://github.com/syncthing/syncthing/issues/6381) | Metadata shows twice the real amount of data in a folder | closed | Rechecked: No running totals in the server index; it is rebuilt from files |
| [#6397](https://github.com/syncthing/syncthing/issues/6397) | Loop migrating database | closed | No DB schema migration in v1 |
| [#6408](https://github.com/syncthing/syncthing/issues/6408) | Page numbering on "Out of Sync" pop-up | open | GUI pagination |
| [#6410](https://github.com/syncthing/syncthing/issues/6410) | Wrong 30-days-interval in staggered versioning | closed | Versioning, v1 has no history |
| [#6415](https://github.com/syncthing/syncthing/issues/6415) | Loop in database migration "folder db index missing" after upgrade to v1.4.0 | closed | No DB schema migration in v1 |
| [#6430](https://github.com/syncthing/syncthing/issues/6430) | Incorrect out-of-sync/locally changed status indication on folders | closed | status lists the files, it shows no counts or sizes |
| [#6436](https://github.com/syncthing/syncthing/issues/6436) | Revert Local Changes red button does not work correctly | closed | GUI button |
| [#6440](https://github.com/syncthing/syncthing/issues/6440) | Doesn't run monitor process when started with STNORESTART=1 | closed | Syncthing monitor process, env flag |
| [#6450](https://github.com/syncthing/syncthing/issues/6450) | LDAP auth doesn't handle LDAPS with certificate validation | closed | No LDAP auth in NodeFileSync |
| [#6497](https://github.com/syncthing/syncthing/issues/6497) | Relay pool srv map: circles in the wrong place | open | Relay pool UI |
| [#6499](https://github.com/syncthing/syncthing/issues/6499) | panic: nil pointer dereference in usage reporting | closed | Usage reporting, not in NodeFileSync |
| [#6513](https://github.com/syncthing/syncthing/issues/6513) | Upgrade check at start is very aggressive | closed | Upgrade server check, not in NodeFileSync |
| [#6552](https://github.com/syncthing/syncthing/issues/6552) | panic: Stop called more than once on ... created by nat.Service | closed | NAT service |
| [#6560](https://github.com/syncthing/syncthing/issues/6560) | GUI JS error on when downloading files | closed | Web GUI |
| [#6564](https://github.com/syncthing/syncthing/issues/6564) | Closing an already removed connection causes GUI error message | closed | GUI message on connection close |
| [#6576](https://github.com/syncthing/syncthing/issues/6576) | Versioning params in config flip flop in order | closed | Versioning config |
| [#6578](https://github.com/syncthing/syncthing/issues/6578) | . | closed | Empty report |
| [#6597](https://github.com/syncthing/syncthing/issues/6597) | setLowPriority should not increase process priority when already lower (in Windows) | closed | Windows process priority of Syncthing child |
| [#6604](https://github.com/syncthing/syncthing/issues/6604) | Docker healthcheck fails when run in host network | closed | Syncthing GUI healthcheck, host network |
| [#6636](https://github.com/syncthing/syncthing/issues/6636) | user systemd file is broken | closed | Syncthing systemd unit |
| [#6653](https://github.com/syncthing/syncthing/issues/6653) | panic: nil pointer dereference in leveldb.(*DB).isClosed() | closed | LevelDB, NodeFileSync uses its own store |
| [#6655](https://github.com/syncthing/syncthing/issues/6655) | panic: nil pointer dereference in checkUpgrade() | closed | Upgrade check |
| [#6675](https://github.com/syncthing/syncthing/issues/6675) | Local discovery of 5 nodes only happens in one node | closed | Local discovery, not in NodeFileSync |
| [#6679](https://github.com/syncthing/syncthing/issues/6679) | QUIC listener is not added when default TCP port is unavailable | closed | QUIC, not in NodeFileSync |
| [#6680](https://github.com/syncthing/syncthing/issues/6680) | Local discovery only keeps one address per device | open | Local discovery |
| [#6683](https://github.com/syncthing/syncthing/issues/6683) | Compilation error | closed | Syncthing relay server build |
| [#6685](https://github.com/syncthing/syncthing/issues/6685) | Device list display broken in Advanced settings | closed | GUI |
| [#6687](https://github.com/syncthing/syncthing/issues/6687) | Variable placeholders not filled: {%device%} wants to share folder ... | closed | GUI template |
| [#6698](https://github.com/syncthing/syncthing/issues/6698) | panic: runtime error: invalid memory address on mac | closed | Old macOS build, no reproducible detail |
| [#6701](https://github.com/syncthing/syncthing/issues/6701) | Syncthing 1.5.0+ auto upgrades even with auto upgrades disabled in config | closed | Syncthing auto-upgrade |
| [#6706](https://github.com/syncthing/syncthing/issues/6706) | Changing a folder in web UI removes introduced-by info | closed | Web UI, introducer |
| [#6708](https://github.com/syncthing/syncthing/issues/6708) | Updating to 1.6.1 killed the whole home network (unintended ARP poisoning?) | closed | Local discovery and network, not in NodeFileSync |
| [#6731](https://github.com/syncthing/syncthing/issues/6731) | allowedNetworks from https://docs.syncthing.net has no value in .config. Does it sill exist? | closed | Syncthing config docs |
| [#6733](https://github.com/syncthing/syncthing/issues/6733) | strelaysrv can't propely unmarshall a response when joining a pool | closed | Relay pool |
| [#6759](https://github.com/syncthing/syncthing/issues/6759) | Run sync as superuser | closed | Android root setting |
| [#6771](https://github.com/syncthing/syncthing/issues/6771) | 2020-06-20 13:17:50: upgrading: gzip: invalid header | closed | Syncthing self-upgrade |
| [#6781](https://github.com/syncthing/syncthing/issues/6781) | Minor Doc change suggestion | closed | Syncthing FAQ docs |
| [#6789](https://github.com/syncthing/syncthing/issues/6789) | Docker: 'standard_init_linux.go:211 exec user process caused exec format error' | closed | Syncthing Docker image architecture |
| [#6792](https://github.com/syncthing/syncthing/issues/6792) | "gzip: invalid header" error when upgrading to v1.6.1 | closed | Syncthing self-upgrade |
| [#6810](https://github.com/syncthing/syncthing/issues/6810) | no AAAA dns entry for relays.syncthing.net | closed | Relay DNS |
| [#6819](https://github.com/syncthing/syncthing/issues/6819) | Cannot view versions if the versions folder contains alien, forbidden folder | closed | Versioning, v1 has no history |
| [#6820](https://github.com/syncthing/syncthing/issues/6820) | <ignoredFolder> config option has no effect | closed | Syncthing config XML |
| [#6823](https://github.com/syncthing/syncthing/issues/6823) | Syncthing 1.7.0 performs UPnP with NAT traversal disabled | closed | UPnP, not in NodeFileSync |
| [#6831](https://github.com/syncthing/syncthing/issues/6831) | v1.7.1 release note fetchable at same location as previous releases | closed | Syncthing release downloads |
| [#6833](https://github.com/syncthing/syncthing/issues/6833) | Docker README link broken in main README and DockerHub | closed | Syncthing docs link |
| [#6836](https://github.com/syncthing/syncthing/issues/6836) | The Docker hub documentation points to a non-existing README-docker.md file | closed | Syncthing docs link |
| [#6840](https://github.com/syncthing/syncthing/issues/6840) | Bandwidth limits do not work | closed | No bandwidth limit in NodeFileSync plan |
| [#6854](https://github.com/syncthing/syncthing/issues/6854) | No update since 1.7.1 release | closed | Syncthing package repos |
| [#6859](https://github.com/syncthing/syncthing/issues/6859) | . | closed | Empty report |
| [#6864](https://github.com/syncthing/syncthing/issues/6864) | Folder incorrectly marked "Up to Date" after switching from "Receive Only" to "Send & Receive" | closed | Folder type modes not in plan |
| [#6867](https://github.com/syncthing/syncthing/issues/6867) | Certificate error when built with Go 1.15 | closed | Syncthing TLS certificates |
| [#6875](https://github.com/syncthing/syncthing/issues/6875) | Copy range method "all" prevents sync | closed | Syncthing copy range option |
| [#6886](https://github.com/syncthing/syncthing/issues/6886) | . | closed | Empty report |
| [#6889](https://github.com/syncthing/syncthing/issues/6889) | test failures with Go 1.15 | closed | Syncthing Go TLS test failures |
| [#6890](https://github.com/syncthing/syncthing/issues/6890) | Wrong SHA256 in sha1sum.txt.asc for currently latest version | closed | Syncthing release checksums |
| [#6892](https://github.com/syncthing/syncthing/issues/6892) | Syncthing 1.8.0 trying to connect via wrong network route | closed | Syncthing network routing |
| [#6898](https://github.com/syncthing/syncthing/issues/6898) | tests in TestCopyRange fail on ppc64le with "inappropriate ioctl for device" | closed | Syncthing copy range, platform test |
| [#6899](https://github.com/syncthing/syncthing/issues/6899) | Timed out local discovery entries are exposed in the discovery API, should not be | open | Local discovery |
| [#6908](https://github.com/syncthing/syncthing/issues/6908) | NAT service fails to terminate during Shutdown | closed | NAT service |
| [#6910](https://github.com/syncthing/syncthing/issues/6910) | Local Additions when deleting file after changing folder type from SR to RO | closed | Folder types not in plan |
| [#6927](https://github.com/syncthing/syncthing/issues/6927) | iframe embedding using foreign host not working due to cookie policies | closed | Web UI cookies |
| [#6930](https://github.com/syncthing/syncthing/issues/6930) | Can't add new folder with versioning enabled, Cleanup Interval field lacks default value | closed | Versioning UI |
| [#6933](https://github.com/syncthing/syncthing/issues/6933) | local discovery announce messages do not include actual local IP addresses | closed | Local discovery |
| [#6934](https://github.com/syncthing/syncthing/issues/6934) | footer in web too big. | closed | Web GUI CSS |
| [#6936](https://github.com/syncthing/syncthing/issues/6936) | Relay pool server permanent relays incorrect handling | closed | Relay pool |
| [#6940](https://github.com/syncthing/syncthing/issues/6940) | TypeError: Object doesn't support property or method 'startsWith' in IE 11 / Windows 7 | closed | Web GUI, IE11 |
| [#6943](https://github.com/syncthing/syncthing/issues/6943) | Missing strings for translation | closed | i18n strings, no NodeFileSync equivalent |
| [#6946](https://github.com/syncthing/syncthing/issues/6946) | problem syncing across a hotspot | closed | wifi hotspot discovery and connectivity, no equivalent |
| [#6955](https://github.com/syncthing/syncthing/issues/6955) | Fedora 33 (x86_64) - Syncthing crashes and fails to start | closed | distro packaging, TLS library panic at start |
| [#6961](https://github.com/syncthing/syncthing/issues/6961) | Accounting issue with receive-only deleted files causing spurious 95% completion for remote devices | closed | No receive-only folders |
| [#6967](https://github.com/syncthing/syncthing/issues/6967) | Docker container increased memory usage | closed | Rechecked: needs 500K-file heap measurement, not a unit test |
| [#6968](https://github.com/syncthing/syncthing/issues/6968) | Very slow scans on Windows in 1.9.0 | closed | Rechecked: Single case-fold code path, no cost issue |
| [#6981](https://github.com/syncthing/syncthing/issues/6981) | Out of memory since 1.9.0 | closed | Rechecked: needs 500K-file run under 512 MB limit, not a unit test |
| [#6991](https://github.com/syncthing/syncthing/issues/6991) | Incorrect sorting on Statistics Page | closed | web statistics page, no NodeFileSync equivalent |
| [#7004](https://github.com/syncthing/syncthing/issues/7004) | GUI displays text (key value pairs?) at the bottom after conflict is detected | closed | GUI conflict display, no conflict copies in NodeFileSync |
| [#7007](https://github.com/syncthing/syncthing/issues/7007) | Windows 10 Detects PUA:Win32/CandyOpen | closed | antivirus false positive on installer binary |
| [#7021](https://github.com/syncthing/syncthing/issues/7021) | Tests fail when building the Alpine pkg on aarch64 | closed | distro package build test failure |
| [#7033](https://github.com/syncthing/syncthing/issues/7033) | Default Folder uses different config than user-created folders | closed | Syncthing config XML defaults, no equivalent |
| [#7035](https://github.com/syncthing/syncthing/issues/7035) | Devices Announcing LAN addresses even with AnnounceLANAddresses set to off/false | closed | LAN address announcement, no discovery in NodeFileSync |
| [#7054](https://github.com/syncthing/syncthing/issues/7054) | web interface: Latest Change line in Folders section isn't updated | closed | web UI status line, no NodeFileSync equivalent |
| [#7063](https://github.com/syncthing/syncthing/issues/7063) | panic: runtime error: invalid memory address or nil pointer dereference | closed | generic panic with no cause, labelled not-our-bug |
| [#7068](https://github.com/syncthing/syncthing/issues/7068) | "Restore Versions" GUI breaks when path exists as both directory and file | closed | versioning UI, no version history in v1 |
| [#7073](https://github.com/syncthing/syncthing/issues/7073) | Syncthing docker image fails on startup with chown permission denied | closed | container image permissions under Podman |
| [#7077](https://github.com/syncthing/syncthing/issues/7077) | GUI stuck with "id is not defined" error when trying to ignore non-existent folder | closed | web GUI ignore button |
| [#7090](https://github.com/syncthing/syncthing/issues/7090) | panics in failure reporting | closed | failure reporting service, no NodeFileSync equivalent |
| [#7103](https://github.com/syncthing/syncthing/issues/7103) | Compile error | closed | build error from dependency download |
| [#7113](https://github.com/syncthing/syncthing/issues/7113) | JS error when accepting new device | closed | web GUI device acceptance |
| [#7116](https://github.com/syncthing/syncthing/issues/7116) | Syncthing still wakes up my drives | closed | the hourly rescan reads metadata only; keeping a disk asleep is a setting of the machine |
| [#7122](https://github.com/syncthing/syncthing/issues/7122) | Sometimes indexes for some folders aren't sent after starting Syncthing | closed | no cluster config exchange: the client asks the server for the manifest |
| [#7124](https://github.com/syncthing/syncthing/issues/7124) | . | closed | report has no content |
| [#7137](https://github.com/syncthing/syncthing/issues/7137) | [Untrusted] Remove Unexpected Items leaves things behind | closed | encrypted untrusted device feature |
| [#7138](https://github.com/syncthing/syncthing/issues/7138) | Wrong theme on selection | closed | GUI theme |
| [#7144](https://github.com/syncthing/syncthing/issues/7144) | Quic spamming address resolving | closed | QUIC address resolution, no QUIC |
| [#7152](https://github.com/syncthing/syncthing/issues/7152) | Restart of Syncthing with receive-encrypted folder creates sync-conflicts, adds as unexpected items | closed | encrypted receive folder feature |
| [#7153](https://github.com/syncthing/syncthing/issues/7153) | Deleted locally changed items still shown as locally changed | closed | No receive-only folders |
| [#7165](https://github.com/syncthing/syncthing/issues/7165) | Connections aren't actually closed when closing a protocol connection | closed | Rechecked: No server session or transport object owned by the protocol layer |
| [#7175](https://github.com/syncthing/syncthing/issues/7175) | Systemd unit does not start due to hardening options SystemCallArchitectures | closed | systemd unit hardening on ARM |
| [#7184](https://github.com/syncthing/syncthing/issues/7184) | Spurious unexpected directory in untrusted folder | closed | encrypted untrusted folder name splitting |
| [#7195](https://github.com/syncthing/syncthing/issues/7195) | Receive Only Folder: No Local Changes shown, but one file isn't deleted. | closed | No receive-only folders |
| [#7197](https://github.com/syncthing/syncthing/issues/7197) | In Recent Changes, the Device column is empty | closed | web UI recent changes view |
| [#7213](https://github.com/syncthing/syncthing/issues/7213) | Encrypted folder with password on untrusted device produces gui errors. Syncing not possible. | closed | encrypted untrusted folder feature |
| [#7218](https://github.com/syncthing/syncthing/issues/7218) | LAN sync throughput regression | closed | LAN path selection, no discovery or relays |
| [#7243](https://github.com/syncthing/syncthing/issues/7243) | Syncthing is not connecting to remote devices | closed | discovery or relay connection issue |
| [#7248](https://github.com/syncthing/syncthing/issues/7248) | Out of Sync happens often | closed | vague report, no reproduction |
| [#7257](https://github.com/syncthing/syncthing/issues/7257) | Rescan All button should be greyed out when all folders are paused. | closed | web GUI button state |
| [#7258](https://github.com/syncthing/syncthing/issues/7258) | Non-working folder ignore button (only in untrusted) | closed | web GUI ignore button, untrusted mode |
| [#7260](https://github.com/syncthing/syncthing/issues/7260) | [Cosmetic] No favicon for bookmark | closed | web GUI cookie and favicon |
| [#7267](https://github.com/syncthing/syncthing/issues/7267) | GUI log tailing is broken if closed when scrolled up | closed | web GUI log view |
| [#7279](https://github.com/syncthing/syncthing/issues/7279) | Cannot install syncthing on Windows 7 | closed | Windows 7 installer for old version |
| [#7282](https://github.com/syncthing/syncthing/issues/7282) | Syncthing install via brew fails on M1 Big Sur | closed | macOS Homebrew install |
| [#7284](https://github.com/syncthing/syncthing/issues/7284) | Do not touch .stignore on saving folder config when ignore patterns have not changed | closed | Rechecked: na: excludes live in registry JSON, no separate exclude file to touch |
| [#7287](https://github.com/syncthing/syncthing/issues/7287) | Tons of "Found x elements with non-unique id #optionsInputX" JavaScript errors when opening Advanced Configuration | closed | web GUI JavaScript errors |
| [#7289](https://github.com/syncthing/syncthing/issues/7289) | TCP port 0 is announced in the LAN beacon | closed | LAN beacon discovery |
| [#7291](https://github.com/syncthing/syncthing/issues/7291) | GUI check for own/already-existing device ID could be better | closed | web GUI device ID check |
| [#7294](https://github.com/syncthing/syncthing/issues/7294) | Synchronization does not work at all Android <> Linux | closed | Android client, no equivalent |
| [#7300](https://github.com/syncthing/syncthing/issues/7300) | syslog flooded with multicastBeacon: Failed service / sendmsg: network is unreachable (Syncthing 1.12.1) | closed | multicast LAN discovery beacon |
| [#7324](https://github.com/syncthing/syncthing/issues/7324) | Official builds of v1.13.0 come with the Tech Ui, which is impossible to switch back from | closed | web UI selection |
| [#7333](https://github.com/syncthing/syncthing/issues/7333) | Encrypted folder fails to serve files < 1024 bytes | closed | encrypted folder layer |
| [#7347](https://github.com/syncthing/syncthing/issues/7347) | “TypeError: Cannot set property ‘connected’ of undefined” error when removing devices | closed | web GUI device removal |
| [#7354](https://github.com/syncthing/syncthing/issues/7354) | Error message when external versioning fails is ambiguous | closed | external versioning, no version history in v1 |
| [#7361](https://github.com/syncthing/syncthing/issues/7361) | External versioning command does not save from the Web GUI | closed | external versioning GUI |
| [#7371](https://github.com/syncthing/syncthing/issues/7371) | junctionsAsDirs requires Syncthing restart to trigger | closed | Rechecked: Windows junctions only |
| [#7379](https://github.com/syncthing/syncthing/issues/7379) | "Warning, this path is a subdirectory of an existing folder" does not appear when editing only folder label | closed | GUI validation, no GUI in NodeFileSync |
| [#7393](https://github.com/syncthing/syncthing/issues/7393) | Restore Versions modal extremely laggy and RAM-hungry with many items | open | Versioning and GUI; NodeFileSync has no versions |
| [#7397](https://github.com/syncthing/syncthing/issues/7397) | Settings is blank | closed | GUI only |
| [#7398](https://github.com/syncthing/syncthing/issues/7398) | Android Operation Not Permiited (setting perms on temp file) | closed | Android only |
| [#7399](https://github.com/syncthing/syncthing/issues/7399) | Fix cookie SameSite and Secure policy | open | Web UI cookies, no web UI |
| [#7401](https://github.com/syncthing/syncthing/issues/7401) | Syncthing relay does not run according to command line options | closed | Relays not used |
| [#7411](https://github.com/syncthing/syncthing/issues/7411) | .stversions and Windows User AppData Syncthing folder equals amazingly huge drive waste | closed | Versioning not in NodeFileSync v1 |
| [#7414](https://github.com/syncthing/syncthing/issues/7414) | Can't close dialogs with keyboard Escape after switching tabs | closed | GUI only |
| [#7416](https://github.com/syncthing/syncthing/issues/7416) | GUI does not work with ipv6 | closed | GUI only |
| [#7422](https://github.com/syncthing/syncthing/issues/7422) | NTFS directory junctions are followed | closed | Rechecked: Windows junctions only |
| [#7429](https://github.com/syncthing/syncthing/issues/7429) | "Ignore Patterns" tab disappears after visiting "Folder Defaults" | closed | GUI only |
| [#7434](https://github.com/syncthing/syncthing/issues/7434) | Non-DNS-like computer name fails creation of HTTPS certificate | closed | Syncthing cert generation, no GUI API |
| [#7446](https://github.com/syncthing/syncthing/issues/7446) | The no-console flag seems to have stopped working on Windows | closed | Syncthing Windows launch flag |
| [#7449](https://github.com/syncthing/syncthing/issues/7449) | Can't accept untrusted folder from Web UI | closed | Untrusted devices and web UI |
| [#7451](https://github.com/syncthing/syncthing/issues/7451) | strelaysrv v1.14.0 failing to load | closed | Relays not used |
| [#7455](https://github.com/syncthing/syncthing/issues/7455) | Syncthing v1.15.0-rc.3 crashes instantly on Windows | closed | Syncthing dependency on Windows |
| [#7458](https://github.com/syncthing/syncthing/issues/7458) | Syncthing announces address of interface which is down | closed | Discovery, not in NodeFileSync |
| [#7466](https://github.com/syncthing/syncthing/issues/7466) | Receive-encrypted fails after a while: file with empty block list | closed | Encrypted untrusted devices not in NodeFileSync |
| [#7469](https://github.com/syncthing/syncthing/issues/7469) | .stignore should be ignored in Receive Encrypted folders | closed | Receive-encrypted folder type not in NodeFileSync |
| [#7474](https://github.com/syncthing/syncthing/issues/7474) | Out of sync calculation for remote devices becomes odd in three-device setup with middle one ignoring files | open | Hub-and-spoke, no device-to-device sharing |
| [#7479](https://github.com/syncthing/syncthing/issues/7479) | Syncthing not working on a Raspberry PI behind an nginx reverse proxy | closed | Web GUI behind proxy |
| [#7480](https://github.com/syncthing/syncthing/issues/7480) | Edit Folder Defaults dialogue opening instead of Folder Specific after opening Defaults | closed | GUI only |
| [#7481](https://github.com/syncthing/syncthing/issues/7481) | Versioning help strings are not displayed in the GUI | closed | GUI and versioning |
| [#7486](https://github.com/syncthing/syncthing/issues/7486) | Immediate crash on start (1.15.0-rc.4) | closed | FreeBSD and auto-upgrade |
| [#7488](https://github.com/syncthing/syncthing/issues/7488) | Syncthing publishes external IP with default port | closed | Discovery, no NAT traversal |
| [#7504](https://github.com/syncthing/syncthing/issues/7504) | javascript /rest/system/upgrade Error 500 | closed | Web UI and auto-upgrade |
| [#7506](https://github.com/syncthing/syncthing/issues/7506) | Default path points to a non-existing /tmp/syncthing/ and more newbie issues | closed | Syncthing default path and GUI |
| [#7509](https://github.com/syncthing/syncthing/issues/7509) | Sharing the first folder to an untrusted device on an established connection sends plain-text | closed | Untrusted devices not in NodeFileSync |
| [#7519](https://github.com/syncthing/syncthing/issues/7519) | syncthing/relaysrv:1.14.0 can't start | closed | Relays not used |
| [#7527](https://github.com/syncthing/syncthing/issues/7527) | strelaysrv allows connecting to the node itself | closed | Relays not used |
| [#7532](https://github.com/syncthing/syncthing/issues/7532) | Removing pending folders is flaky | closed | No folder invitations in NodeFileSync |
| [#7533](https://github.com/syncthing/syncthing/issues/7533) | Remote completion on untrusted devices is incorrect | closed | Untrusted devices not in NodeFileSync |
| [#7540](https://github.com/syncthing/syncthing/issues/7540) | Chrome OS | closed | Platform not in scope |
| [#7542](https://github.com/syncthing/syncthing/issues/7542) | "Sysctl permission denied" with the docker compose snippet in docker-README | closed | Syncthing packaging |
| [#7548](https://github.com/syncthing/syncthing/issues/7548) | Upgrading syncthing-relaysrv to 1.15.0 fails in post-installation | closed | Packaging, relays |
| [#7551](https://github.com/syncthing/syncthing/issues/7551) | QUIC: failed to determine receive buffer size: doesn't have a SyscallConn | closed | No QUIC in NodeFileSync |
| [#7555](https://github.com/syncthing/syncthing/issues/7555) | Cannot connect to a Synchthing peer unless I have an active SSH connection to it | closed | Peer-to-peer and discovery, not hub |
| [#7557](https://github.com/syncthing/syncthing/issues/7557) | Encrypted folder(s) on Windows reported as "Unexpected Objects" | closed | Receive-encrypted not in NodeFileSync |
| [#7559](https://github.com/syncthing/syncthing/issues/7559) | Panic: fatal error: missing stackmap | closed | Syncthing GUI wrapper and Go runtime |
| [#7568](https://github.com/syncthing/syncthing/issues/7568) | panic: runtime error: slice bounds out of range [24:3] | closed | STUN, no NAT traversal |
| [#7571](https://github.com/syncthing/syncthing/issues/7571) | List of folders/devices for sharing is missing in GUI (version 1.16.0-rc1) | closed | GUI only |
| [#7577](https://github.com/syncthing/syncthing/issues/7577) | Unwanted connections from syncthing | closed | Telemetry, not in NodeFileSync |
| [#7581](https://github.com/syncthing/syncthing/issues/7581) | IPv6 addresses with localized zone identifiers cause 'invalid URL escape' messages on Windows | open | Server address config on Tailscale, no zone IDs |
| [#7583](https://github.com/syncthing/syncthing/issues/7583) | WebUI: Editing a folder after editing folder defaults broken. | closed | GUI only |
| [#7584](https://github.com/syncthing/syncthing/issues/7584) | Folder label missing from folder path when adding new folders | closed | GUI only |
| [#7587](https://github.com/syncthing/syncthing/issues/7587) | Cannot read property 'split' of undefined when sharing new folders | closed | GUI only |
| [#7589](https://github.com/syncthing/syncthing/issues/7589) | Need accounting is failing | closed | no pending-work counters |
| [#7592](https://github.com/syncthing/syncthing/issues/7592) | Web UI doesn't handle long machine names well | closed | GUI only |
| [#7593](https://github.com/syncthing/syncthing/issues/7593) | ChaCha priority detection logic broken | closed | TLS detail of Syncthing protocol |
| [#7628](https://github.com/syncthing/syncthing/issues/7628) | upgrade with apt fails in post-inst script | closed | Packaging |
| [#7631](https://github.com/syncthing/syncthing/issues/7631) | Untrusted devices not syncing/unexpected items | closed | Untrusted devices not in NodeFileSync |
| [#7632](https://github.com/syncthing/syncthing/issues/7632) | Syncthing update to 1.16 fails on Debian Bullseye | closed | Packaging |
| [#7633](https://github.com/syncthing/syncthing/issues/7633) | debian package postinst failure | closed | Packaging |
| [#7635](https://github.com/syncthing/syncthing/issues/7635) | encrypted sharing doesn't work 1.16 | closed | Encrypted sharing not in NodeFileSync |
| [#7638](https://github.com/syncthing/syncthing/issues/7638) | favicon not working Firefox & derivative browsers | closed | Web UI |
| [#7639](https://github.com/syncthing/syncthing/issues/7639) | Some usage reporting stats missing since June 2020 | closed | Usage reporting, not in NodeFileSync |
| [#7650](https://github.com/syncthing/syncthing/issues/7650) | date selection GUI corrupted | closed | GUI and versioning |
| [#7661](https://github.com/syncthing/syncthing/issues/7661) | uraggregate: Wonky charts | closed | Usage reporting |
| [#7662](https://github.com/syncthing/syncthing/issues/7662) | data.syncthing.net site is super heavy | closed | Website |
| [#7664](https://github.com/syncthing/syncthing/issues/7664) | slice bounds out of range in pfilter | closed | No UDP filter in NodeFileSync |
| [#7665](https://github.com/syncthing/syncthing/issues/7665) | dpkg: error processing package syncthing-relaysrv (--configure) | closed | Relays and packaging |
| [#7668](https://github.com/syncthing/syncthing/issues/7668) | OCI Runtime Failure With Docker Image | closed | Syncthing packaging |
| [#7683](https://github.com/syncthing/syncthing/issues/7683) | remote devices always Disconnected | closed | Syncthing device connectivity and GUI |
| [#7691](https://github.com/syncthing/syncthing/issues/7691) | Not sending symlinks to old client (...) - please upgrade to v0.14.14 or newer | closed | Syncthing protocol version gating |
| [#7693](https://github.com/syncthing/syncthing/issues/7693) | #7691 - Not sending symlinks to old client (...) - please upgrade to v0.14.14 or newer | closed | Duplicate, Syncthing protocol |
| [#7697](https://github.com/syncthing/syncthing/issues/7697) | Problems when syncing between untrusted devices | closed | Untrusted devices not in NodeFileSync |
| [#7698](https://github.com/syncthing/syncthing/issues/7698) | ursrv: unrealistic uptime data, likely due to unset RTC (1970-01-01) | closed | Usage reporting |
| [#7699](https://github.com/syncthing/syncthing/issues/7699) | Sharing receive encrypted folder as receive encrypted with yet another device creates conflicts | closed | Receive-encrypted not in NodeFileSync |
| [#7706](https://github.com/syncthing/syncthing/issues/7706) | Delete Unexpected Items in receive encrypted folder is unable to delete ".stfolder.removed-*" | closed | Receive-encrypted and Syncthing folder marker |
| [#7710](https://github.com/syncthing/syncthing/issues/7710) | repos/protobuf/gogoproto/gogo.proto: File not found.? | closed | Syncthing build tooling |
| [#7715](https://github.com/syncthing/syncthing/issues/7715) | Deleted encrypted files don't show up as locally changed in web UI | closed | Receive-encrypted not in NodeFileSync |
| [#7718](https://github.com/syncthing/syncthing/issues/7718) | Syncthing uses autodiscovered address when a static address is assigned | closed | Discovery, no LAN peer addressing |
| [#7733](https://github.com/syncthing/syncthing/issues/7733) | TypeError: Cannot read property ‘urAccepted’ of undefined | closed | GUI error, not applicable |
| [#7735](https://github.com/syncthing/syncthing/issues/7735) | Syncthing hanging | closed | vague GUI hang, no reproducer |
| [#7736](https://github.com/syncthing/syncthing/issues/7736) | pfilter: panic slice bounds out of range | closed | QUIC transport, not used |
| [#7748](https://github.com/syncthing/syncthing/issues/7748) | Adding new receive-encrypted folder drops connection with an error | closed | encrypted untrusted devices not applicable |
| [#7763](https://github.com/syncthing/syncthing/issues/7763) | Android 11: netlinkrib: permission denied | closed | Android platform, not applicable |
| [#7768](https://github.com/syncthing/syncthing/issues/7768) | The initial "Scanning (%)" gets reset to 0% at every -unrelated- folder action | closed | GUI progress display |
| [#7782](https://github.com/syncthing/syncthing/issues/7782) | Folders status not accurate if/when corresponding remote service is paused | closed | no device pause feature |
| [#7784](https://github.com/syncthing/syncthing/issues/7784) | "fatal error: bad g status" and "fatal error: runtime: mcall called on m->g0 stack" | closed | Go runtime crash, Windows |
| [#7789](https://github.com/syncthing/syncthing/issues/7789) | linux-systemd units: StartLimitIntervalSec declared in wrong section | closed | packaging, systemd units |
| [#7804](https://github.com/syncthing/syncthing/issues/7804) | "public key is not available" error | closed | Syncthing apt packaging |
| [#7808](https://github.com/syncthing/syncthing/issues/7808) | Bug: Receive encrypted on Windows can have illegal file names. | closed | encrypted untrusted devices not applicable |
| [#7809](https://github.com/syncthing/syncthing/issues/7809) | Syncthing attemps IPv4 addresses for quic6:// peers | closed | QUIC and address discovery |
| [#7815](https://github.com/syncthing/syncthing/issues/7815) | syncthing-windows-amd64-v1.18.0.zip download failed | closed | Syncthing release download |
| [#7821](https://github.com/syncthing/syncthing/issues/7821) | allowedNetworks doesn't work with hostnames that have multiple IP addresses | closed | Syncthing network allowlist option |
| [#7823](https://github.com/syncthing/syncthing/issues/7823) | My brain is buggy because of this too much perfect software. | closed | praise, not a bug |
| [#7825](https://github.com/syncthing/syncthing/issues/7825) | Bug: Receive encrypted when the last device that changed the file is not available | closed | encrypted untrusted devices not applicable |
| [#7830](https://github.com/syncthing/syncthing/issues/7830) | maxFolderConcurrency value not respected when more folders are already being scanned | closed | no folder concurrency option |
| [#7834](https://github.com/syncthing/syncthing/issues/7834) | Repetition in strings in new folder id screen | closed | GUI wording |
| [#7837](https://github.com/syncthing/syncthing/issues/7837) | Wrong abbreviation of minute | closed | GUI wording |
| [#7838](https://github.com/syncthing/syncthing/issues/7838) | Repetition of meanings | closed | GUI translation strings |
| [#7839](https://github.com/syncthing/syncthing/issues/7839) | Not exposed string for translation | closed | GUI translation strings |
| [#7844](https://github.com/syncthing/syncthing/issues/7844) | Manually configured addresses causes invalid and unexpected DNS queries | not_planned | discovery and address DNS, not applicable |
| [#7845](https://github.com/syncthing/syncthing/issues/7845) | Strings unavailable for translation | closed | GUI translation strings |
| [#7850](https://github.com/syncthing/syncthing/issues/7850) | junctionsAsDirs requires folder pause and resume to trigger | closed | Rechecked: Windows junctions only |
| [#7853](https://github.com/syncthing/syncthing/issues/7853) | gui: Superfluous quotes | closed | GUI markup |
| [#7858](https://github.com/syncthing/syncthing/issues/7858) | Adding Ignore Patterns to a new folder will pause the folder and ignore its Ignore Patterns | closed | no pause feature |
| [#7861](https://github.com/syncthing/syncthing/issues/7861) | Synchronisation of encrypted folder stuck, high memory usage | closed | encrypted untrusted devices not applicable |
| [#7867](https://github.com/syncthing/syncthing/issues/7867) | SyncTrayzor: Can't disable desktop notifications | closed | GUI tray app |
| [#7868](https://github.com/syncthing/syncthing/issues/7868) | REST API: Incorrect completion status on remote device | closed | Syncthing REST API |
| [#7875](https://github.com/syncthing/syncthing/issues/7875) | Pagination of Out of Sync Items sometimes doesn't work, resulting in all items being displayed at once | closed | GUI |
| [#7883](https://github.com/syncthing/syncthing/issues/7883) | stcrashreceiver uses too much memory | not_planned | Syncthing crash reporter |
| [#7900](https://github.com/syncthing/syncthing/issues/7900) | golang 1.17  run panic | closed | Go watcher library, macOS |
| [#7901](https://github.com/syncthing/syncthing/issues/7901) | QR Code functionality not working for ID | closed | GUI |
| [#7904](https://github.com/syncthing/syncthing/issues/7904) | Custom relay - Excessive DNS lookups | closed | relays not applicable |
| [#7918](https://github.com/syncthing/syncthing/issues/7918) | fsync errors when used on directories in Windows (due to being unsupported) | closed | Rechecked: Windows directory fsync; AtomicFiles never syncs directories |
| [#7934](https://github.com/syncthing/syncthing/issues/7934) | v1.18.2 broken on OpenBSD/Illumos/Solaris, linked against nonexistent DSO - "Cannot find /lib64/ld-linux-x86-64.so.2" | closed | platform binary packaging |
| [#7941](https://github.com/syncthing/syncthing/issues/7941) | [Low Prio][Docu Bug] Systemd Autostart: No file copying required? | closed | documentation, systemd |
| [#7946](https://github.com/syncthing/syncthing/issues/7946) | unexpected items on receive only untrusted node | closed | encrypted untrusted devices not applicable |
| [#7948](https://github.com/syncthing/syncthing/issues/7948) | go-stun not work for many kind of stun server, why synching insist to use it? how can i setup my stun server? | closed | STUN not applicable |
| [#7949](https://github.com/syncthing/syncthing/issues/7949) | Possible virus report | closed | release binary, not a code bug |
| [#7952](https://github.com/syncthing/syncthing/issues/7952) | Syncing does not start | closed | no details, not reproducible |
| [#7955](https://github.com/syncthing/syncthing/issues/7955) | when i set username and password , it crashed | closed | GUI auth |
| [#7957](https://github.com/syncthing/syncthing/issues/7957) | Consistently check config only once | closed | Syncthing config wrapper, no equivalent |
| [#7958](https://github.com/syncthing/syncthing/issues/7958) | Unable to sync config files between PulseEffects installs on two different machines via Syncthing | closed | Syncthing-GTK user report, unclear cause |
| [#7960](https://github.com/syncthing/syncthing/issues/7960) | syncthing crazy request DNS | closed | relays and discovery not applicable |
| [#7965](https://github.com/syncthing/syncthing/issues/7965) | Trash Can File Versioning always throws errors on restore (even when succeeded) | closed | no versioning in v1 |
| [#7975](https://github.com/syncthing/syncthing/issues/7975) | Copy: Warning message inaccurate: Web interface: "Remove folder" | closed | GUI wording |
| [#7983](https://github.com/syncthing/syncthing/issues/7983) | [linux server] The web page cannot be opened after syncthing is started | closed | GUI |
| [#7986](https://github.com/syncthing/syncthing/issues/7986) | Expired certificate warning during update | closed | Syncthing apt repository |
| [#7987](https://github.com/syncthing/syncthing/issues/7987) | Directories with a path length of 203 not handled on receive-encrypted | closed | encrypted untrusted devices not applicable |
| [#7988](https://github.com/syncthing/syncthing/issues/7988) | Unexpected cleanup behavior for Simple File Versioning | closed | no versioning in v1 |
| [#7991](https://github.com/syncthing/syncthing/issues/7991) | Encryption trailer not updated on shortcut | closed | encrypted untrusted devices not applicable |
| [#7994](https://github.com/syncthing/syncthing/issues/7994) | Index "out of sync with reality" on receive-encrypted folder | closed | encrypted untrusted devices not applicable |
| [#7997](https://github.com/syncthing/syncthing/issues/7997) | HTTPS doesn't seem to work | closed | GUI, Synology |
| [#7998](https://github.com/syncthing/syncthing/issues/7998) | Browser doesn't open when auto upgrading on startup | closed | GUI and auto-upgrade |
| [#7999](https://github.com/syncthing/syncthing/issues/7999) | panic at  go1.17.1(apple mac os Big Sur 11.5.2) | closed | Go runtime, macOS |
| [#8000](https://github.com/syncthing/syncthing/issues/8000) | stdiscosrv + strelaysrv systemd services not restarting on upgrade | closed | packaging, discovery and relays |
| [#8008](https://github.com/syncthing/syncthing/issues/8008) | Docker build fails for v1.18.3 | closed | Syncthing Docker build |
| [#8009](https://github.com/syncthing/syncthing/issues/8009) | WEB UI error | closed | GUI |
| [#8018](https://github.com/syncthing/syncthing/issues/8018) | Out of Sync Items list unexpectedly empty | closed | GUI |
| [#8032](https://github.com/syncthing/syncthing/issues/8032) | Syncthing fails to load javascript when using reverse proxy behind a uri path | closed | GUI |
| [#8041](https://github.com/syncthing/syncthing/issues/8041) | Remote encrypted share isn't synced for the first time | closed | encrypted untrusted devices not applicable |
| [#8045](https://github.com/syncthing/syncthing/issues/8045) | Missing healthcheck in official Docker image? | closed | Docker packaging |
| [#8046](https://github.com/syncthing/syncthing/issues/8046) | -no-console option does not work when Windows Terminal is set as Default Terminal application | closed | Windows console launch, GUI tool |
| [#8048](https://github.com/syncthing/syncthing/issues/8048) | syncthing uses too much memory on windows | closed | vague memory report, Syncthing-specific |
| [#8051](https://github.com/syncthing/syncthing/issues/8051) | Syncthing silently rejects STGUIAPIKEY if it contains a newline | closed | Syncthing GUI API key |
| [#8059](https://github.com/syncthing/syncthing/issues/8059) | `syncthing cli config options uraccepted set -1` fails | closed | Syncthing CLI |
| [#8067](https://github.com/syncthing/syncthing/issues/8067) | New shared folder labels are displayed as empty in the Korean Web GUI | closed | GUI translation |
| [#8071](https://github.com/syncthing/syncthing/issues/8071) | Integration tests are broken | open | Syncthing test harness and config wrapper, no NodeFileSync equivalent |
| [#8083](https://github.com/syncthing/syncthing/issues/8083) | Device ID should be read-only and "nearby devices" should be hidden when adding a new pending device | closed | GUI and nearby-device UI |
| [#8084](https://github.com/syncthing/syncthing/issues/8084) | Scope ID should be filtered out of IPv6 addresses when using Remote GUI | closed | Remote GUI URL rendering, no GUI |
| [#8089](https://github.com/syncthing/syncthing/issues/8089) | Syncthing Version issue | closed | Custom build version string regex, packaging |
| [#8094](https://github.com/syncthing/syncthing/issues/8094) | relaysrv: out-of-date releases? | closed | Relay server release process |
| [#8103](https://github.com/syncthing/syncthing/issues/8103) | API: /rest/system/connections has misleading "total" entries | closed | Syncthing REST API |
| [#8115](https://github.com/syncthing/syncthing/issues/8115) | "TypeError: $scope.saveConfig.then is not a function" when trying to unignore folders/devices | closed | Syncthing GUI JavaScript |
| [#8116](https://github.com/syncthing/syncthing/issues/8116) | gui: Save settings broken since #7530 | closed | Syncthing GUI |
| [#8129](https://github.com/syncthing/syncthing/issues/8129) | error #1215 can not add foreign key constraint | closed | MySQL user error |
| [#8142](https://github.com/syncthing/syncthing/issues/8142) | Syncthing on samba and hidden DOS bit issue | closed | Samba DOS attribute, platform-specific |
| [#8143](https://github.com/syncthing/syncthing/issues/8143) | Behavior of discovery server doesn't match documentation | closed | Discovery server, not in NodeFileSync |
| [#8145](https://github.com/syncthing/syncthing/issues/8145) | Folder ID not editable in add folder dialog | closed | GUI dialog |
| [#8152](https://github.com/syncthing/syncthing/issues/8152) | "ReferenceError: currentFolder is not defined" errors in the GUI | closed | GUI JavaScript |
| [#8164](https://github.com/syncthing/syncthing/issues/8164) | crash at 'reset database' in splash screen of new 1.19.0 and android 6.0.1 | closed | Android splash screen |
| [#8169](https://github.com/syncthing/syncthing/issues/8169) | Beorg can't create calendar to sync | closed | Third-party calendar app, empty report |
| [#8179](https://github.com/syncthing/syncthing/issues/8179) | CSRF token conflict because deviceID is generated from certificate | closed | Syncthing GUI CSRF |
| [#8193](https://github.com/syncthing/syncthing/issues/8193) | Increase the number of scrypt rounds | open | Syncthing folder-encryption KDF, not used here |
| [#8195](https://github.com/syncthing/syncthing/issues/8195) | https://apt.syncthing.net/ incorrect | closed | Syncthing apt packaging |
| [#8196](https://github.com/syncthing/syncthing/issues/8196) | "Revert Local Changes" doesn't resolve "unexpected items" status in GUI for receive encrypted | open | Receive-encrypted folder type, not in NodeFileSync |
| [#8209](https://github.com/syncthing/syncthing/issues/8209) | v1.5.0 not working on OS X 10.11.6 (15G22010) | closed | Old macOS, auto-update, packaging |
| [#8219](https://github.com/syncthing/syncthing/issues/8219) | REST API: db/completion no output when one folder is paused | closed | Syncthing REST API |
| [#8221](https://github.com/syncthing/syncthing/issues/8221) | Can't upgrade to 1.19.1 on Android 6.0.1 | closed | Android |
| [#8225](https://github.com/syncthing/syncthing/issues/8225) | Does not work with other drives (i.e. Drive D:) other then drive C: | closed | the agent runs as the user and reads the folders that user can read |
| [#8230](https://github.com/syncthing/syncthing/issues/8230) | Fedora 34 syncthing broken after v1.16.1 | closed | Syncthing binary startup on Fedora |
| [#8232](https://github.com/syncthing/syncthing/issues/8232) | Missing include file endlessly spams log | closed | Syncthing .stignore #include directive, not supported |
| [#8237](https://github.com/syncthing/syncthing/issues/8237) | API Request fails with CSRF Error when using an invalid token | open | Syncthing GUI API CSRF |
| [#8239](https://github.com/syncthing/syncthing/issues/8239) | Last Scan in WebUI displayed in UTC | closed | Web UI display |
| [#8243](https://github.com/syncthing/syncthing/issues/8243) | Suspecting a memory leak related to QUIC connections | closed | QUIC transport, not used |
| [#8246](https://github.com/syncthing/syncthing/issues/8246) | syncthing synology package does not start after update | closed | Synology packaging |
| [#8248](https://github.com/syncthing/syncthing/issues/8248) | Autostart - console is displayed although -no-console | closed | Windows console flag, no GUI and runs as service |
| [#8255](https://github.com/syncthing/syncthing/issues/8255) | Minimize the need to restart API server when changing GUI settings, refuse requests while restart is ongoing. | closed | Syncthing GUI API restart |
| [#8256](https://github.com/syncthing/syncthing/issues/8256) | Outdated thrift dependency through quic-go | closed | Syncthing QUIC dependency |
| [#8258](https://github.com/syncthing/syncthing/issues/8258) | The latest version does not support go1.18 compilation!! | closed | Syncthing build toolchain |
| [#8261](https://github.com/syncthing/syncthing/issues/8261) | TypeError: Cannot read properties of null (reading 'status') in the GUI after killing Syncthing | closed | GUI JavaScript |
| [#8262](https://github.com/syncthing/syncthing/issues/8262) | Use the latest source code compiled with go.mod in go1.18 error!! | closed | Syncthing build toolchain |
| [#8266](https://github.com/syncthing/syncthing/issues/8266) | All devices shown as not having accepted shared folders | closed | GUI indicator |
| [#8271](https://github.com/syncthing/syncthing/issues/8271) | [copyRangeMethod] invalid cross-device link | closed | Rechecked: Cross-filesystem rename cannot be reproduced in a unit test |
| [#8274](https://github.com/syncthing/syncthing/issues/8274) | Usage report transport type is wrong for QUIC | closed | Syncthing usage report, QUIC |
| [#8277](https://github.com/syncthing/syncthing/issues/8277) | Mutual encrypted sharing doesn't work (both sides with password) | closed | Receive-encrypted folder type |
| [#8278](https://github.com/syncthing/syncthing/issues/8278) | "Receive Encrypted" folder incorrectly reports "unexpected items" after "reverting local additions" | closed | Receive-encrypted folder type |
| [#8284](https://github.com/syncthing/syncthing/issues/8284) | Local discovery seems to be broken for me | closed | Local discovery, not in NodeFileSync |
| [#8285](https://github.com/syncthing/syncthing/issues/8285) | bcrypt2 | closed | Empty report, bad request |
| [#8294](https://github.com/syncthing/syncthing/issues/8294) | v1.20.0-rc.1: `panic: interface conversion: interface {} is map[string]string, not map[string]interface {}` | closed | Syncthing config type panic, Go-specific |
| [#8297](https://github.com/syncthing/syncthing/issues/8297) | GUI Password field autofills with encrypted password | closed | GUI password field |
| [#8300](https://github.com/syncthing/syncthing/issues/8300) | Healthcheck has hardcoded port 8384 and fails if you change the STGUIADDRESS to another port | closed | Syncthing Docker healthcheck, no GUI port |
| [#8306](https://github.com/syncthing/syncthing/issues/8306) | cmd/stdiscosrv: no certificates: empty certificate header | closed | Discovery server |
| [#8314](https://github.com/syncthing/syncthing/issues/8314) | https://relays.syncthing.net/endpoint contains non-valid URLs with spaces | closed | Relay list, no relays |
| [#8318](https://github.com/syncthing/syncthing/issues/8318) | Build errors with v1.20.0 | closed | Syncthing build dependencies |
| [#8319](https://github.com/syncthing/syncthing/issues/8319) | MacOS 10.12 incompatibility | closed | Old macOS, Syncthing auto-update |
| [#8322](https://github.com/syncthing/syncthing/issues/8322) | Windows Symlink and Disk load point support | closed | Feature request for mount-point sync, closed not planned |
| [#8325](https://github.com/syncthing/syncthing/issues/8325) | "accept: function not implemented" after upgrading to syncthing v1.20.1 | closed | Synology platform syscall, Syncthing listeners |
| [#8328](https://github.com/syncthing/syncthing/issues/8328) | TestCSRFRequired in lib/api should not overwrite ~/.config/syncthing/csrftokens.txt | closed | Syncthing test suite and CSRF |
| [#8331](https://github.com/syncthing/syncthing/issues/8331) | During scanning, there is incorrect 0% suffix being shown on label | open | GUI label |
| [#8340](https://github.com/syncthing/syncthing/issues/8340) | '(Unknown device)' | closed | Syncthing GUI device label |
| [#8341](https://github.com/syncthing/syncthing/issues/8341) | STUN should periodically perform re-discovery | open | STUN NAT traversal, not in NodeFileSync |
| [#8342](https://github.com/syncthing/syncthing/issues/8342) | bug check | closed | Empty template report |
| [#8343](https://github.com/syncthing/syncthing/issues/8343) | Check for bugs | closed | Empty template report |
| [#8347](https://github.com/syncthing/syncthing/issues/8347) | Copyright holders, licence, and year for both the png and svg variants of the Syncthing icon | closed | Icon licensing |
| [#8350](https://github.com/syncthing/syncthing/issues/8350) | Syncthing keeps performing version cleanup even when using External Versioning | open | Versioning, NodeFileSync has no history in v1 |
| [#8354](https://github.com/syncthing/syncthing/issues/8354) | GUI continually restarts with "Syncthing seems to be down" error if there are no new events | closed | Syncthing GUI |
| [#8355](https://github.com/syncthing/syncthing/issues/8355) | Upgrading from v1.19.2 to v1.20.x now requires chmod for syncing files | closed | Rechecked: chmod EPERM cannot be forced in a unit test |
| [#8358](https://github.com/syncthing/syncthing/issues/8358) | Folder Rescan upon start up despite setting: no folder watching and long rescan schedule | closed | the first sync at start is by design, it picks up changes made while the agent was off |
| [#8360](https://github.com/syncthing/syncthing/issues/8360) | relays endpoint isn't available | closed | Relay endpoint |
| [#8366](https://github.com/syncthing/syncthing/issues/8366) | Syncthing caused blue screen | closed | Android device, blue screen report |
| [#8369](https://github.com/syncthing/syncthing/issues/8369) | Shared device names are missing from "Edit Folder -> Sharing" | closed | GUI sharing dialog |
| [#8376](https://github.com/syncthing/syncthing/issues/8376) | Chrome Autofill Breaks Authentication | closed | Browser autofill, GUI |
| [#8379](https://github.com/syncthing/syncthing/issues/8379) | Out of sync problem | closed | Vague report, no detail |
| [#8380](https://github.com/syncthing/syncthing/issues/8380) | Binding output to a specific address still (or again) doesn't work | closed | Syncthing outbound bind address, no relay or discovery |
| [#8390](https://github.com/syncthing/syncthing/issues/8390) | Shared folder names do not appear | closed | GUI folder list |
| [#8399](https://github.com/syncthing/syncthing/issues/8399) | Copy ownership feature not working with directories and files in it | closed | Syncthing copyOwnershipFromParent option, not built |
| [#8400](https://github.com/syncthing/syncthing/issues/8400) | Folder names invisible in edit device window | closed | GUI dialog |
| [#8403](https://github.com/syncthing/syncthing/issues/8403) | files synchronized from other devices have turned into hidden files.... | closed | SMB hidden attribute, platform-specific |
| [#8410](https://github.com/syncthing/syncthing/issues/8410) | Tray: Open Folder: Unable to select folder when shown on left side of tray | closed | Windows tray UI |
| [#8411](https://github.com/syncthing/syncthing/issues/8411) | Synchronized Symbolic Links do not Update Time Information | open | links carry no modification time in v1 (design) |
| [#8425](https://github.com/syncthing/syncthing/issues/8425) | https://discovery-v6.syncthing.net/v2/ has a self-signed (untrusted) SSL cert | closed | Global discovery server |
| [#8429](https://github.com/syncthing/syncthing/issues/8429) | Syncthing Android shows that the device is updated while it is still syncing | closed | Android GUI |
| [#8437](https://github.com/syncthing/syncthing/issues/8437) | Ram usage sudden spike (from ~200MB to 1000+) | closed | Rechecked: Manifest is built whole in memory by design |
| [#8443](https://github.com/syncthing/syncthing/issues/8443) | unrelated ipv6 slaac privacy addresses are announced to the discovery service | closed | global discovery IPv6 addresses; no discovery |
| [#8450](https://github.com/syncthing/syncthing/issues/8450) | High CPU load if permission denied for .stignore | closed | excludes are kept in the folder list, there is no ignore file to read |
| [#8455](https://github.com/syncthing/syncthing/issues/8455) | Harmonize address listing logic between TCP and QUIC | closed | TCP and QUIC listener address logic; no QUIC or NAT traversal |
| [#8479](https://github.com/syncthing/syncthing/issues/8479) | Panic in failure reporting | closed | Go deadlock detector panic; no equivalent in NodeFileSync |
| [#8481](https://github.com/syncthing/syncthing/issues/8481) | NAT-PMP handling needs some love | open | NAT-PMP port mapping; NodeFileSync has no UPnP |
| [#8482](https://github.com/syncthing/syncthing/issues/8482) | Discovery server keeps duplicate entries | closed | global discovery duplicate addresses; no discovery |
| [#8495](https://github.com/syncthing/syncthing/issues/8495) | Admin panel 8384 port service without limit headers size | closed | scanner report of web port; not a real bug |
| [#8499](https://github.com/syncthing/syncthing/issues/8499) | panic with "WARNING: Error starting the main Syncthing process: exec: "syncthing.exe": cannot run executable found relative to current directory" when starting v1.21.0-rc.1 in command line in Windows | closed | Go launcher binary lookup on Windows; no launcher |
| [#8501](https://github.com/syncthing/syncthing/issues/8501) | Syncthing is spamming the browser console | closed | browser console logging; no web UI |
| [#8503](https://github.com/syncthing/syncthing/issues/8503) | "syncthing cli config devices add" reflect error when using --addresses flag | closed | Rechecked: admin commands have no list-valued flags |
| [#8504](https://github.com/syncthing/syncthing/issues/8504) | image sync error in SAMSUNG Galaxy devices One UI 5 beta(Android 13) | closed | Android gallery sync; no Android client |
| [#8505](https://github.com/syncthing/syncthing/issues/8505) | Typo in Russian translation | closed | translation typo; no i18n |
| [#8514](https://github.com/syncthing/syncthing/issues/8514) | Listen (BEP/tcp): listen tcp 192.168.1.2:22000: bind: cannot assign requested address | closed | peer listener bind address; NodeFileSync has no peer listener |
| [#8517](https://github.com/syncthing/syncthing/issues/8517) | stdiscosrv does not work with letsencrypt certs/intermediate certificates in chain | closed | stdiscosrv TLS replication; not in NodeFileSync |
| [#8519](https://github.com/syncthing/syncthing/issues/8519) | missing call to MediaScannerConnection on Android | closed | Android media scanner; no Android |
| [#8525](https://github.com/syncthing/syncthing/issues/8525) | No way to set --fswatcher-enabled to false via cli; flag doesn't accept value | closed | no on/off flag for the watcher exists |
| [#8529](https://github.com/syncthing/syncthing/issues/8529) | WebGUI is displayed incorrectly on "tablet sized" screens | closed | web GUI layout on tablets; no web UI |
| [#8534](https://github.com/syncthing/syncthing/issues/8534) | Legacy ARM support on releases 1.20+ | closed | legacy ARM build support; packaging |
| [#8541](https://github.com/syncthing/syncthing/issues/8541) | introduction of generics breaks builds with Go < 1.18 | closed | Go generics build compatibility; NodeFileSync is Java 25 |
| [#8550](https://github.com/syncthing/syncthing/issues/8550) | InRelease sig verification fails on Debian 11, halting 'apt update' | closed | apt repository signing; packaging |
| [#8562](https://github.com/syncthing/syncthing/issues/8562) | upload rate not work | closed | bandwidth limit; not in NodeFileSync plan |
| [#8564](https://github.com/syncthing/syncthing/issues/8564) | TestXattr fails as unsupported on linux tmpfs | closed | extended attributes; not in NodeFileSync scope |
| [#8567](https://github.com/syncthing/syncthing/issues/8567) | Docker RC - Fails to start at entrypoint 'PCAP: parameter not set' | closed | Syncthing image entrypoint; NodeFileSync container differs |
| [#8569](https://github.com/syncthing/syncthing/issues/8569) | Periodic connection losses to webui because docker image doesn't support upgrade | closed | web UI connection indicator; no web UI |
| [#8589](https://github.com/syncthing/syncthing/issues/8589) | gui: "TypeError: Cannot read properties of undefined (reading 'label')" when trying to accept multiple shared folders using the Web GUI | closed | web GUI multi-select share dialog; no web UI |
| [#8592](https://github.com/syncthing/syncthing/issues/8592) | Newly added "connection type" icon and text in device info is slightly misaligned | closed | GUI icon alignment |
| [#8594](https://github.com/syncthing/syncthing/issues/8594) | Extended attributes are only synced one way | closed | extended attributes sync; not in NodeFileSync scope |
| [#8605](https://github.com/syncthing/syncthing/issues/8605) | Do not slow down syncing when using "newest first" | closed | no newest-first ordering of transfers |
| [#8608](https://github.com/syncthing/syncthing/issues/8608) | syncting sync ownership simply don't work (for newly added foledrs) | closed | file ownership sync; out of scope |
| [#8611](https://github.com/syncthing/syncthing/issues/8611) | Behaviour when enabling sync-ownership or sync-extended-attributes on existing folders | open | ownership sync; out of scope |
| [#8617](https://github.com/syncthing/syncthing/issues/8617) | $FOLDER_PASSWORD is not read; consider adding a password prompt for folder decryption | closed | untrusted encrypted device password; not in NodeFileSync |
| [#8629](https://github.com/syncthing/syncthing/issues/8629) | Shared folder won’t discover files/folders | closed | report too vague to map to a NodeFileSync behaviour |
| [#8630](https://github.com/syncthing/syncthing/issues/8630) | Enabling rate limit drastically reduces network performance | closed | bandwidth limit; not in NodeFileSync plan |
| [#8637](https://github.com/syncthing/syncthing/issues/8637) | The software cannot be automatically updated on the linux operating system, and a message is displayed indicating that the file system is read-only | closed | Linux self-update; no auto-updater |
| [#8641](https://github.com/syncthing/syncthing/issues/8641) | Can not update | closed | Windows self-update; no auto-updater |
| [#8642](https://github.com/syncthing/syncthing/issues/8642) | Android List of Devices | closed | Android device list GUI |
| [#8646](https://github.com/syncthing/syncthing/issues/8646) | Perhaps the list of devices contains empty elements | closed | Android device list; no Android |
| [#8657](https://github.com/syncthing/syncthing/issues/8657) | Xattrs not properly applied to directories, causes rescan/resync loop | closed | directory xattrs; out of scope |
| [#8659](https://github.com/syncthing/syncthing/issues/8659) | Syncthing rescans whole folders when individual files change. | closed | a sync always scans the whole folder; scan speed is the rehash-every-scan bug |
| [#8661](https://github.com/syncthing/syncthing/issues/8661) | webgui complains about not set password in ldap mode | closed | web GUI LDAP auth; no web UI |
| [#8664](https://github.com/syncthing/syncthing/issues/8664) | Windows startup --no-console | closed | Windows console startup flag; no launcher |
| [#8665](https://github.com/syncthing/syncthing/issues/8665) | Can't connect to global discovery server: Client.Timeout exceeded while awaiting headers | closed | global discovery timeout; no discovery |
| [#8667](https://github.com/syncthing/syncthing/issues/8667) | Fails to sync file with changes to data + xattrs | closed | macOS extended attributes; out of scope |
| [#8674](https://github.com/syncthing/syncthing/issues/8674) | Stale File Handle Error on Raspberry Pi OS | closed | platform stale file handle on Raspberry Pi; not reproducible from report |
| [#8675](https://github.com/syncthing/syncthing/issues/8675) | loong64 version error, can not run | closed | loong64 build target; packaging |
| [#8676](https://github.com/syncthing/syncthing/issues/8676) | With Windows Terminal syncthing is not hiding itself | closed | Windows Terminal console hiding; no launcher |
| [#8684](https://github.com/syncthing/syncthing/issues/8684) | Revert Local Changes does nothing when file is not local | closed | revert-local-change action; not in NodeFileSync plan |
| [#8686](https://github.com/syncthing/syncthing/issues/8686) | Properly indicate whether a connection is "LAN" or not in the GUI | closed | LAN versus WAN connection type; no discovery or NAT |
| [#8689](https://github.com/syncthing/syncthing/issues/8689) | x509: OSStatus -26276 | closed | macOS x509 keychain error; NodeFileSync TLS is Java |
| [#8705](https://github.com/syncthing/syncthing/issues/8705) | docker hub has old image tagged as 1.22.2 | closed | Docker Hub image tag; packaging |
| [#8738](https://github.com/syncthing/syncthing/issues/8738) | Unknown Device after suspend | closed | web GUI device identity display; no GUI |
| [#8749](https://github.com/syncthing/syncthing/issues/8749) | Relay listener does not restart sometimes | closed | relay listener; NodeFileSync has no relays |
| [#8750](https://github.com/syncthing/syncthing/issues/8750) | -no-console does not work on win 11 | closed | Windows console flag; no launcher |
| [#8751](https://github.com/syncthing/syncthing/issues/8751) | Connection Type shows TCP WAN for private IPv4 address | closed | LAN connection type; no discovery or NAT |
| [#8765](https://github.com/syncthing/syncthing/issues/8765) | Screensaver does not work when SyncThing is on | closed | screensaver inhibit; desktop feature |
| [#8775](https://github.com/syncthing/syncthing/issues/8775) | weird syncthing behavior | closed | multi-device discovery setup; not applicable |
| [#8778](https://github.com/syncthing/syncthing/issues/8778) | Tests fail on Windows with Go 1.20 | closed | Rechecked: No Windows root parsing code; Java NIO handles it |
| [#8779](https://github.com/syncthing/syncthing/issues/8779) | Test cleanup fails all model tests on Windows on Go 1.20 | closed | Rechecked: Windows file locking on temp dir cleanup |
| [#8784](https://github.com/syncthing/syncthing/issues/8784) | [Bug] Fails to detect $HOME despite POSIX-compliant username 'first.last' | closed | HOME detection by username; NodeFileSync uses Java home |
| [#8793](https://github.com/syncthing/syncthing/issues/8793) | Syncthing v1.23.2-rc.1 crashes instantly on FreeBSD 10.4-RELEASE-p13 (amd64) | closed | FreeBSD binary; NodeFileSync is Java |
| [#8794](https://github.com/syncthing/syncthing/issues/8794) | old quic-go fails to build with go 1.20 | closed | Go build on OpenBSD; NodeFileSync is Java |
| [#8797](https://github.com/syncthing/syncthing/issues/8797) | GUI refers to `/assets/css/customicons.css` which doesn't exist | closed | web GUI assets; no web UI |
| [#8835](https://github.com/syncthing/syncthing/issues/8835) | gui: restore versions dialog fails to handle a significant amount of files | open | versions dialog in web GUI; no versioning |
| [#8851](https://github.com/syncthing/syncthing/issues/8851) | "Running global migration to fix encryption file sizes" on every start | closed | Rechecked: no schema migrations exist |
| [#8855](https://github.com/syncthing/syncthing/issues/8855) | Key is stored in legacy trusted.gpg keyring | closed | apt repository key packaging |
| [#8858](https://github.com/syncthing/syncthing/issues/8858) | Shared Folder switches to "receive encrypted" on its own, making sync impossible | closed | untrusted encrypted device mode; not in NodeFileSync |
| [#8882](https://github.com/syncthing/syncthing/issues/8882) | Nil deref in connection lan check | closed | Go supervisor panic; NodeFileSync is Java |
| [#8886](https://github.com/syncthing/syncthing/issues/8886) | cannot patch folder device list | closed | Syncthing REST config API; NodeFileSync has no such API |
| [#8892](https://github.com/syncthing/syncthing/issues/8892) | PullerMaxQueueLength implementation question | closed | Question about another product's internals, not a bug |
| [#8893](https://github.com/syncthing/syncthing/issues/8893) | Panic detected, writing to "SR1: user-defined signal 1SIGU" | closed | Panic from storage/memory fault per report, not reproducible |
| [#8899](https://github.com/syncthing/syncthing/issues/8899) | Omitting %s from LDAP bind DN sends corrupted bind DN string to LDAP server | closed | LDAP auth; NodeFileSync has no LDAP |
| [#8902](https://github.com/syncthing/syncthing/issues/8902) | API /rest/events with "events" filter returns nothing and times out | closed | Syncthing REST events API; not in NodeFileSync |
| [#8911](https://github.com/syncthing/syncthing/issues/8911) | Sync speed at 0B/s | closed | there is no per-device speed display |
| [#8914](https://github.com/syncthing/syncthing/issues/8914) | Always syncing 95% for encrypted devices and removed files | open | Encrypted untrusted devices not applicable |
| [#8917](https://github.com/syncthing/syncthing/issues/8917) | potential leak in utils.go | closed | Speculative report on Syncthing util code, not a confirmed bug |
| [#8920](https://github.com/syncthing/syncthing/issues/8920) | Untrusted device should be disallowed from being an introducer | closed | Introducer and untrusted flag; no equivalent |
| [#8929](https://github.com/syncthing/syncthing/issues/8929) | GPG signatures missing from 1.23.5 | closed | Syncthing release packaging |
| [#8932](https://github.com/syncthing/syncthing/issues/8932) | Suddenly my Windows PC cannot see my Android device | closed | Device discovery and Android; not applicable |
| [#8934](https://github.com/syncthing/syncthing/issues/8934) | apt.syncthing.net inaccessible via current Internet Protocol a.k.a. IPv6 | closed | Syncthing apt repository hosting |
| [#8946](https://github.com/syncthing/syncthing/issues/8946) | Syncthing automatically shut down after Debian 12 update | closed | QUIC and relay listeners; not in NodeFileSync |
| [#8947](https://github.com/syncthing/syncthing/issues/8947) | System stalls when copying large files (8GB+) to my samba share | closed | OS SMB mount stall; no NodeFileSync equivalent |
| [#8958](https://github.com/syncthing/syncthing/issues/8958) | Extended attribute filter editor should be enabled when "send extended attributes" is checked | closed | GUI and xattrs; not built |
| [#8960](https://github.com/syncthing/syncthing/issues/8960) | relaysrv and discosrv docker images haven't been updated for more than year | closed | Syncthing relay and discovery images |
| [#8961](https://github.com/syncthing/syncthing/issues/8961) | One cause of Error modal displaying when events?since=lastID appears to timeout | closed | Syncthing GUI and events API |
| [#8965](https://github.com/syncthing/syncthing/issues/8965) | v1.23.6 introduces untrusted sharing regression | closed | Untrusted and encrypted sharing; not applicable |
| [#8967](https://github.com/syncthing/syncthing/issues/8967) | Shared With list ends with comma on 1 device | closed | Syncthing GUI text |
| [#8974](https://github.com/syncthing/syncthing/issues/8974) | Client syncs unencrypted | closed | Untrusted encrypted devices not applicable |
| [#9001](https://github.com/syncthing/syncthing/issues/9001) | relaysrv crash after some weeks of operation | closed | Syncthing relay server |
| [#9014](https://github.com/syncthing/syncthing/issues/9014) | Can't add device. | closed | Android app UI |
| [#9019](https://github.com/syncthing/syncthing/issues/9019) | Web GUI loses config changes when doing multiple modifications | closed | Web GUI config saving |
| [#9032](https://github.com/syncthing/syncthing/issues/9032) | docker: Missing image for arm v7 platform on tag 1.23.6 | closed | Syncthing Docker image publishing |
| [#9041](https://github.com/syncthing/syncthing/issues/9041) | cli subcommand does not use STHOMEDIR env var | closed | Syncthing CLI environment variable |
| [#9043](https://github.com/syncthing/syncthing/issues/9043) | IP addresses from interfaces that are down, should be ignored | closed | Syncthing address discovery |
| [#9058](https://github.com/syncthing/syncthing/issues/9058) | "syncthing cli config devices add" silently ignores --addresses parameter | closed | Syncthing CLI config command |
| [#9061](https://github.com/syncthing/syncthing/issues/9061) | QUIC on Windows is less than optimally stable | closed | QUIC transport; not in NodeFileSync |
| [#9072](https://github.com/syncthing/syncthing/issues/9072) | Omitting %s from LDAP search filter results in corrupt search filter | closed | LDAP search; NodeFileSync has no LDAP |
| [#9074](https://github.com/syncthing/syncthing/issues/9074) | Can't build in ubuntu 22.04 | closed | Build toolchain issue in Syncthing |
| [#9084](https://github.com/syncthing/syncthing/issues/9084) | v1.24.0 Bug - Windows 7 x86-32 | closed | Syncthing binary on old Windows |
| [#9086](https://github.com/syncthing/syncthing/issues/9086) | GUI/API listener doesn't listen to both IPv4 and IPv6 loopback addresses | open | Syncthing GUI listener |
| [#9090](https://github.com/syncthing/syncthing/issues/9090) | "Failed to load ignore patterns." is written to Default Ignore Patterns and saved in the config | closed | Syncthing GUI config |
| [#9092](https://github.com/syncthing/syncthing/issues/9092) | Scrollbar too small/thin to select | closed | Browser UI |
| [#9102](https://github.com/syncthing/syncthing/issues/9102) | Data race in connection management | closed | Rechecked: No start-up connection state on server calls |
| [#9106](https://github.com/syncthing/syncthing/issues/9106) | Posting config with invalid versioner type causes panic | closed | Versioning; NodeFileSync has no version history |
| [#9112](https://github.com/syncthing/syncthing/issues/9112) | panic: counter cannot decrease in value | closed | Syncthing metrics counter internals |
| [#9120](https://github.com/syncthing/syncthing/issues/9120) | Deduplicated files on Windows aren't treated as regular files any more (Go 1.21) | closed | Rechecked: Windows dedup files not applicable on Linux |
| [#9123](https://github.com/syncthing/syncthing/issues/9123) | Hashed passwords via API are hashed again | closed | Syncthing GUI password API |
| [#9133](https://github.com/syncthing/syncthing/issues/9133) | Syncthing Docker container fails to start if underlying filesystem doesn't support `chown` | closed | Syncthing docker entrypoint chown; NodeFileSync does not chown |
| [#9134](https://github.com/syncthing/syncthing/issues/9134) | Admin interface listens on port 8080 | closed | Syncthing admin GUI |
| [#9138](https://github.com/syncthing/syncthing/issues/9138) | extended attributes do not sync between OSs, cause sync conflicts | closed | Extended attributes not in NodeFileSync |
| [#9143](https://github.com/syncthing/syncthing/issues/9143) | traefik no longer url escape X-Forwarded-Tls-Client-Cert header | closed | Discovery server proxy header |
| [#9149](https://github.com/syncthing/syncthing/issues/9149) | Favicon is stuck in notify state | closed | Syncthing web GUI |
| [#9171](https://github.com/syncthing/syncthing/issues/9171) | v1.26.0-rc.1 exposes device information to unauthenticated users | open | Syncthing web UI login page |
| [#9172](https://github.com/syncthing/syncthing/issues/9172) | DownloadProgress event always sends zeroes in copiedFromOrigin and copiedFromElsewhere fields | closed | Syncthing REST event fields |
| [#9173](https://github.com/syncthing/syncthing/issues/9173) | Versions files not going to correct folder | closed | File versioning; NodeFileSync has no versions |
| [#9174](https://github.com/syncthing/syncthing/issues/9174) | Problem to upgrade | closed | Syncthing self-upgrade |
| [#9179](https://github.com/syncthing/syncthing/issues/9179) | spurious log file in $XDG_CONFIG_HOME | closed | Syncthing log location |
| [#9183](https://github.com/syncthing/syncthing/issues/9183) | Filesystem watching (kqueue) is enabled with a lot of files | closed | kqueue is BSD/macOS only |
| [#9184](https://github.com/syncthing/syncthing/issues/9184) | Default listener only sends ULA addresses to Discovery, global addresses are not sent | closed | Discovery addresses; not in NodeFileSync |
| [#9189](https://github.com/syncthing/syncthing/issues/9189) | Discovery Returns <Nil> IP | closed | Discovery server header parsing |
| [#9193](https://github.com/syncthing/syncthing/issues/9193) | When Syncing source code starts, errors will interrupt the application program | closed | User question about Go source, not a bug |
| [#9204](https://github.com/syncthing/syncthing/issues/9204) | Authentication required? | closed | Syncthing GUI login question |
| [#9205](https://github.com/syncthing/syncthing/issues/9205) | Syncthing 1.26.0 crashes on NetBSD 9.3 amd64 | closed | NetBSD-specific runtime syscall |
| [#9207](https://github.com/syncthing/syncthing/issues/9207) | Go 1.21.4 path handling changes breaks Windows build | closed | Go toolchain build issue |
| [#9208](https://github.com/syncthing/syncthing/issues/9208) | Display error in 1.26 with login screen | closed | Syncthing GUI login |
| [#9209](https://github.com/syncthing/syncthing/issues/9209) | Unable to logout and excessive events after upgrading to 1.26.0 | closed | Syncthing GUI logout and events |
| [#9210](https://github.com/syncthing/syncthing/issues/9210) | v1.26.0 GUI Loops Forever on Login | closed | Syncthing GUI login |
| [#9221](https://github.com/syncthing/syncthing/issues/9221) | v1.26.0 Form-login doesn't works for HTTP (no TLS) | closed | Syncthing GUI form login |
| [#9225](https://github.com/syncthing/syncthing/issues/9225) | Windows Defender SmartScreen prevented an unrecognized app from starting | closed | Binary code signing |
| [#9232](https://github.com/syncthing/syncthing/issues/9232) | apt install doesn't work | closed | Syncthing apt repository |
| [#9234](https://github.com/syncthing/syncthing/issues/9234) | Nil deref in index handler | closed | Syncthing BEP index handler on Android |
| [#9241](https://github.com/syncthing/syncthing/issues/9241) | Versions path does not honor tilde (~) shortcut | closed | Versioning path; NodeFileSync has no versions |
| [#9242](https://github.com/syncthing/syncthing/issues/9242) | Bug Report | closed | Leveldb database corruption from storage fault |
| [#9253](https://github.com/syncthing/syncthing/issues/9253) | Permission error on folder causes "connection error" dialog when opening folder editor | closed | Syncthing GUI dialog |
| [#9269](https://github.com/syncthing/syncthing/issues/9269) | panic: nil pointer dereference in (*indexHandlerRegistry).startLocked | closed | Syncthing index handler registry |
| [#9274](https://github.com/syncthing/syncthing/issues/9274) | Missing lock in DeviceStatistics (fatal error: concurrent map read and map write) | closed | Syncthing DeviceStatistics map |
| [#9282](https://github.com/syncthing/syncthing/issues/9282) | v1.27.1 crashes on Windows 7 and Windows Server 2008 | closed | Old Windows runtime support |
| [#9292](https://github.com/syncthing/syncthing/issues/9292) | v1.27.1 crashing windows 10, invalid control character in release information | closed | Syncthing release metadata |
| [#9295](https://github.com/syncthing/syncthing/issues/9295) | Display error unknown device | closed | Syncthing GUI |
| [#9299](https://github.com/syncthing/syncthing/issues/9299) | go runs main.go in syncthing and reports an error | closed | Local build question |
| [#9300](https://github.com/syncthing/syncthing/issues/9300) | fatal error: concurrent map read and map write | closed | Syncthing Go map race in model |
| [#9320](https://github.com/syncthing/syncthing/issues/9320) | Syncthing web UI conflicts / breaks keepassxc dialog | closed | Browser extension and web GUI |
| [#9324](https://github.com/syncthing/syncthing/issues/9324) | UPnP error messages | closed | UPnP; NodeFileSync has none |
| [#9330](https://github.com/syncthing/syncthing/issues/9330) | File Path resets to Tilde instead of the specified one (different drive letter) | closed | Syncthing GUI folder path memory |
| [#9356](https://github.com/syncthing/syncthing/issues/9356) | Tilde character doesn't work for --logfile argument | closed | Syncthing CLI log flag |
| [#9360](https://github.com/syncthing/syncthing/issues/9360) | Docker creates empty folders in mounted directories | closed | Syncthing config files in Docker mounts |
| [#9364](https://github.com/syncthing/syncthing/issues/9364) | Panic on RHEL 8.9 - opensslcrypto: invalid code execution | closed | OpenSSL runtime on RHEL |
| [#9368](https://github.com/syncthing/syncthing/issues/9368) | Failure on home directory: mkdir bad address | closed | Syncthing home directory option, environment specific |
| [#9369](https://github.com/syncthing/syncthing/issues/9369) | Panic in ignore matching on invalid UTF-8 from filesystem watcher | closed | Rechecked: Java cannot hold invalid UTF-8 names under a UTF-8 locale; cannot create such a file in a test |
| [#9378](https://github.com/syncthing/syncthing/issues/9378) | why pause button Disappeared and the version is unknown-dev | closed | Syncthing GUI |
| [#9381](https://github.com/syncthing/syncthing/issues/9381) | Network monitoring tools show syncthing connecting to strange external domains? | closed | Syncthing relay and discovery traffic |
| [#9382](https://github.com/syncthing/syncthing/issues/9382) | Local discovery broken on android | closed | Local discovery on Android |
| [#9385](https://github.com/syncthing/syncthing/issues/9385) | Syncthing in Docker doesn't redirect to HTTPS when "Use HTTPS for GUI" is checked | open | Syncthing GUI HTTPS redirect |
| [#9400](https://github.com/syncthing/syncthing/issues/9400) | Folder overlap not detected when using tilde | closed | Rechecked: No tilde expansion; share paths are absolute or refused |
| [#9403](https://github.com/syncthing/syncthing/issues/9403) | Version 1.27.0+ not work on Windows Server 2008 R2 | closed | Go runtime crash on old Windows; NodeFileSync is Java. |
| [#9407](https://github.com/syncthing/syncthing/issues/9407) | IndexHandler can get stuck in an undesired loop | closed | Index loop tied to receive-encrypted mode; NodeFileSync has no encryption. |
| [#9420](https://github.com/syncthing/syncthing/issues/9420) | User remains logged in after shutdown when leaving or unchecking "Stay logged in" at login prompt | closed | Web UI login session; NodeFileSync has no web UI. |
| [#9432](https://github.com/syncthing/syncthing/issues/9432) | Not possible to sync symlinks on certain Android devices | closed | Android sdcardfs symlink limits; NodeFileSync has no Android client. |
| [#9433](https://github.com/syncthing/syncthing/issues/9433) | Potential deadlock or goleak in lib/semaphore/semaphore.go#66 | closed | Go semaphore library bug; NodeFileSync is Java. |
| [#9435](https://github.com/syncthing/syncthing/issues/9435) | syncthing should be cgroup aware | closed | Go runtime cgroup issue; JVM is already container-aware. |
| [#9440](https://github.com/syncthing/syncthing/issues/9440) | I am getting Connection error - caused by slow rest/events endpoint | closed | REST events endpoint latency; NodeFileSync has no such API. |
| [#9443](https://github.com/syncthing/syncthing/issues/9443) | Database inconsistency when using rest/db/browse request | closed | Syncthing REST browse API; NodeFileSync has no equivalent. |
| [#9453](https://github.com/syncthing/syncthing/issues/9453) | Panic during startup on Illumos; github.com/jackpal/gateway.parseNetstatToRouteStruct | closed | Go runtime panic on Illumos; NodeFileSync is Java. |
| [#9455](https://github.com/syncthing/syncthing/issues/9455) | lib/api tests unreliable, failing ~50% of the time on Fedora Linux | closed | Go test flakiness in Syncthing packaging; no Go code here. |
| [#9469](https://github.com/syncthing/syncthing/issues/9469) | Better wrapping for device and folder names in sharing lists | closed | GUI text wrapping; NodeFileSync has no GUI. |
| [#9473](https://github.com/syncthing/syncthing/issues/9473) | Shared folder in another drive is added as duplicate twice to home directory | closed | GUI auto-creates folders in home; NodeFileSync uses explicit paths. |
| [#9485](https://github.com/syncthing/syncthing/issues/9485) | Syncthing ignores files that have been deleted on other devices | closed | No receive-only folders |
| [#9491](https://github.com/syncthing/syncthing/issues/9491) | Didn't Launched Automatically | closed | macOS login launch behaviour; no Mac client here. |
| [#9499](https://github.com/syncthing/syncthing/issues/9499) | Data race in fakeFS (testing) | closed | Go test fake data race; NodeFileSync is Java. |
| [#9501](https://github.com/syncthing/syncthing/issues/9501) | First run of `serve` is not respecting `--no-default-folder` | closed | Syncthing CLI default folder; NodeFileSync has no default folder. |
| [#9503](https://github.com/syncthing/syncthing/issues/9503) | lib/nat: panic: runtime error: index out of range | closed | NAT/UPnP code; NodeFileSync has no NAT traversal. |
| [#9506](https://github.com/syncthing/syncthing/issues/9506) | gui: Favicon not working in Firefox bookmarks | closed | Browser favicon; NodeFileSync has no web UI. |
| [#9509](https://github.com/syncthing/syncthing/issues/9509) | Panic "fatal error: runtime: mcall called on m->g0 stack" | closed | Go runtime crash on Windows; NodeFileSync is Java. |
| [#9512](https://github.com/syncthing/syncthing/issues/9512) | Sync/Connection speed plummets when web UI is open on PC | closed | Web GUI effect on speed; NodeFileSync has no web UI. |
| [#9513](https://github.com/syncthing/syncthing/issues/9513) | Windows Listed Version Older Than Running Version | closed | winget package metadata; not applicable. |
| [#9517](https://github.com/syncthing/syncthing/issues/9517) | Web GUI Refreshing Ad Eternum | closed | Web GUI refresh loop; NodeFileSync has no web UI. |
| [#9523](https://github.com/syncthing/syncthing/issues/9523) | meta.js is sent with the wrong MIME type | closed | Web GUI asset MIME type; NodeFileSync has no web UI. |
| [#9532](https://github.com/syncthing/syncthing/issues/9532) | Data is too short error on index-update from recv-enc remote | open | Receive-encrypted index framing; NodeFileSync has no encryption. |
| [#9536](https://github.com/syncthing/syncthing/issues/9536) | Creation date gone after sync | closed | Syncthing stores no creation time; NodeFileSync manifest has none. |
| [#9540](https://github.com/syncthing/syncthing/issues/9540) | syncOwnership skip parent folders of an included file | closed | Ownership not synced; NodeFileSync keeps only executable bit. |
| [#9541](https://github.com/syncthing/syncthing/issues/9541) | Integration tests fail | closed | Syncthing Go integration tests; not applicable. |
| [#9556](https://github.com/syncthing/syncthing/issues/9556) | Wrong Identification after Startup | closed | Device identity changes at startup; NodeFileSync device credentials are server-issued. |
| [#9557](https://github.com/syncthing/syncthing/issues/9557) | Received an error while running --reset-database. | closed | Syncthing CLI reset-database on Windows; not applicable. |
| [#9561](https://github.com/syncthing/syncthing/issues/9561) | WebUI randomly refreshes without being prompted to | closed | Web UI refresh; NodeFileSync has no web UI. |
| [#9569](https://github.com/syncthing/syncthing/issues/9569) | Certificate verification failed: The certificate is NOT trusted. The certificate issuer is unknown. The name in the certificate does not match the expected.  Could not handshake: Error in the certificate verification. [IP: 0.0.0.0 443] | closed | Syncthing APT repository TLS; not applicable. |
| [#9579](https://github.com/syncthing/syncthing/issues/9579) | Last version breaks syncthing on MacOS Mojave (10.14.6) | closed | Syncthing binary on old macOS; not applicable. |
| [#9580](https://github.com/syncthing/syncthing/issues/9580) | I need help / Firewall and ports / ips | closed | Firewall port guidance for Syncthing QUIC/discovery; not applicable. |
| [#9590](https://github.com/syncthing/syncthing/issues/9590) | WebUI table column widths broken on iPhone 12 Pro Max and wider | closed | Web UI layout; NodeFileSync has no web UI. |
| [#9592](https://github.com/syncthing/syncthing/issues/9592) | Device names aren't updating on remote peers | closed | Syncthing device name GUI setting; not applicable. |
| [#9613](https://github.com/syncthing/syncthing/issues/9613) | synching tries to connect par-8ks.syncthing.net every minute even if discovery, upgrade and usage reporting is disabled | closed | Syncthing global discovery calls; NodeFileSync has no discovery. |
| [#9614](https://github.com/syncthing/syncthing/issues/9614) | syncthing repeatedly involved in soft lockups | closed | Kernel soft lockup report; not reproducible from Syncthing code here. |
| [#9616](https://github.com/syncthing/syncthing/issues/9616) | Lack of Control Over Home Directory Determination on Windows | closed | Syncthing home directory default; NodeFileSync takes explicit paths. |
| [#9621](https://github.com/syncthing/syncthing/issues/9621) | Debian UsrMerge | closed | Debian systemd unit paths; NodeFileSync packaging differs. |
| [#9625](https://github.com/syncthing/syncthing/issues/9625) | Please make Maxmind's geoipupdate an optional dependency (or call the command externally) | closed | Syncthing GeoIP dependency; not applicable. |
| [#9642](https://github.com/syncthing/syncthing/issues/9642) | .HEIC instead of .JPG | closed | Android camera format conversion; not applicable. |
| [#9647](https://github.com/syncthing/syncthing/issues/9647) | [Not a Bug] apt.syncthing.net is not accesible over IPv6 | closed | APT mirror network issue; not applicable. |
| [#9650](https://github.com/syncthing/syncthing/issues/9650) | Starting Syncthing manually or automatically has different configurations | closed | Syncthing GUI config per start method; not applicable. |
| [#9658](https://github.com/syncthing/syncthing/issues/9658) | UX/UI: Inconsistent information and inconclusive "override changes" action button in Out of Sync situation | closed | Syncthing GUI wording; NodeFileSync has no GUI. |
| [#9662](https://github.com/syncthing/syncthing/issues/9662) | "Watching for changes encountered an event outside of the filesystem root" when the folder path uses ~ and has a trailing space | closed | Rechecked: Server share paths are Linux; no trailing-space path rule exists and Windows clients use Java NIO |
| [#9668](https://github.com/syncthing/syncthing/issues/9668) | The Web UI defaults to Filipino on Finnish browsers. | closed | Web UI locale mapping; NodeFileSync has no web UI. |
| [#9670](https://github.com/syncthing/syncthing/issues/9670) | lib/api: /svc/lang disregards the passed quality values | closed | Web UI Accept-Language handling; not applicable. |
| [#9678](https://github.com/syncthing/syncthing/issues/9678) | Immediate crash after auto-upgrade to v1.27.11 on OpenBSD 7.5 | closed | OpenBSD Go binary linkage; NodeFileSync is Java. |
| [#9684](https://github.com/syncthing/syncthing/issues/9684) | Syncthing never sync if folder settings is only upload on master and only download on client | closed | no chained send-only and receive-only folders |
| [#9686](https://github.com/syncthing/syncthing/issues/9686) | Sync status stays at 'Syncing xx%" when remote device pauses the folder. | closed | no remote pause exists |
| [#9709](https://github.com/syncthing/syncthing/issues/9709) | Syncthing does not perform UPnP/NAT-PMP redirection for UDP when QUIC is enabled | closed | UPnP/QUIC; NodeFileSync has neither. |
| [#9719](https://github.com/syncthing/syncthing/issues/9719) | Unable to establish/maintain multiple connections due to connection priority error | closed | Syncthing connection pool priorities; NodeFileSync uses one gRPC link. |
| [#9727](https://github.com/syncthing/syncthing/issues/9727) | Wrong documentation: receive-only is now receiveonly | closed | Syncthing documentation wording; not applicable. |
| [#9730](https://github.com/syncthing/syncthing/issues/9730) | connections: point-to-point links should still be announced | closed | Global discovery announcements; NodeFileSync has no discovery. |
| [#9733](https://github.com/syncthing/syncthing/issues/9733) | WebUI keeps disconnecting | closed | Web UI reconnect; NodeFileSync has no web UI. |
| [#9734](https://github.com/syncthing/syncthing/issues/9734) | Cant Access any of the links to the documentation | closed | Documentation site link; not a bug in code. |
| [#9757](https://github.com/syncthing/syncthing/issues/9757) | Firefox, dark theme: device ID is hard to read | closed | Web UI colour theme; NodeFileSync has no web UI. |
| [#9769](https://github.com/syncthing/syncthing/issues/9769) | new error messages on lost connection, not seen previously | closed | TLS record error from Syncthing transport; NodeFileSync uses gRPC TLS library. |
| [#9770](https://github.com/syncthing/syncthing/issues/9770) | #文件同步不了，且无报错， | closed | Docker setup question with no reproducible bug. |
| [#9771](https://github.com/syncthing/syncthing/issues/9771) | DNS not Resolving - DNSSec Validation Failed | closed | APT DNSSEC issue; not applicable. |
| [#9772](https://github.com/syncthing/syncthing/issues/9772) | 在文件件共享时，如果用密码加密的情况下，会出现syncing: finishing: pull: generic error | closed | Encrypted folder pull error; NodeFileSync has no encrypted mode. |
| [#9775](https://github.com/syncthing/syncthing/issues/9775) | Junctions as dirs doesn't work anymore | closed | Rechecked: Windows junctions only |
| [#9776](https://github.com/syncthing/syncthing/issues/9776) | Disabled checkbox panels don't respect dark theme | closed | Web UI dark theme; NodeFileSync has no web UI. |
| [#9778](https://github.com/syncthing/syncthing/issues/9778) | Folders are Unknown and cannot refresh | closed | Syncthing GUI folder status; NodeFileSync has no status UI. |
| [#9780](https://github.com/syncthing/syncthing/issues/9780) | docker discovery server | closed | Syncthing discovery server container flag; not applicable. |
| [#9781](https://github.com/syncthing/syncthing/issues/9781) | File Versioning <any> does not creat .stversions Dir. Unable use Versioning on local Syncthing Instance running on Windows11 and Ubuntu | closed | File versioning; NodeFileSync v1 has no history. |
| [#9783](https://github.com/syncthing/syncthing/issues/9783) | gui: Address override not respected in fresh default config | closed | Syncthing GUI address default; no GUI. |
| [#9787](https://github.com/syncthing/syncthing/issues/9787) | Syncthing Docker container only listening on IPv6, unable to access Web GUI via IPv4 | closed | Docker GUI binding; NodeFileSync has no web UI. |
| [#9792](https://github.com/syncthing/syncthing/issues/9792) | synthing debian repo doesnt have latest syncthing-relaysrv | closed | Syncthing relay package on Debian; not applicable. |
| [#9798](https://github.com/syncthing/syncthing/issues/9798) | High CPU Usage by ksoftirqd After Starting Syncthing on OpenWRT | closed | OpenWRT kernel network load; not applicable. |
| [#9803](https://github.com/syncthing/syncthing/issues/9803) | A binary for mips_24kc musl | closed | Syncthing relay binary target; not applicable. |
| [#9805](https://github.com/syncthing/syncthing/issues/9805) | Advanced -> Folders -> JunctionsAsDirs doesn't work | closed | Rechecked: Windows junctions only |
| [#9815](https://github.com/syncthing/syncthing/issues/9815) | Syncthing-Fork crashes few seconds after launch | closed | Android client crash; no Android in NodeFileSync |
| [#9820](https://github.com/syncthing/syncthing/issues/9820) | Docker user inside of container is "unset" | closed | Rechecked: Startup/cert handling is in server-cli; no cert code in D1/D2 |
| [#9822](https://github.com/syncthing/syncthing/issues/9822) | Unknown freeze | closed | GUI device status display |
| [#9825](https://github.com/syncthing/syncthing/issues/9825) | Windows x64 system crashes | closed | Kernel bugcheck from driver, not reproducible in app code |
| [#9835](https://github.com/syncthing/syncthing/issues/9835) | apt repository has broken signatures (MPI leading bit not set, plausibly a gpg 2.4.6 regression) | closed | Apt signature packaging issue |
| [#9836](https://github.com/syncthing/syncthing/issues/9836) | Excessive resource usage from case insensitivity filesystem layer | closed | Rechecked: No case-insensitive index structure exists; caseFold is stateless, nothing to measure |
| [#9841](https://github.com/syncthing/syncthing/issues/9841) | Get "https://relays.syncthing.net/endpoint": EOF | closed | Global relay endpoint, not in NodeFileSync |
| [#9853](https://github.com/syncthing/syncthing/issues/9853) | Syncthing update/upgrade overwriting edited service file. | closed | Systemd unit file overwritten by package upgrade |
| [#9871](https://github.com/syncthing/syncthing/issues/9871) | I need help, I can't make it work on Windows! | closed | Windows installer and terminal window, not NodeFileSync |
| [#9874](https://github.com/syncthing/syncthing/issues/9874) | issues with web ui on fedora 40 laptop | closed | Web UI refresh behaviour |
| [#9875](https://github.com/syncthing/syncthing/issues/9875) | Clarify log message for ignored folders | closed | Log wording of Syncthing folder offer, no offer flow |
| [#9884](https://github.com/syncthing/syncthing/issues/9884) | Encrypted peer needs files but actually already has them | open | Encrypted untrusted device feature, not in NodeFileSync |
| [#9902](https://github.com/syncthing/syncthing/issues/9902) | v1.29.0 release sources missing GPG signature | closed | Release signing artifact |
| [#9904](https://github.com/syncthing/syncthing/issues/9904) | The browse API response has changed as of Syncthing v1.29.0 | closed | Syncthing REST browse API |
| [#9907](https://github.com/syncthing/syncthing/issues/9907) | The response of "pending" APIs has changed as of Syncthing v1.29.0 | closed | Syncthing REST pending API |
| [#9909](https://github.com/syncthing/syncthing/issues/9909) | Login into UI (Browser) not working anymore | closed | Syncthing GUI login |
| [#9913](https://github.com/syncthing/syncthing/issues/9913) | panic: string field contains invalid UTF-8 [recovered] | closed | Rechecked: Java cannot hold invalid UTF-8 names under a UTF-8 locale; cannot create such a file in a test |
| [#9915](https://github.com/syncthing/syncthing/issues/9915) | Weird mixup of ID, IP and log entries... | closed | Discovery and IP table, not in NodeFileSync |
| [#9916](https://github.com/syncthing/syncthing/issues/9916) | Cli commands for defaults folder config don't set value for versioning | closed | Syncthing CLI defaults config |
| [#9919](https://github.com/syncthing/syncthing/issues/9919) | armbian服务器自动更新出现 SIGILL: illegal instruction | closed | Architecture illegal instruction in binary |
| [#9921](https://github.com/syncthing/syncthing/issues/9921) | Syncthing Synchronization Stuck at 83%. | closed | Android client and GUI progress |
| [#9929](https://github.com/syncthing/syncthing/issues/9929) | Unintelligible error message "setting metadata: lookup failed" | closed | Download-only folder type, not in NodeFileSync |
| [#9952](https://github.com/syncthing/syncthing/issues/9952) | syncthing crash ( won't launch ) | closed | QUIC UDP buffer, NodeFileSync has no QUIC |
| [#9955](https://github.com/syncthing/syncthing/issues/9955) | web gui SSL certificate "not secure" | closed | Web GUI certificate |
| [#9957](https://github.com/syncthing/syncthing/issues/9957) | [debian package] syncthing cli looks in ~/.config/syncthing and not in ~/.local/state/syncthing | closed | Debian package config path |
| [#9958](https://github.com/syncthing/syncthing/issues/9958) | [apt] https://apt.syncthing.net resets connection | closed | Apt repository hosting |
| [#9959](https://github.com/syncthing/syncthing/issues/9959) | "panic: not supported" when starting "syncthing serve" | closed | Debian package update panic in Syncthing |
| [#9976](https://github.com/syncthing/syncthing/issues/9976) | Config lost, any way to monitor? | closed | Rechecked: No registry migration exists in v1 |
| [#9983](https://github.com/syncthing/syncthing/issues/9983) | [bug] gpg: invalid radix64 character 2D skipped \| invalid packet (ctb=10) \| no valid OpenPGP data found | closed | GPG signature verification |
| [#9986](https://github.com/syncthing/syncthing/issues/9986) | Untrusted machine errors…UI? maybe, partially. | closed | Untrusted encrypted device, not in NodeFileSync |
| [#9990](https://github.com/syncthing/syncthing/issues/9990) | Tildes break directory autocomplete | closed | GUI folder path autocomplete |
| [#9994](https://github.com/syncthing/syncthing/issues/9994) | Permission of the root of a folder are not propagated on a change, nor set on initial Sharing. | closed | directory modes are not synced in v1; only the executable bit is recorded |
| [#10008](https://github.com/syncthing/syncthing/issues/10008) | Unresolvable stun.syncthing.net domain is still used by default | closed | STUN server, not in NodeFileSync |
| [#10026](https://github.com/syncthing/syncthing/issues/10026) | "syncthing.exe: error: unknown flag -n" after upgrading to latest v2.0.0-beta.3 | closed | Syncthing CLI flag on auto-upgrade |
| [#10046](https://github.com/syncthing/syncthing/issues/10046) | Speed limit not enforced | closed | Bandwidth limits not in NodeFileSync plan |
| [#10047](https://github.com/syncthing/syncthing/issues/10047) | Official Docker container immediately exits with no logs | closed | Official Syncthing Docker image |
| [#10052](https://github.com/syncthing/syncthing/issues/10052) | 如何让程序在后台运行，不显示控制台 How to make the program run in the background without displaying the console | closed | the server runs in a container; the client has Task Scheduler and systemd units |
| [#10065](https://github.com/syncthing/syncthing/issues/10065) | Syncthing Android shows 95% completion with 0 bytes remaining | closed | Completion percentage display, no GUI |
| [#10072](https://github.com/syncthing/syncthing/issues/10072) | strelaysrv: `-per-session-rate` parameter seems to not be working as expected | closed | Relay server rate limit |
| [#10096](https://github.com/syncthing/syncthing/issues/10096) | a "receive encrypted" folder is creating directories that don't match encrypted file patterns | open | Encrypted untrusted device feature |
| [#10098](https://github.com/syncthing/syncthing/issues/10098) | . | closed | Empty report |
| [#10099](https://github.com/syncthing/syncthing/issues/10099) | Options for audit logs are not marked for requiring restart | closed | Audit log config flag |
| [#10103](https://github.com/syncthing/syncthing/issues/10103) | armv7 docker image SIGSEGV (code 139) on QNAP TS-431KX | closed | Docker armv7 image on NAS |
| [#10114](https://github.com/syncthing/syncthing/issues/10114) | Syncthing 1.29.6.1 fails to run in Android 7 | closed | Android 7 wrapper startup |
| [#10125](https://github.com/syncthing/syncthing/issues/10125) | Unbounded Memory Allocation in httpcache.SinglePathCache | closed | HTTP cache middleware, not in NodeFileSync |
| [#10126](https://github.com/syncthing/syncthing/issues/10126) | "Lockfile doesn't exist" error on new install | closed | Arch GUI wrapper package |
| [#10128](https://github.com/syncthing/syncthing/issues/10128) | Minor UI issue with spacing in advanced settings, e.g. unackednotificationids | closed | Web UI spacing |
| [#10139](https://github.com/syncthing/syncthing/issues/10139) | Crashes on Android arm (32-bit) | closed | Android 32-bit crash |
| [#10150](https://github.com/syncthing/syncthing/issues/10150) | Connection accounting doesn't properly account closed connections | open | BEP connection metric gauge |
| [#10155](https://github.com/syncthing/syncthing/issues/10155) | Can't select previous file version in Firefox | open | Browser file version picker |
| [#10164](https://github.com/syncthing/syncthing/issues/10164) | TestCopyRange fails on Windows 2025 | closed | Copy-range syscall test on Windows |
| [#10166](https://github.com/syncthing/syncthing/issues/10166) | Dial errors from previous disconnections are shown on paused devices | closed | Connection dial error display |
| [#10186](https://github.com/syncthing/syncthing/issues/10186) | API: `/rest/db/completion` always returns `remoteState: unknown`, even for fully synced peer (2.0-rc21) | closed | Syncthing REST completion API |
| [#10187](https://github.com/syncthing/syncthing/issues/10187) | Can't sign up for the forum with either GitHub or email/password | closed | Forum signup |
| [#10191](https://github.com/syncthing/syncthing/issues/10191) | "Revert Local Changes" button should not be shown when still exchanging indexes | closed | Revert local changes button in GUI |
| [#10192](https://github.com/syncthing/syncthing/issues/10192) | High CPU usage during initial sync to untrusted remote | closed | Encrypted untrusted device feature |
| [#10193](https://github.com/syncthing/syncthing/issues/10193) | forum.syncthing.net not responding | closed | Forum outage |
| [#10233](https://github.com/syncthing/syncthing/issues/10233) | "database is locked" migrating to 2.0 | closed | Syncthing v2 database migration |
| [#10238](https://github.com/syncthing/syncthing/issues/10238) | Unable to run syncthing 2.0 - unknown flag -n, did you mean one of "-h", "-C", "-D", "-H"? | closed | Syncthing CLI flag on upgrade |
| [#10239](https://github.com/syncthing/syncthing/issues/10239) | unknown flag -n, did you mean one of "-h", "-C", "-D", "-H"? | closed | Syncthing CLI flag on upgrade |
| [#10240](https://github.com/syncthing/syncthing/issues/10240) | 'syncthing upgrade' fails if lockfile does not exist | closed | Syncthing upgrade command |
| [#10244](https://github.com/syncthing/syncthing/issues/10244) | Logging of Migration seems to be mildly bugged | closed | Syncthing v2 migration log |
| [#10251](https://github.com/syncthing/syncthing/issues/10251) | Connectivity issue from Syncthing V2 (2.0.0) to V1 (1.30.0) | closed | Syncthing protocol version mismatch |
| [#10254](https://github.com/syncthing/syncthing/issues/10254) | Connectivity issue from Syncthing V2 (2.0.0) to V1 (1.30.0) #10251 Not Closed | closed | duplicate report with empty body, cross-version peer protocol |
| [#10259](https://github.com/syncthing/syncthing/issues/10259) | Continous warning: Failed to accept QUIC connection | closed | NodeFileSync has no QUIC transport |
| [#10262](https://github.com/syncthing/syncthing/issues/10262) | Do we want to re-enable LOGGER_DISCARD? | closed | docs and env-var reference only, no NodeFileSync equivalent |
| [#10263](https://github.com/syncthing/syncthing/issues/10263) | Syncthing does not connect or update with VPN active with v2.x (worked ok with v1.3) | closed | relay, discovery and auto-update do not exist in NodeFileSync |
| [#10266](https://github.com/syncthing/syncthing/issues/10266) | synching fades to work Synology DSM6 | closed | NodeFileSync runs on the JVM, no native CPU-specific build |
| [#10270](https://github.com/syncthing/syncthing/issues/10270) | large db size compared to file size | closed | Rechecked: index is one manifest per share, size proportional to entries; no useful unit measure |
| [#10273](https://github.com/syncthing/syncthing/issues/10273) | v2.0.2 release tarball is missing RELEASE file | closed | build packaging, not runtime behaviour |
| [#10275](https://github.com/syncthing/syncthing/issues/10275) | Syncthing v2 Homebrew Service Errors | closed | macOS Homebrew service packaging |
| [#10276](https://github.com/syncthing/syncthing/issues/10276) | panic: reflect: call of reflect.Value.Field on int32 Value | closed | FreeBSD-only dependency crash |
| [#10288](https://github.com/syncthing/syncthing/issues/10288) | Simple scenario Android -> Windows consistently fails to sync | closed | Android client, NodeFileSync has no mobile app |
| [#10322](https://github.com/syncthing/syncthing/issues/10322) | android read-only filesystem error | closed | Android root setup, NodeFileSync has no mobile client |
| [#10329](https://github.com/syncthing/syncthing/issues/10329) | 【BUG】Syncthing seems to be down, or there is a problem with your internet connection. Retrying... | closed | GUI message on Android client |
| [#10337](https://github.com/syncthing/syncthing/issues/10337) | Auto upgrade from 2.0.3 to 2.04 Fails on Synology DS412+ | closed | self-update of a GUI server, NodeFileSync has no self-update |
| [#10338](https://github.com/syncthing/syncthing/issues/10338) | Upgrade fails when using VPN (ongoing issue) | closed | auto-update not in NodeFileSync |
| [#10340](https://github.com/syncthing/syncthing/issues/10340) | After upgrading to 2.0.4, Syncthing tries to migrate on every run | closed | v1 to v2 database migration, NodeFileSync has no migration |
| [#10341](https://github.com/syncthing/syncthing/issues/10341) | Browser GUI autofill re-used in folder encryption | closed | web GUI autofill, NodeFileSync has no web UI |
| [#10344](https://github.com/syncthing/syncthing/issues/10344) | Database migration fails | closed | v2.0.x migration script, not built in NodeFileSync |
| [#10345](https://github.com/syncthing/syncthing/issues/10345) | OUT-OF-MEMORY behavior, gets killed by systemd/OOM afterwards | closed | Rechecked: No bounded caches in v1 core |
| [#10346](https://github.com/syncthing/syncthing/issues/10346) | ERR Error opening database | closed | v1 to v2 migration, NodeFileSync has no migration |
| [#10355](https://github.com/syncthing/syncthing/issues/10355) | Avoid autocreated indices | closed | Rechecked: no database or collation, index is a protobuf file |
| [#10369](https://github.com/syncthing/syncthing/issues/10369) | SyncTrayzor not working | closed | Windows tray wrapper, NodeFileSync has no GUI |
| [#10382](https://github.com/syncthing/syncthing/issues/10382) | Incorrectly ignoring all files when `*` exists in `#include` ignore pattern files | closed | Rechecked: na: v1 has no include files |
| [#10392](https://github.com/syncthing/syncthing/issues/10392) | Windows端上的Syncthing，设备文件已同步却仍然显示“同步中，0%” | closed | GUI display, NodeFileSync has no web UI |
| [#10393](https://github.com/syncthing/syncthing/issues/10393) | Introducer feature keeps sharing encrypted folder with device where it's unencrypted | closed | device introducer and folder encryption, not in NodeFileSync |
| [#10400](https://github.com/syncthing/syncthing/issues/10400) | External File Versioning might not trigger on file update | closed | file versioning not built; v1 has no history |
| [#10402](https://github.com/syncthing/syncthing/issues/10402) | serve command runs browser even with "--no-browser" option | closed | NodeFileSync never opens a browser |
| [#10407](https://github.com/syncthing/syncthing/issues/10407) | Syncthing 2.x don't work anymore on QNAP | closed | native binary on QNAP, NodeFileSync is JVM |
| [#10409](https://github.com/syncthing/syncthing/issues/10409) | Windows 11 cannot hide the console | closed | Windows console launch, NodeFileSync has no GUI or tray |
| [#10410](https://github.com/syncthing/syncthing/issues/10410) | reverse proxy to subpath broken after recent update | closed | web GUI behind proxy, NodeFileSync has no web UI |
| [#10412](https://github.com/syncthing/syncthing/issues/10412) | Illegal instruction on armV5 cpu | open | JVM target, no native CPU-specific build |
| [#10413](https://github.com/syncthing/syncthing/issues/10413) | Folder Permission different when using Auto Accept | closed | Rechecked: Share dirs use process umask; no configurable default mode in v1 |
| [#10415](https://github.com/syncthing/syncthing/issues/10415) | Failed migration to 2.0 with Mergerfs | closed | v1 migration, not built in NodeFileSync |
| [#10422](https://github.com/syncthing/syncthing/issues/10422) | syncthing in extrepo error | closed | Debian packaging, not NodeFileSync |
| [#10423](https://github.com/syncthing/syncthing/issues/10423) | UI bug (versions filter) in Firefox | closed | web GUI, NodeFileSync has no web UI |
| [#10424](https://github.com/syncthing/syncthing/issues/10424) | Encrypted hub device creates mismatched local and global file/folder counts on connected devices | open | encrypted untrusted devices, not in NodeFileSync |
| [#10426](https://github.com/syncthing/syncthing/issues/10426) | assignment copies lock value to igd: IGDService contains Service (with sync.RWMutex) | closed | UPnP and NAT code, not in NodeFileSync |
| [#10431](https://github.com/syncthing/syncthing/issues/10431) | Last seen time is not migrated | open | peer last-seen tracking and migration, not in NodeFileSync |
| [#10435](https://github.com/syncthing/syncthing/issues/10435) | Syncthing not starting, errors with UNIQUE constraint failed | open | v2.0.1 to v2.0.10 migration, not built in NodeFileSync |
| [#10445](https://github.com/syncthing/syncthing/issues/10445) | Stop leaking internal network hostnames to the internet because of malformed DNS queries | open | discovery and DNS lookups, not in NodeFileSync |
| [#10446](https://github.com/syncthing/syncthing/issues/10446) | When using the chromekeepass plugin on Chrome browser (and using the edgekeepass plugin on Edge browser), surprisingly, the folder path is changed to the username | open | browser extension, NodeFileSync has no web UI |
| [#10451](https://github.com/syncthing/syncthing/issues/10451) | relay and discover server set up | closed | relay and discovery, not in NodeFileSync |
| [#10453](https://github.com/syncthing/syncthing/issues/10453) | https://apt.syncthing.dev is down - Cannot update/install | closed | Syncthing apt mirror, not NodeFileSync |
| [#10458](https://github.com/syncthing/syncthing/issues/10458) | "Remove Folder" GUI prompt menu enhancement | closed | GUI prompt text, NodeFileSync has no web UI |
| [#10459](https://github.com/syncthing/syncthing/issues/10459) | Syncthing Login Loop & Multi-Instance Setup Issues Environment | closed | web GUI login and multi-instance service setup |
| [#10466](https://github.com/syncthing/syncthing/issues/10466) | Homepage Fails to Load Properly | closed | web GUI, NodeFileSync has no web UI |
| [#10467](https://github.com/syncthing/syncthing/issues/10467) | Homepage Fails to load | closed | web GUI, NodeFileSync has no web UI |
| [#10468](https://github.com/syncthing/syncthing/issues/10468) | Website and forum not accessible | closed | project website, not NodeFileSync software |
| [#10481](https://github.com/syncthing/syncthing/issues/10481) | --no-console not working | closed | Windows console and browser flags |
| [#10486](https://github.com/syncthing/syncthing/issues/10486) | PMP requests continue even if library throws error | closed | NAT-PMP, not in NodeFileSync |
| [#10488](https://github.com/syncthing/syncthing/issues/10488) | Bad foreground text vs background colors contrast on web GUI requests dialogs and buttons | closed | web GUI styling |
| [#10493](https://github.com/syncthing/syncthing/issues/10493) | SIGSEGV: segmentation violation | open | Go runtime crash, log-only report with no steps |
| [#10497](https://github.com/syncthing/syncthing/issues/10497) | Joining multicast groups is attempted on interfaces without multicast flag set | closed | local discovery multicast, not in NodeFileSync |
| [#10499](https://github.com/syncthing/syncthing/issues/10499) | Database migration temporary API sometimes uses a US-ASCII `Content-Type` with non-US-ASCII data | closed | migration temporary API, not built |
| [#10500](https://github.com/syncthing/syncthing/issues/10500) | REST API incorrectly uses `charset` parameter in `application/json` `Content-Type` | closed | Syncthing REST API, NodeFileSync uses gRPC |
| [#10501](https://github.com/syncthing/syncthing/issues/10501) | SyntaxWarning: invalid  escape sequence | closed | third-party GTK client |
| [#10502](https://github.com/syncthing/syncthing/issues/10502) | Windows: Folder named SYNC produces invalid CreateFile path (B::) on fresh setup | closed | Rechecked: No Windows path building code; Java NIO handles it |
| [#10503](https://github.com/syncthing/syncthing/issues/10503) | Announcements to discovery server include extra IP information | closed | discovery server, not in NodeFileSync |
| [#10517](https://github.com/syncthing/syncthing/issues/10517) | Unexpected Items in Receive Encrypted folder generated by Syncthing | open | encrypted receive-only folders, not in NodeFileSync |
| [#10518](https://github.com/syncthing/syncthing/issues/10518) | runtime go1.26rc1 not found in compat.yaml | closed | Syncthing build tooling |
| [#10523](https://github.com/syncthing/syncthing/issues/10523) | stdiscosrv-2.0.13-arm --version Issue | closed | discovery server binary |
| [#10525](https://github.com/syncthing/syncthing/issues/10525) | Rate limits do not work | closed | bandwidth limiting not in NodeFileSync scope |
| [#10526](https://github.com/syncthing/syncthing/issues/10526) | ARP spam if a device is not connected | closed | LAN discovery behaviour, not in NodeFileSync |
| [#10528](https://github.com/syncthing/syncthing/issues/10528) | Deleted or moved file changes may not be propagated through encrypted hub | open | encrypted untrusted hub, not in NodeFileSync |
| [#10535](https://github.com/syncthing/syncthing/issues/10535) | Unexpected outbound traffic from Syncthing to 30.233.63.255 | closed | discovery and relay traffic, not in NodeFileSync |
| [#10538](https://github.com/syncthing/syncthing/issues/10538) | discosrv v2.0.13 cannot display full deviceId | closed | discovery server UI |
| [#10544](https://github.com/syncthing/syncthing/issues/10544) | Breakpoint exception in SyncTrayor.exe | closed | Windows tray wrapper, NodeFileSync has no GUI |
| [#10547](https://github.com/syncthing/syncthing/issues/10547) | Unable to set a working log level | closed | Syncthing service flags, NodeFileSync logging differs |
| [#10548](https://github.com/syncthing/syncthing/issues/10548) | Bump golang.org/x/crypto from v0.44.0 to  v0.45.0 due CVE-2025-58181 and CVE-2025-47914 | closed | Go dependency bump, NodeFileSync is Java |
| [#10551](https://github.com/syncthing/syncthing/issues/10551) | Debian repository SHA1 signing key rejected | closed | Debian repository signing, not NodeFileSync |
| [#10553](https://github.com/syncthing/syncthing/issues/10553) | No locally changed files listed for Unexpected Items when using Receive Encrypted | open | encrypted receive-only folder UI |
| [#10557](https://github.com/syncthing/syncthing/issues/10557) | Building a cloned fork fails due to missing tags | closed | build packaging, not runtime behaviour |
| [#10559](https://github.com/syncthing/syncthing/issues/10559) | Checkpoint starvation | open | SQLite WAL checkpoint; NodeFileSync has no SQLite |
| [#10562](https://github.com/syncthing/syncthing/issues/10562) | FS Watcher: Unable to sync externally encrypted folder (WebDAV via SecurStick) | closed | WebDAV encrypted drive; not a NodeFileSync scenario |
| [#10569](https://github.com/syncthing/syncthing/issues/10569) | Go crash with exit code 2 | closed | Android wrapper crash, not Syncthing core |
| [#10577](https://github.com/syncthing/syncthing/issues/10577) | Last Scan timestamp is incorrect | closed | GUI timezone display |
| [#10580](https://github.com/syncthing/syncthing/issues/10580) | syncthing: error: unknown flag --no-default-folder | closed | Syncthing CLI flag; NodeFileSync CLI has its own flags |
| [#10584](https://github.com/syncthing/syncthing/issues/10584) | Trusted device is untrusted | closed | Syncthing untrusted devices; not in NodeFileSync |
| [#10587](https://github.com/syncthing/syncthing/issues/10587) | SIGSEGV after auto-update to v2.0.15 on Synology-NAS armv7l | closed | Go runtime SIGSEGV on armv7 build |
| [#10589](https://github.com/syncthing/syncthing/issues/10589) | ST didn't auto restart on 2.0.16rc1 upgrade | closed | Packaging and service restart on upgrade |
| [#10591](https://github.com/syncthing/syncthing/issues/10591) | Failing to startup (segmentation violation) on Synology DS416j | closed | Duplicate of SIGSEGV report on Synology build |
| [#10592](https://github.com/syncthing/syncthing/issues/10592) | Windows: STATUS_ACCESS_VIOLATION crash in SQLite cgo during folderSummaryService.calculateSummaries | closed | SQLite cgo crash; NodeFileSync has no SQLite |
| [#10599](https://github.com/syncthing/syncthing/issues/10599) | receive-only directory sometimes leaves files with a wrong mtime and confuses itself | open | Rechecked: mtime is set after rename; crash window needs fault injection |
| [#10600](https://github.com/syncthing/syncthing/issues/10600) | --no-console not behaving as expected on Windows 11 24H2 (LTSC) | closed | Windows console flag; NodeFileSync has no console mode |
| [#10601](https://github.com/syncthing/syncthing/issues/10601) | Panic after upgrading syncthing to 2.0.15 on OSMC Vero V | closed | Panic on legacy armhf build with no details |
| [#10604](https://github.com/syncthing/syncthing/issues/10604) | SIGSEGV after auto-update to v2.0.15 on MT7621 router padavan mipsle | closed | Go runtime SIGSEGV on mipsle build |
| [#10613](https://github.com/syncthing/syncthing/issues/10613) | one way sync issue | closed | Deletes always follow the same rule; read-only devices come with D7 |
| [#10614](https://github.com/syncthing/syncthing/issues/10614) | Syncthing stopped working after v2 update on Kindle devices | closed | Kindle client; no Kindle equivalent |
| [#10618](https://github.com/syncthing/syncthing/issues/10618) | Syncthing log gives error unexpected result size 12, expected 16 repeatedly | closed | NAT-PMP port mapping; NodeFileSync has no NAT traversal |
| [#10634](https://github.com/syncthing/syncthing/issues/10634) | Tabs grayed out but still clickable when adding ignore patterns to a new folder | closed | Web UI tab state |
| [#10640](https://github.com/syncthing/syncthing/issues/10640) | Incorrect docker documentation statement | closed | Syncthing Docker documentation |
| [#10658](https://github.com/syncthing/syncthing/issues/10658) | strelaysrv failing to join pool when using -ext-address with an IP alias | closed | Syncthing relay pool |
| [#10676](https://github.com/syncthing/syncthing/issues/10676) | Version issue with `winget` (Microsoft Store) | closed | winget packaging |
| [#10682](https://github.com/syncthing/syncthing/issues/10682) | Release.gpg is not a valid | closed | Syncthing release signing repository |
| [#10689](https://github.com/syncthing/syncthing/issues/10689) | Browser GUI too small line-height for some languages | closed | GUI CSS |
| [#10694](https://github.com/syncthing/syncthing/issues/10694) | Problems starting the service after upgrading to version 2.1.0 | closed | Go runtime crash on old arm kernel |
| [#10697](https://github.com/syncthing/syncthing/issues/10697) | Upgrade mechanism is broken starting from version 2 | closed | Syncthing self-upgrade over REST; NodeFileSync has no self-upgrade |
| [#10711](https://github.com/syncthing/syncthing/issues/10711) | PrivateIPC=true causes crash at startup in syncthing@.service for kernels without mqueue support | closed | systemd unit sandbox setting |
| [#10718](https://github.com/syncthing/syncthing/issues/10718) | WRN Service failed, i/o timeout, relay listener shutting down | closed | Relay service |
| [#10732](https://github.com/syncthing/syncthing/issues/10732) | Panic with 2.1.1 Release on OSMC Vero V | closed | Panic on armhf build |
| [#10746](https://github.com/syncthing/syncthing/issues/10746) | setting cleanupIntervalS value via api call resets it to 1h | closed | Syncthing REST config patch; no equivalent |
| [#10753](https://github.com/syncthing/syncthing/issues/10753) | Booking page validation issue | closed | Spam booking-page report, not Syncthing |
| [#10754](https://github.com/syncthing/syncthing/issues/10754) | Go-SQLITE version conflict | closed | Build dependency pin |
| [#10771](https://github.com/syncthing/syncthing/issues/10771) | Authentication Required | closed | Syncthing GUI auth; NodeFileSync uses enroll tokens |
| [#10781](https://github.com/syncthing/syncthing/issues/10781) | 两个服务器之间的相互备份，进度显示异常 | closed | Chinese-language GUI progress display |
| [#10782](https://github.com/syncthing/syncthing/issues/10782) | 两个服务器之间的相互备份，进度显示异常 | closed | Duplicate of GUI progress report |
| [#10784](https://github.com/syncthing/syncthing/issues/10784) | v2.1.1 to v2.1.2 upgrade database migration hang | closed | Syncthing database migration; NodeFileSync index rebuilds from rescan |
| [#10785](https://github.com/syncthing/syncthing/issues/10785) | “Too many symbolic links” loading ignores | closed | Rechecked: No ignore files read from the share; excludes are registry entries |
| [#10798](https://github.com/syncthing/syncthing/issues/10798) | model: promoteConnections holds m.mut while waiting for a SQLite connection​ | closed | SQLite connection lock; NodeFileSync has no SQLite |
| [#10799](https://github.com/syncthing/syncthing/issues/10799) | Data race in `strelaypoolsrv`: unsynchronized read of `knownRelays` while it is being mutated | closed | Relay pool server code |
| [#10804](https://github.com/syncthing/syncthing/issues/10804) | perf(ur): usage and failure reports rebuild http client on every call | closed | Usage reporting client |
| [#10807](https://github.com/syncthing/syncthing/issues/10807) | UNIQUE constraint on file_names table wastes significant space | closed | SQLite schema; NodeFileSync has no SQLite |
| [#10812](https://github.com/syncthing/syncthing/issues/10812) | ignore.Matcher goroutine leaks on every folder restart/removal when CacheIgnoredFiles is enabled | closed | Rechecked: na: no matcher background tasks; matcher is a plain object |
| [#10828](https://github.com/syncthing/syncthing/issues/10828) | lib/api: unbounded event subscription caching allows resource exhaustion / DoS | closed | Syncthing REST events; report is ai-slop |
| [#10832](https://github.com/syncthing/syncthing/issues/10832) | GUI Bug - The accordion behavior is not consistent | closed | GUI accordion |
| [#10841](https://github.com/syncthing/syncthing/issues/10841) | nested query inside an iterator deadlocks the connection pool | closed | SQLite connection pool; NodeFileSync has no SQLite |
| [#10847](https://github.com/syncthing/syncthing/issues/10847) | ERR_HTTP2_PROTOCOL_ERROR when trying to download Support Bundle | closed | Support bundle web download |
| [#10854](https://github.com/syncthing/syncthing/issues/10854) | key.pem and cert.pem problem with ED448 | closed | Syncthing TLS key types; NodeFileSync credentials differ |
| [#10859](https://github.com/syncthing/syncthing/issues/10859) | CLI error with uraccepted | closed | Syncthing CLI option parsing for one config option |
| [#10860](https://github.com/syncthing/syncthing/issues/10860) | Web UI triggering crowdsec ban | closed | Web UI and reverse-proxy WAF interaction |
| [#10866](https://github.com/syncthing/syncthing/issues/10866) | Retire `stun.syncthing.net` A record | open | STUN DNS record |
| [#10868](https://github.com/syncthing/syncthing/issues/10868) | Frequent GC when dealing with a large number of small files | open | Syncthing database garbage collection |
| [#10873](https://github.com/syncthing/syncthing/issues/10873) | Add screen reader labels to the unlabeled buttons in the edit device screen of the web interface. | closed | Web UI labels |
| [#10875](https://github.com/syncthing/syncthing/issues/10875) | New folder notification contains placeholders `{%device%} wants to share folder` | closed | Syncthing UI notification text |
| [#10878](https://github.com/syncthing/syncthing/issues/10878) | apt.syncthing.net mirror misconfiguration? | closed | apt mirror configuration |
| [#10882](https://github.com/syncthing/syncthing/issues/10882) | Logfile empty when running Syncthing using start command from CMD in Windows | closed | Windows cmd start logging |
| [#10884](https://github.com/syncthing/syncthing/issues/10884) | Hidden encryption password added when accepting a plain folder in v2.1.5 | open | Syncthing folder encryption passwords; not in NodeFileSync |
| [#10885](https://github.com/syncthing/syncthing/issues/10885) | Does not run anymore on Windows 11 | open | No details given; Windows start issue |
| [#10886](https://github.com/syncthing/syncthing/issues/10886) | apt CDN issue for syncthing on stable-v2 (AU) | closed | apt mirror CDN |
| [#10887](https://github.com/syncthing/syncthing/issues/10887) | Android's 2026-09 security patches cause file permission revocation during atomic file replacement | closed | Android MediaProvider behaviour; no Android client |
| [#10890](https://github.com/syncthing/syncthing/issues/10890) | apt.syncthing.net giving "404 Not Found Release file". | closed | apt repository |
| [#10894](https://github.com/syncthing/syncthing/issues/10894) | macOS: FSEvents watcher memory grows without bound | open | macOS FSEvents memory growth; platform-specific watcher |
| [#10896](https://github.com/syncthing/syncthing/issues/10896) | Upgrade 2.1.3 to 2.1.5 didn't go well | closed | Syncthing upgrade procedure |
| [#10913](https://github.com/syncthing/syncthing/issues/10913) | v2.1.5: "fatal error: runtime: out of memory" caused by hitting vm.max_map_count – ~19k 64 KiB anonymous mappings from the SQLite allocator | open | SQLite mmap allocator; NodeFileSync has no SQLite |
| [#10920](https://github.com/syncthing/syncthing/issues/10920) | Padlock and eye icon buttons in "Sharing" tab remain black-on-white in dark theme | open | Web UI dark theme |
| [#10932](https://github.com/syncthing/syncthing/issues/10932) | Docker: Newest release consumes a lot of cpu resources. | closed | Docker image CPU use; packaging and no root cause |
| [#10934](https://github.com/syncthing/syncthing/issues/10934) | GUI shows "Connection Error" after removing several folders in quick succession | open | GUI connection error |
| [#10939](https://github.com/syncthing/syncthing/issues/10939) | syncthing contacts _stun._udp.syncthing.net which is resolved to a reserved address | open | STUN configuration |
| [#10943](https://github.com/syncthing/syncthing/issues/10943) | /rest/db/file availability lists a peer that is ignoring the file | closed | Syncthing availability REST API |
| [#10952](https://github.com/syncthing/syncthing/issues/10952) | strelaysrv: second join of a session is refused with "already connected" although the session is not full | open | Relay server |
| [#10967](https://github.com/syncthing/syncthing/issues/10967) | Unexpected database migration after upgrade to Syncthing 2.1.6 | open | Syncthing database migration |
| [#10971](https://github.com/syncthing/syncthing/issues/10971) | Directory ACL permissions repeatedly become invalid during synchronization on fnOS | open | directory ACLs are not synced |
| [#10972](https://github.com/syncthing/syncthing/issues/10972) | Can't set long password for GUI authentication | closed | GUI password length |
