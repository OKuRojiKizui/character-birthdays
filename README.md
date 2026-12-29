# Hoshibi

An Android app that reminds you of game characters' birthdays, with pictures and home screen widgets. Android 9 or newer. Free, no ads, no account. Up to version 1.11 it was called Character Birthdays.

**[Download the latest version](https://github.com/OKuRojiKizui/character-birthdays/releases/latest)**

[ภาษาไทย](#ภาษาไทย)

## Install and update

1. On the phone, open the link above and download the `.apk` file.
2. Open it. If Android asks, allow installing from this source.
3. Later: Settings > App updates > Check for updates. Your own characters and pictures are kept.
4. For new characters, pictures and corrected birthdays only, tap Settings > App updates > Update characters. What you changed yourself is kept.

## Languages and other games

- **Languages:** English, Thai, Japanese, Korean, Simplified and Traditional Chinese, Spanish and Indonesian. Pick one in Settings > Language. Names and notes that you typed do not change. The words are in `app/src/main/res/values-*/strings.xml`; corrections are welcome.
- **Another game:** Settings > Start over > Delete all data empties the app, and updates then add no characters. You can bring the original ones back in the same place.

## What the app can and cannot do

All of the app's code is in this repository, so you can check each of these.

- **Internet:** used only when you tap "Check for updates", "Update" or "Update characters". It reads this repository's releases and downloads the new version or the new characters. The code is in [Updates.kt](app/src/main/java/app/charbirthday/Updates.kt).
- **Your data:** characters, pictures and notes are kept in the app's own storage and are never uploaded by the app. They leave it only when you use "Send data" or "Save backup". If backup is turned on in Android itself, Android may include the app's data in your own device backup.
- **No tracking:** there are no ads, analytics or crash reporting. The only libraries are Google's AndroidX and Compose, and Kotlin; see [build.gradle.kts](app/build.gradle.kts).
- **Your photos:** the app has no permission to look through your gallery. It gets only the pictures you pick.

Permissions, from [AndroidManifest.xml](app/src/main/AndroidManifest.xml):

| Permission | Why |
| --- | --- |
| Notifications | Birthday reminders |
| Exact alarms, run at startup | Reminders come at the time you set, also after a restart; widgets change on the hour when characters share a birthday |
| Internet | Checking for and downloading updates and characters |
| Install apps | Handing a downloaded update to Android, which always asks you first |

## Check your download

Version 1.12, `Hoshibi-1.12.apk`

- SHA-256 of the file: `6ad6589290195cb7a7fd60ff445ef80c1e3a696b54210bc84630a81da4ca915b`
- SHA-256 of the signing certificate: `1b7a62de9ded646a3fe89efd259477da973632b8c3a9908e623b38d682a06105`

GitHub also shows the file's SHA-256 on the release page. Android refuses an update that is signed with another key, and the app checks this before it opens the installer.

## Build it yourself

You need JDK 17 and Android SDK 35.

    ./gradlew testDebugUnitTest assembleRelease

The result is not signed, because the signing key is not published. It cannot be installed over the released app; for trying it out, build `assembleDebug` and uninstall the released app first.

`app/src/main/assets/pack.zip` holds the characters and pictures that come with the app. It is a file made with "Save backup" in the app.

## Publish new characters

For the owner of this repository. No new version of the app is needed.

1. In the app, add or change the characters, then tap Settings > Save backup. This makes a `.zip` file.
2. Open the [Characters release](https://github.com/OKuRojiKizui/character-birthdays/releases/tag/characters), choose Edit, add the file and save. The app takes the `.zip` file that was added last.
3. Keep the tag `characters` and keep "Set as a pre-release" on. Otherwise the app cannot find the characters, or takes this release for a new version.

Everything in the file becomes public, including the notes you typed.

## License

The code is under the [MIT License](LICENSE). This is an unofficial fan app: character names and artwork, including the pictures in `pack.zip` and the data made from them, belong to their owners and are **not** covered by that license. If you own something here and want it removed, please open an issue.

Also included: the Anuphan font ([SIL Open Font License](app/src/main/assets/OFL-Anuphan.txt)) and face detection data from lbpcascade_animeface by nagadomi ([MIT License](app/src/main/res/raw/animeface_license.txt)).

## ภาษาไทย

แอปแจ้งเตือนวันเกิดตัวละครในเกม มีภาพและวิดเจ็ต ใช้ได้กับ Android 9 ขึ้นไป ฟรี ไม่มีโฆษณา ไม่ต้องสมัครบัญชี

**[โหลดรุ่นล่าสุด](https://github.com/OKuRojiKizui/character-birthdays/releases/latest)** แล้วเปิดไฟล์ `.apk` ในมือถือ ครั้งต่อไปอัปเดตได้ที่ Settings > App updates (ก่อนรุ่น 1.12 แอปนี้ชื่อ Character Birthdays)

ถ้าต้องการแค่ตัวละคร ภาพ หรือวันเกิดที่แก้ใหม่ กด Update characters ในหน้าเดียวกัน ข้อมูลที่คุณแก้เองจะไม่ถูกทับ

เลือกภาษาได้ 8 ภาษาที่ Settings > Language ชื่อและบันทึกที่พิมพ์เองจะไม่เปลี่ยน ถ้าจะใช้กับเกมอื่น กด Delete all data ที่ท้ายหน้า Settings เพื่อล้างข้อมูลแล้วเริ่มใหม่

โค้ดทั้งหมดของแอปอยู่ในหน้านี้ ตรวจได้ทุกข้อ:

- ใช้อินเทอร์เน็ตเฉพาะตอนกดเช็ก โหลดอัปเดต หรืออัปเดตตัวละคร
- แอปไม่อัปโหลดตัวละคร ภาพ หรือบันทึกของคุณ ข้อมูลออกจากแอปเมื่อคุณกดส่งหรือสำรองเองเท่านั้น (ถ้าเปิดการสำรองข้อมูลของ Android ไว้ Android อาจรวมข้อมูลแอปในการสำรองของคุณ)
- ไม่มีโฆษณาหรือตัวติดตามการใช้งาน
- เข้าถึงเฉพาะภาพที่คุณเลือก ไม่ได้ดูทั้งคลังภาพ
- Android จะถามก่อนติดตั้งอัปเดตทุกครั้ง

แอปนี้แฟน ๆ ทำขึ้นเอง ไม่ใช่ของทางการ ชื่อและภาพตัวละครเป็นของเจ้าของลิขสิทธิ์