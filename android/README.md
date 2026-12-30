# Force Virtual Controller for Android tablets

The Force's whole panel on an Android tablet, over Wi-Fi. Same buttons, same add-in and same look as the Windows version. No sound and no recording in this one.

**Page 1:** every button and the 64 pads, in the order of the real panel, with live lights and pad colours.
**Page 2:** the Force's screen (touch it with as many fingers as you like), the 8 Q-Links with their names and values, the data knob and the A/B slider.

- **The tablet's volume buttons turn the page.** Android's Back opens the menu.
- Pads and buttons act the moment a finger lands and hold until it lifts. SHIFT + another button works as on the Force.
- Q-Links and the data knob: hold and drag up or right for more, down or left for less.

## First time
1. Copy the APK to the tablet, open it and allow the installation.
2. Copy your SSH key to the tablet: the file the computer uses to reach the Force. On Windows it is in your user folder, in `.ssh`, called `id_ed25519` or `id_rsa` (the one **without** `.pub`). In the app tap **Choose the SSH key** and pick it. It stays inside the app; you can delete the copy afterwards.
3. Put the tablet and the Force on the same Wi-Fi (a router or your phone's hotspot) and tap **Find my Force**. Then tap the Force in the list.

A Force without MockbaMod asks once to install the controller and restart MPC, as on the PC. If the PC version was already set up on that Force, nothing is asked.

If the Force gets a new address, for example on a phone's hotspot, the app looks for it by itself. Force and Force 2 can both be saved in the list.

## The Force's screen
On the Force turn on **Preferences > Remote Screen**. Without it the app uses the add-in's slower picture.

## Needs
Android 8 or later. Made for 16:10 tablets of about 11 inches; other sizes show the same page, scaled.

## Building it
`sh build.sh out.apk` (what it needs is at the top of the script). `test/` holds the stand-in Force and the test that runs the finished APK on an emulated tablet. The APK is signed with a key that is not in this repository.

MIT, as the rest of the repository. Third-party parts: `THIRD_PARTY-ANDROID.txt`.
