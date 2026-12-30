# Publishing on Google Play

Answers, texts and steps for Play Console. Policies were checked on 30 December 2026.

## 1. Before the first upload

Two choices cannot be changed later: the package name `com.gigaflow.voice` and whether you let Google Play manage the app signing key. Keep the default, Play App Signing. You then sign uploads with your own upload key, which Google can reset if you lose it.

Create the upload key. `keytool` asks for a password and your name:

```bash
keytool -genkeypair -keystore ~/.android/quadriceps-upload.jks -alias upload -keyalg RSA -keysize 4096 -validity 10000
```

Save the same password in the macOS Keychain. The command asks for it:

```bash
security add-generic-password -a "$USER" -s quadriceps-upload -w
```

Build the bundle:

```bash
UPLOAD_KEYSTORE="$HOME/.android/quadriceps-upload.jks" UPLOAD_KEY_ALIAS=upload UPLOAD_KEYSTORE_PASSWORD="$(security find-generic-password -s quadriceps-upload -w)" ./gradlew :app:test :app:lintRelease :app:bundleRelease
```

Upload `app/build/outputs/bundle/release/app-release.aab`. Raise `versionCode` in `app/build.gradle.kts` before every later upload. Back up the key file and never commit it.

People who installed an APK from this repository have a different signature. They must uninstall it before installing from Google Play, which deletes their history.

## 2. Store listing

Category: Productivity. Contact email: required by Google and visible to everyone, so use an address you are happy to publish. Default language: English (United States).

| Asset | File |
| --- | --- |
| Icon, 512 × 512 | [play-icon.png](preview/play-icon.png) |
| Feature graphic, 1024 × 500 | [play-feature.png](preview/play-feature.png) |
| Phone screenshots, 720 × 1395 | [recording](preview/recording.png), [transcript](preview/transcript.png), [history](preview/history.png), [settings](preview/settings.png) |

Do not mention other brands, prices or rankings in the listing. The comparison with Wispr Flow belongs in the README only.

### English (default)

Title:

```text
Quadriceps Flow: Voice Typing
```

Short description:

```text
Speak instead of typing. Offline voice input in English and Russian.
```

Full description:

```text
Tap the microphone button, speak, and your words appear in the text field you are using. Quadriceps Flow works with your current keyboard in messengers, notes, email and other apps.

HOW IT WORKS
• Tap a text field. The microphone button appears with the keyboard.
• Speak for up to five minutes in English or Russian.
• Tap ✓ to insert the text at the cursor, or ✕ to discard the recording.

WORKS OFFLINE
Speech is recognized on your phone, even in airplane mode. The app has no internet permission, account, ads or analytics.

USEFUL DETAILS
• Punctuation and capital letters are added for you.
• Recent dictations are kept on the phone, so you can copy a text again or repeat the recognition.
• The button can be moved, and it stays hidden in password fields.
• If a field does not accept the text, it is copied to the clipboard.

ACCESSIBILITY SERVICE
Quadriceps Flow uses the AccessibilityService API to show the microphone button when the keyboard opens and to insert your dictation into the active text field. To do this, it checks which field is active, whether it is a password field, and reads its text and cursor position. This data is not saved or shared. The app asks for your consent first, and you can turn the service off at any time in Android settings.

REQUIREMENTS
A 64-bit phone with Android 10 or later. The speech model is included, so the download is about 190 MB. A phone with at least 4 GB of memory is recommended.
```

### Russian

Title:

```text
Quadriceps Flow: диктовка
```

Short description:

```text
Говорите вместо набора. Диктовка без интернета на русском и английском.
```

Full description:

```text
Нажмите кнопку микрофона, говорите, и слова появятся в текстовом поле. Quadriceps Flow работает вместе с вашей клавиатурой в мессенджерах, заметках, почте и других приложениях.

КАК ЭТО РАБОТАЕТ
• Коснитесь текстового поля. Вместе с клавиатурой появится кнопка микрофона.
• Говорите до пяти минут по-русски или по-английски.
• Нажмите ✓, чтобы вставить текст у курсора, или ✕, чтобы удалить запись.

БЕЗ ИНТЕРНЕТА
Речь распознаётся на телефоне, даже в авиарежиме. У приложения нет доступа в интернет, аккаунтов, рекламы и аналитики.

ПОЛЕЗНЫЕ МЕЛОЧИ
• Пунктуация и заглавные буквы расставляются сами.
• Последние диктовки хранятся на телефоне: текст можно скопировать ещё раз, а запись распознать повторно.
• Кнопку можно передвинуть, в полях для паролей она скрыта.
• Если поле не принимает текст, он копируется в буфер обмена.

СЛУЖБА СПЕЦИАЛЬНЫХ ВОЗМОЖНОСТЕЙ
Quadriceps Flow использует AccessibilityService API, чтобы показывать кнопку микрофона вместе с клавиатурой и вставлять продиктованный текст в активное поле. Для этого служба определяет активное поле, проверяет, не пароль ли это, и читает его текст и положение курсора. Эти данные не сохраняются и не передаются. Сначала приложение попросит согласие, а службу можно отключить в настройках Android в любой момент.

ТРЕБОВАНИЯ
64-битный телефон с Android 10 или новее. Модель распознавания входит в приложение, поэтому загрузка занимает около 190 МБ. Рекомендуется не менее 4 ГБ памяти.
```

## 3. App content

| Form | Answer |
| --- | --- |
| Privacy policy | `https://github.com/gulldan/Quadriceps-Flow/blob/master/PRIVACY.md` |
| Ads | No |
| App access | All functionality is available without special access |
| Target audience | 18 and over is the simplest choice. Including children adds the Families requirements |
| Data safety: does the app collect or share user data? | No. Google counts data as collected only when it leaves the device |
| Government, financial or health features | None |
| Content rating | Utility. Answer No to violence, sexual content, gambling and user communication |

## 4. Accessibility declaration

The app is not a tool made for people with disabilities, so `isAccessibilityTool` stays unset and Play Console asks for a declaration.

- **Core purpose:** app functionality, voice typing.
- **Why the API is needed:**

```text
Quadriceps Flow is a voice typing app. The AccessibilityService API lets it (1) show a microphone button over the current app when a text field is focused and the keyboard is open, (2) hide the button in password fields, and (3) read the active field's text and cursor position and insert the dictation there. The user keeps their own keyboard, and no other Android API allows this. The service acts only after the user taps the button. Screen text is not stored or shared. The app has no internet permission.
```

- **Video:** record the phone screen, upload it to YouTube as unlisted and paste the link. Show these steps in one take:
  1. Open the freshly installed app and tap **Turn on**. Hold on the disclosure long enough to read it in full.
  2. Tap **Not now**. Show that the service is still off.
  3. Tap **Turn on** again, tap **Agree**, and turn on the service in Android settings.
  4. Return, allow the microphone, open a messenger or notes app, and tap a text field.
  5. Dictate a sentence, tap **✓** and show the inserted text.

## 5. Release

1. Create the app in Play Console and complete the sections above.
2. Upload the bundle to **Internal testing** and install it from the test link. Check dictation once, because this build has Google’s signature.
3. A personal developer account created after 13 November 2023 must run a **closed test with at least 12 testers for 14 days in a row** before it can request production access.
4. Read the pre-launch report, then send the release to production with a staged rollout.

Android 17 turns off services that are not accessibility tools when the owner enables Advanced Protection. Dictation cannot work on those phones.
