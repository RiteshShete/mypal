# Building myPal for iPhone

For anyone building the iPhone app on a Mac. The code is written on Windows, so everything Xcode needs is either in this repository or in the steps below.

**Never edit the `ios` folder.** It is created on the Mac, is not stored in Git, and can be deleted at any time. Changes made in Xcode are lost the next time it is created. Settings live in `app.json`, and our Swift code lives in `modules/phone/ios`, outside `ios`. The share screen and the widgets are in its `targets` folder.

## 1. What you need

| Need | Detail |
|---|---|
| Mac | macOS 26.2 or later, because Xcode 26.4 needs it. [Apple's list](https://support.apple.com/en-us/122867) has two Intel MacBook Pros: the 16-inch from 2019, and the 13-inch from 2020 with four Thunderbolt 3 ports |
| Xcode | 26.4 or later. On an Intel Mac get 26.6 from [Apple's downloads](https://developer.apple.com/download/all/?q=xcode), because Xcode 27 only runs on Apple chips. Open it once so it installs its extra parts |
| Node.js | 22.18 or later (24 recommended) |
| CocoaPods | 1.16.2 or later: `brew install cocoapods` |
| iPhone | iOS 16.4 or later; iOS 17 or later for widget buttons. The simulator is fine for a first look |
| Apple account | A free one is enough for your own iPhone |

## 2. First build

```bash
git clone https://github.com/RiteshShete/mypal.git
cd mypal
git switch react-native
npm ci
npx expo prebuild -p ios
open ios/myPal.xcworkspace
```
The last three lines make the Xcode project, which isn't in Git. Cloning in Xcode alone gives you nothing it can open. Always open the `.xcworkspace` file, not `.xcodeproj`.

In Xcode:
1. Select **myPal** in the left sidebar, then the **myPal** target, then **Signing & Capabilities**.
2. Choose your account under **Team**. Do the same for the other two targets, **myPalShare** (the share screen) and **myPalWidgets**.
3. All three need the App Group `group.com.riteshshete.mypal` on the same page. It is already in the project; if it shows in red, press the refresh button there. Free accounts can use App Groups.
4. If Xcode says the identifier isn't available, someone else has registered `com.riteshshete.mypal`. Tell us, so it can be changed in `app.json`. Don't change it only in Xcode.
5. Choose your iPhone or a simulator at the top.
6. To run without a cable to the Mac's code server, choose **Product › Scheme › Edit Scheme › Run › Build Configuration › Release**.
7. Press **Run**.

On the iPhone, the first time: turn on **Settings › Privacy & Security › Developer Mode**, then trust your account under **Settings › General › VPN & Device Management**.

**With a free account** the app stops opening after 7 days. Press Run again to renew it; your data stays as long as you don't delete the app. TestFlight and the App Store need the paid Apple Developer Program.

**So you don't have to choose your Team after every pull:** create a file named `.env.local` in the `mypal` folder with this one line, using your own ID. It stays on your Mac, because Git ignores it.
```
APPLE_TEAM_ID=ABCDE12345
```
To find the ID, choose your Team as above, then open **Build Settings** and search for **Development Team**. It has 10 characters.

## 3. After every pull

```bash
git pull
npm ci
npx expo prebuild -p ios
open ios/myPal.xcworkspace
```
This creates the `ios` folder again from nothing, so without `.env.local` you have to choose your Team again for all three targets.

GitHub builds the iPhone app on every push. A robot then uses it in a simulator: it presses the reminder buttons, shares a page from Safari and ticks a task in the widget, each time with myPal closed. That takes about 45 minutes. If the **iPhone** check is green but your build fails, the cause is most likely signing or versions on the Mac. Screenshots from each run are attached to it under **Actions › App on iPhone › Artifacts**.

## 4. What works now

| Part | Status |
|---|---|
| Four tabs, assistant sheet, light and dark mode, `mypal://` links | Ready |
| Reminders with Complete and Snooze, also while myPal is closed | Early version. Try it under **You › Checks** until tasks have their own screens (step 4) |
| Sharing a link or text into myPal | Early version. What you share is listed under **You › Checks** until Library is built (step 5) |
| Today widget, medium size | Early version. The other sizes and widgets follow in step 9 |
| Everything else | Follows the steps in [the build plan](REACT_NATIVE_MIGRATION.md#7-build-order) |

This table is updated with each step.

## 5. Sharing, widgets and Gmail on iPhone

All three are part of the first iPhone version. Sharing and the Today widget have an early version already; Gmail isn't built yet.

### Shared storage (needed by sharing and widgets)
A share screen and a widget are separate small programs on iPhone, and can't read the app's data. They exchange small files with the app through an **App Group** named `group.com.riteshshete.mypal`, which all three targets need (section 2).

### Sharing into myPal: early version, finished with step 5
- myPal appears in the iPhone share menu for links and text. If you don't see it, scroll the row of apps to the end and tap **More**.
- It saves the item, shows "Saved to myPal" and closes. The app you shared from stays open.
- The item appears in Library the next time myPal opens. The understanding step also happens then.
- Swift code: `modules/phone/ios/targets/share`.

**To test:** share from Safari, WhatsApp, YouTube and Notes, with myPal closed and with it open. Turn on flight mode and share again.

### Widgets: Today has an early version, finished with step 9
- Today, Quick capture, Mood and Workout, drawn in SwiftUI to match the app. Only Today exists so far, in the medium size.
- The app writes a small file with what they show. They never open the database.
- Ticking a task or choosing a mood in the widget needs iOS 17. On iOS 16.4 the widget opens the app instead.
- A tap is stored and shown at once, and applied to your data when myPal next runs. Until then, a reminder for a task you ticked may still appear.
- Swift code: `modules/phone/ios/targets/widgets`.

**To test:** add each widget, close myPal fully, tick a task, then open myPal and check that it is done. Restart the iPhone and check that the widgets still show content.

### Gmail: with step 8
- Read-only, with a Google app password, as on Android. The password is kept in the iPhone's Keychain.
- The Android mail library doesn't exist on iPhone, so we write a small one: Swift for the secure connection, using Apple's own networking, and shared TypeScript for reading mail.
- The connection must check both the certificate and the server's name before the password is sent. `react-native-tcp-socket` is not used, because its Android version (6.4.5) doesn't check the name.
- Sync runs when myPal opens and when you ask for it. iPhone also allows background sync, but decides itself when to run it, and stops it if you close the app from the app switcher.

**To test:** connect with a real account on a real iPhone, since background sync doesn't run in the simulator. Then disconnect and check that the stored email is gone.

### Later: on-device AI
It needs the 584 MB model and a lot of memory, and Google calls its Swift version an early preview. Until then, Ask and summaries are hidden on iPhone.

## 6. If the build fails

| Message | What to do |
|---|---|
| The file can't be opened, or there is no `ios` folder | The Xcode project hasn't been made yet. Run the commands in section 2 in Terminal |
| "Signing for … requires a development team" | Choose your Team on that target, or check the ID in `.env.local` |
| The share screen says "Could not save", or the widget stays on "Open myPal once" | The App Group is missing from one of the three targets. See section 2 |
| "Unable to open base configuration", or missing Pods files | Run `npx expo prebuild -p ios` again |
| "Sandbox: … deny" during a script step | Build Settings › **User Script Sandboxing** › No, and tell us so it can go in `app.json` |
| "No script URL provided", or a red screen about a server | Run `npm start` on the Mac, or use the Release setting from section 2 |
| Anything else | Copy the first red error, not the last, and open an issue with your Xcode and macOS versions |
