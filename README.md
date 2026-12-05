# Gekko UI

Gekko UI настраивает налобные фонари «Яркий Луч» Gekko 1.0 и Gekko 1.1W через вспышку Android-смартфона. Приложение кодирует настройки в последовательность световых импульсов. Светодиод фонаря принимает сигнал, а драйвер записывает выбранный профиль в EEPROM.

## Скачать APK

| Версия | Android | Особенности | Скачать |
| --- | --- | --- | --- |
| **Gekko UI 2.0 (25) Lite** | **7.0+** | Kotlin, 2026. Компактная сборка со стандартными элементами Android. | [APK](https://github.com/andreyevgenevichderbishev/gekkoui/releases/download/v2.0-25/Gekko-UI-2.0-25.apk) · [Релиз](https://github.com/andreyevgenevichderbishev/gekkoui/releases/tag/v2.0-25) |
| **Gekko UI 2.0 (20)** | **6.0+** | Kotlin, 2026. Интерфейс Material Design. | [APK](https://github.com/andreyevgenevichderbishev/gekkoui/releases/download/v2.0-20/Gekko-UI-2.0-20.apk) · [Релиз](https://github.com/andreyevgenevichderbishev/gekkoui/releases/tag/v2.0-20) |
| **Gekko UI 1.3** | **6.0+** | Архивная Java-версия. Первые сборки Java-линейки появились в 2022 году. | [APK](https://github.com/andreyevgenevichderbishev/gekkoui/releases/download/v1.3/Gekko-UI-1.3.apk) · [Релиз](https://github.com/andreyevgenevichderbishev/gekkoui/releases/tag/v1.3) |

Для Android 7.0 и новее подойдёт Lite. На Android 6.0 используйте сборку 20. Сборки 20 и 25 имеют один идентификатор приложения, поэтому Android устанавливает 25 как обновление поверх 20. Версия 1.3 устанавливается отдельно.

Обе сборки 2.0 переписаны с Java на Kotlin с помощью ИИ. В них вспышки идут по абсолютному расписанию. Моменты переключения отсчитываются от начала передачи, поэтому задержки отдельных переключений не сдвигают весь сигнал. Это позволяет ускорить запись на совместимых смартфонах.

## Как пользоваться

1. В версии 2.0 выберите модель фонаря и профиль UI0–UI3.
2. Настройте команды кнопки, яркость в мА или лм и нужные опции, например память режима, подсветку или маяк.
3. Переведите фонарь в режим оптической записи по встроенной инструкции. Поднесите вспышку смартфона к оптике фонаря и нажмите «Разблокировать».
4. После подтверждения на фонаре нажмите «Записать». Если связь нестабильна, измените длительность импульса или поправку в настройках передачи и повторите проверку.

Для работы нужен смартфон со вспышкой и фонарь с поддержкой оптической настройки. Инструкция и помощь в версии 2.0 доступны без интернета на русском и английском.

## Исходники

- [2.0 (25) Lite](https://github.com/andreyevgenevichderbishev/gekkoui/tree/release/lite-25)
- [2.0 (20) Material Design](https://github.com/andreyevgenevichderbishev/gekkoui/tree/release/eeprom-20)
- [1.3 Java, архив](https://github.com/andreyevgenevichderbishev/gekkoui/tree/v1.3)

Автор приложения — Андрей Дербышев (AEDe). Оптическую настройку предусмотрел разработчик драйвера Inferion. Исходный код распространяется по [GNU GPL v3](LICENSE).
