# Hoshibi

Hoshibi is an Android app that remembers the birthdays of game characters. It reminds you in time and shows their pictures on your home screen.

**[Download Hoshibi](https://github.com/OKuRojiKizui/character-birthdays/releases/latest)** · Android 9 or newer · free, no ads, no account · [ภาษาไทย](#ภาษาไทย)

## What it does

- **Reminders** on the day, one day before and seven days before, at the time you choose.
- **Four home screen widgets:** picture and countdown, countdown, photo frame, and upcoming birthdays. They take their colours from the character's picture.
- **An album for each character.** Widgets can show another picture every day.
- **A calendar** with the characters' faces on their birthdays.
- **A small celebration** on the day: falling stars and a greeting.
- **Shared birthdays:** the characters take turns in the widgets. Tap "+1" to see the next one.
- **Unknown birthdays** can be left open and filled in later.
- **Eight languages:** English, Thai, Japanese, Korean, Simplified and Traditional Chinese, Spanish and Indonesian.

## Install

1. On your phone, open the [download page](https://github.com/OKuRojiKizui/character-birthdays/releases/latest) and download the `.apk` file.
2. Open the file. If Android asks, allow installing from this source.
3. Open Hoshibi and allow notifications.

The app comes with a set of characters. You can change them, delete them or add your own.

## Keep it up to date

Both buttons are in Settings > App updates.

| Button | What you get |
| --- | --- |
| Check for updates | A new version of the app |
| Update characters | Only new characters, pictures and corrected birthdays |

Your own characters, pictures and changes are kept.

## Common questions

**Can I use it for another game?**
Yes. Settings > Start over > Delete all data empties the app, and updates then add no characters. You can bring the original ones back in the same place.

**How do I move everything to another phone?**
Use Settings > Send to another phone > Send data. On the other phone, install the app, tap Import data and open the file.

**A translation is wrong. Can I correct it?**
Please do. The words are in `app/src/main/res/values-*/strings.xml`.

## Is it safe?

All of the app's code is in this repository, so you can check each of these points.

- **Internet:** used only when you tap an update button. The app then reads this repository's releases and downloads what you asked for. See [Updates.kt](app/src/main/java/app/charbirthday/Updates.kt).
- **Your data:** the app never uploads your characters, pictures or notes. They leave it only when you send or back them up yourself. If Android's own backup is on, Android may include them in your device backup.
- **No tracking:** no ads, analytics or crash reports. The only libraries are Kotlin and Google's AndroidX and Compose. See [build.gradle.kts](app/build.gradle.kts).
- **Your photos:** the app sees only the pictures you pick, not your gallery.

These are the permissions in [AndroidManifest.xml](app/src/main/AndroidManifest.xml):

| Permission | Why it is needed |
| --- | --- |
| Notifications | Birthday reminders |
| Exact alarms, run at startup | Reminders on time, also after a restart; widgets that take turns on the hour |
| Internet | Updates of the app and the characters |
| Install apps | Passing a downloaded update to Android, which always asks you first |

### Check your download

Version 1.13, `Hoshibi-1.13.apk`

- SHA-256 of the file: `281d366f6775b3923ed11921673a63574bf776802c92d527ccf0864ab26561a8`
- SHA-256 of the signing certificate: `1b7a62de9ded646a3fe89efd259477da973632b8c3a9908e623b38d682a06105`

GitHub shows the file's SHA-256 on the release page too. Android refuses an update signed with another key.

## For developers

You need JDK 17 and Android SDK 35.

    ./gradlew testDebugUnitTest assembleDebug

The signing key is not published, so your own build cannot be installed over the released app. Uninstall that one first.

The characters that come with the app are in `app/src/main/assets/pack.zip`, a file made with Save backup in the app.

<details>
<summary>Publishing new characters (for the owner of this repository)</summary>

1. Change the characters in the app, then tap Settings > Save backup. This makes a `.zip` file.
2. Open the [Characters release](https://github.com/OKuRojiKizui/character-birthdays/releases/tag/characters), choose Edit, add the file and save. The app takes the `.zip` file that was added last.
3. Keep the tag `characters` and keep "Set as a pre-release" on. Otherwise the update buttons stop working properly.

Everything in the file becomes public, including notes.

</details>

## License

The code is under the [MIT License](LICENSE).

Hoshibi is an unofficial fan app. Character names and artwork, including the pictures in `pack.zip` and the data made from them, belong to their owners and are **not** covered by that license. If you own something here and want it removed, please open an issue.

Also included: the Anuphan font ([SIL Open Font License](app/src/main/assets/OFL-Anuphan.txt)) and face detection data from lbpcascade_animeface by nagadomi ([MIT License](app/src/main/res/raw/animeface_license.txt)).

---

## ภาษาไทย

Hoshibi เป็นแอป Android ที่จำวันเกิดตัวละครในเกมให้คุณ แจ้งเตือนเมื่อใกล้ถึงวัน และแสดงภาพตัวละครบนหน้าจอหลัก

**[ดาวน์โหลด Hoshibi](https://github.com/OKuRojiKizui/character-birthdays/releases/latest)** · Android 9 ขึ้นไป · ฟรี ไม่มีโฆษณา ไม่ต้องสมัครบัญชี

### ทำอะไรได้บ้าง

- แจ้งเตือนในวันเกิด ล่วงหน้า 1 วัน และล่วงหน้า 7 วัน ตามเวลาที่คุณตั้ง
- มีวิดเจ็ต 4 แบบ สีเปลี่ยนตามภาพของตัวละคร
- ใส่ได้หลายภาพต่อตัวละคร และมีปฏิทินที่แสดงหน้าตัวละคร
- ในวันเกิดจะมีดาวโปรยและคำอวยพร
- ถ้าเกิดวันเดียวกัน ตัวละครจะสลับกันแสดงในวิดเจ็ต แตะ "+1" เพื่อดูตัวถัดไป
- เพิ่มตัวละครที่ยังไม่ทราบวันเกิดไว้ก่อนได้
- เลือกได้ 8 ภาษา รวมภาษาไทย

### ติดตั้ง

1. เปิดลิงก์ดาวน์โหลดด้านบนในมือถือ แล้วโหลดไฟล์ `.apk`
2. เปิดไฟล์ ถ้า Android ถาม ให้อนุญาตการติดตั้งจากแหล่งนี้
3. เปิด Hoshibi แล้วอนุญาตการแจ้งเตือน

ถ้าแอปยังไม่เป็นภาษาไทย เปลี่ยนได้ที่ Settings > Language

### อัปเดต

ทั้งสองปุ่มอยู่ที่ ตั้งค่า > อัปเดตแอป

- **ตรวจหาอัปเดต** รับแอปรุ่นใหม่
- **อัปเดตตัวละคร** รับเฉพาะตัวละคร ภาพ และวันเกิดที่แก้ใหม่

ตัวละคร ภาพ และสิ่งที่คุณแก้เองจะยังอยู่

### ใช้กับเกมอื่น หรือย้ายเครื่อง

- **ใช้กับเกมอื่น:** กด ตั้งค่า > เริ่มใหม่ > ล้างข้อมูลทั้งหมด แล้วเพิ่มตัวละครของคุณเอง
- **ย้ายไปเครื่องอื่น:** กด ตั้งค่า > ส่งไปเครื่องอื่น > ส่งข้อมูล แล้วเปิดไฟล์นั้นด้วยปุ่ม นำเข้าข้อมูล ในเครื่องใหม่

### ปลอดภัยไหม

โค้ดทั้งหมดอยู่ในหน้านี้ ตรวจได้ทุกข้อ

- ใช้อินเทอร์เน็ตเฉพาะตอนที่คุณกดปุ่มอัปเดต
- แอปไม่อัปโหลดตัวละคร ภาพ หรือบันทึกของคุณ ข้อมูลจะออกจากแอปเมื่อคุณส่งหรือสำรองเอง ถ้าเปิดการสำรองข้อมูลของ Android ไว้ Android อาจรวมข้อมูลแอปไปด้วย
- ไม่มีโฆษณาหรือตัวติดตามการใช้งาน
- แอปเห็นเฉพาะภาพที่คุณเลือก ไม่ได้ดูทั้งคลังภาพ
- Android จะถามคุณก่อนติดตั้งอัปเดตทุกครั้ง

แอปนี้แฟน ๆ ทำขึ้นเอง ไม่ใช่ของทางการ ชื่อและภาพตัวละครเป็นของเจ้าของลิขสิทธิ์
