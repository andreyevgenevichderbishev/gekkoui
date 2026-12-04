# Выпуск и подпись Gekko UI

Идентификатор приложения — `com.example.flashlight.absolute`. Перед публикацией
обновления увеличьте `versionCode` в `app/build.gradle.kts` и используйте прежний
постоянный ключ приложения. Архив первого выпуска 2.0 (сборка 12) хранится в
`release/v2.0/`.

## Сборка и упаковка

Запустите в PowerShell из корня проекта. В `$code` подставьте номер собираемого
выпуска из `app/build.gradle.kts`.

```powershell
$env:JAVA_HOME = "$env:USERPROFILE\.jdks\jdk-17"
$tools = "$env:LOCALAPPDATA\Android\Sdk\build-tools\35.0.0"
$code = 14

.\gradlew.bat :app:assembleRelease :app:lintRelease :app:testReleaseUnitTest
if ($LASTEXITCODE -ne 0) { throw 'Release verification failed.' }

python .\tools\package-release.py `
  --apk app/build/outputs/apk/release/app-release-unsigned.apk `
  --version-code $code `
  --mapping app/build/outputs/mapping/release/mapping.txt `
  --build-tools $tools
```

Для версии 2.0 и номера 14 скрипт создаст `release/v2.0-14/` с APK, исходниками,
`mapping.txt` и `SHA256SUMS.txt`. Используйте сборку и упаковку подряд, чтобы
исходники в ZIP соответствовали APK. Скрипт сверяет манифест, выравнивание,
отсутствие подписи, содержимое встроенных материалов и идентификатор R8. При
упаковке AAPT2 сокращает имена ресурсов и объединяет одинаковые записи в таблице.
Скрипт исключает из APK метаданные Gradle и VCS, выравнивает APK и сверяет
числовые ID, варианты ресурсов и содержимое остальных файлов с выходом Gradle.
Существующая папка выпуска защищена от перезаписи. Для проверки инструмента
можно передать `--out-dir` с отдельным новым каталогом.

Если нужен App Bundle, добавьте `:app:bundleRelease` к сборке и передайте
`--aab app/build/outputs/bundle/release/app-release.aab` вместе с
`--bundletool` и путём к `bundletool-all.jar`. Для APK bundletool не требуется.

## Подпись APK

Запустите в интерактивном PowerShell из корня проекта. Команды ниже используют
готовый комплект сборки 25 и постоянный ключ предыдущего выпуска.

```powershell
$code = 25
$dir = ".\release\v2.0-$code"
powershell.exe -NoProfile -ExecutionPolicy Bypass -File .\tools\sign-release.ps1 `
  -JavaHome "$env:USERPROFILE\.jdks\jdk-17" `
  -BuildTools "$env:LOCALAPPDATA\Android\Sdk\build-tools\35.0.0" `
  -Keystore "$env:USERPROFILE\GekkoSigning\gekko-release.p12" -Alias gekko `
  -VersionCode $code `
  -UnsignedApk "$dir\Gekko-UI-2.0-$code-unsigned.apk" `
  -OutputApk "$dir\Gekko-UI-2.0-$code.apk"
```

Пароль запросит apksigner. Скрипт сверит номер сборки перед подписью, проверит
подпись и запишет SHA-256 готового APK. Сверьте отпечаток сертификата со
своим предыдущим релизом перед обновлением.
Для сборки с Android 7.0+ apksigner использует схемы v2/v3. Скрипт отключает v4
для потоковой установки, поэтому для скачивания достаточно подписанного APK.

Перед публикацией установите подписанный APK на телефон и проверьте UI0–UI3,
оба поля яркости, инструкции, «Разблокировать» и «Записать» с фонарём.
Опубликуйте подписанный APK, его `.sha256` и соответствующий архив исходников.
Сохраните `mapping.txt` вместе с комплектом выпуска.
