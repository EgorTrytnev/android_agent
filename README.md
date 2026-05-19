# Egoridze Android Voice Agent

Android-приложение, которое превращает телефон в локального голосового агента:

- слушает wake word,
- записывает голосовую команду,
- распознает речь на устройстве,
- определяет intent,
- управляет музыкой и приложениями,
- отвечает голосом через TTS.

## Что реализовано

В проект был добавлен полноценный Android-native пайплайн вместо Python runtime внутри APK.

### 1. Фоновый voice-agent сервис

Добавлен foreground service `VoiceAgentService`, который:

- непрерывно держит микрофонный цикл,
- работает по состояниям `Idle -> WakeListening -> CommandCapturing -> Transcribing -> Executing -> Speaking -> Error`,
- при детекте wake word временно ставит музыку на паузу,
- после выполнения информационных команд может возобновить воспроизведение.

Основной файл:

- [app/src/main/java/com/example/egoridze/agent/service/VoiceAgentService.kt](/Users/egortrytnev/AndroidStudioProjects/Egoridze/app/src/main/java/com/example/egoridze/agent/service/VoiceAgentService.kt)

### 2. Wake word на TFLite

Добавлен `TfliteWakeWordEngine`, который:

- загружает `.tflite` модель из `assets`,
- принимает PCM16 mono 16 kHz,
- обрабатывает кадры по `1280` сэмплов, это `80 ms`,
- использует threshold `0.5`,
- использует cooldown `1500 ms`, чтобы не срабатывать подряд слишком часто.

Файлы:

- [app/src/main/java/com/example/egoridze/agent/audio/WakeWordEngine.kt](/Users/egortrytnev/AndroidStudioProjects/Egoridze/app/src/main/java/com/example/egoridze/agent/audio/WakeWordEngine.kt)
- [app/src/main/assets/models/wakeword/hey_rex.tflite](/Users/egortrytnev/AndroidStudioProjects/Egoridze/app/src/main/assets/models/wakeword/hey_rex.tflite)

### 3. Запись и захват голосовой команды

После wake word приложение:

- хранит `500 ms` pre-roll в ring buffer,
- записывает до `4 s` команды,
- завершает запись раньше, если после речи наступает `800 ms` тишины.

Файлы:

- [app/src/main/java/com/example/egoridze/agent/audio/ShortRingBuffer.kt](/Users/egortrytnev/AndroidStudioProjects/Egoridze/app/src/main/java/com/example/egoridze/agent/audio/ShortRingBuffer.kt)
- [app/src/main/java/com/example/egoridze/agent/audio/CommandCaptureEngine.kt](/Users/egortrytnev/AndroidStudioProjects/Egoridze/app/src/main/java/com/example/egoridze/agent/audio/CommandCaptureEngine.kt)

### 4. STT через `whisper.cpp`

В проект подключен нативный `whisper.cpp` через JNI и CMake:

- официальный исходник добавлен в `app/src/main/cpp/third_party/whisper.cpp`,
- создан JNI bridge,
- Kotlin-обертка вызывает нативную расшифровку,
- модель загружается из внутреннего хранилища приложения.

Файлы:

- [app/src/main/cpp/CMakeLists.txt](/Users/egortrytnev/AndroidStudioProjects/Egoridze/app/src/main/cpp/CMakeLists.txt)
- [app/src/main/cpp/whisper_jni.cpp](/Users/egortrytnev/AndroidStudioProjects/Egoridze/app/src/main/cpp/whisper_jni.cpp)
- [app/src/main/java/com/example/egoridze/agent/audio/WhisperContext.kt](/Users/egortrytnev/AndroidStudioProjects/Egoridze/app/src/main/java/com/example/egoridze/agent/audio/WhisperContext.kt)
- [app/src/main/java/com/example/egoridze/agent/audio/WhisperCppSpeechToTextEngine.kt](/Users/egortrytnev/AndroidStudioProjects/Egoridze/app/src/main/java/com/example/egoridze/agent/audio/WhisperCppSpeechToTextEngine.kt)

### 5. Intent parser

Сделан rule-first parser без обязательного LLM:

- `Play`
- `Pause`
- `Next`
- `Previous`
- `WhatTime`
- `OpenApp(appId)`
- `Unsupported`

Сейчас v1 распознает команды вроде:

- `включи музыку`
- `пауза`
- `следующий трек`
- `предыдущий`
- `который час`
- `открой Telegram`

Файлы:

- [app/src/main/java/com/example/egoridze/agent/intent/IntentResolver.kt](/Users/egortrytnev/AndroidStudioProjects/Egoridze/app/src/main/java/com/example/egoridze/agent/intent/IntentResolver.kt)
- [app/src/main/java/com/example/egoridze/agent/intent/RuleFirstIntentResolver.kt](/Users/egortrytnev/AndroidStudioProjects/Egoridze/app/src/main/java/com/example/egoridze/agent/intent/RuleFirstIntentResolver.kt)

### 6. Управление музыкой через active MediaSession

Добавлена работа со сторонними музыкальными приложениями через:

- `NotificationListenerService`,
- `MediaSessionManager`,
- `MediaController.TransportControls`.

Поддержаны действия:

- play,
- pause,
- next,
- previous.

Если активной сессии нет, для `Play` приложение пытается запустить выбранное preferred music app и затем повторить команду воспроизведения.

Файлы:

- [app/src/main/java/com/example/egoridze/agent/media/ActiveMediaSessionNotificationListener.kt](/Users/egortrytnev/AndroidStudioProjects/Egoridze/app/src/main/java/com/example/egoridze/agent/media/ActiveMediaSessionNotificationListener.kt)
- [app/src/main/java/com/example/egoridze/agent/media/AndroidMediaSessionClient.kt](/Users/egortrytnev/AndroidStudioProjects/Egoridze/app/src/main/java/com/example/egoridze/agent/media/AndroidMediaSessionClient.kt)
- [app/src/main/java/com/example/egoridze/agent/media/SystemMediaControlGateway.kt](/Users/egortrytnev/AndroidStudioProjects/Egoridze/app/src/main/java/com/example/egoridze/agent/media/SystemMediaControlGateway.kt)

### 7. TTS

Добавлен системный `TextToSpeech`:

- приоритет русской локали,
- fallback на системную локаль,
- ожидание окончания озвучки до завершения цикла команды.

Файл:

- [app/src/main/java/com/example/egoridze/agent/audio/TtsResponder.kt](/Users/egortrytnev/AndroidStudioProjects/Egoridze/app/src/main/java/com/example/egoridze/agent/audio/TtsResponder.kt)

### 8. UI для управления агентом

Текущий экран умеет:

- запускать и останавливать сервис,
- показывать состояние агента,
- проверять разрешения,
- открывать настройки notification listener,
- импортировать whisper-модель,
- выбирать preferred music app,
- задавать alias map для `OpenApp`,
- показывать последний transcript, intent и action result.

Файлы:

- [app/src/main/java/com/example/egoridze/MainActivity.kt](/Users/egortrytnev/AndroidStudioProjects/Egoridze/app/src/main/java/com/example/egoridze/MainActivity.kt)
- [app/src/main/java/com/example/egoridze/ui/AgentScreen.kt](/Users/egortrytnev/AndroidStudioProjects/Egoridze/app/src/main/java/com/example/egoridze/ui/AgentScreen.kt)
- [app/src/main/java/com/example/egoridze/ui/AgentViewModel.kt](/Users/egortrytnev/AndroidStudioProjects/Egoridze/app/src/main/java/com/example/egoridze/ui/AgentViewModel.kt)

## Какие модели используются

Важно разделить две части:

- wake word сейчас собран как чистый TFLite bundle,
- STT пока остается на `whisper.cpp` + `ggml` весах, потому что это отдельный inference engine.

### Каноничная схема для текущего Android-проекта

#### 1. Wake frontend, обязательные TFLite-модели

Для `openWakeWord`-совместимой стриминговой предобработки нужны **обе** frontend-модели:

- [app/src/main/assets/models/wakeword/melspectrogram.tflite](/Users/egortrytnev/AndroidStudioProjects/Egoridze/app/src/main/assets/models/wakeword/melspectrogram.tflite)
- [app/src/main/assets/models/wakeword/embedding_model.tflite](/Users/egortrytnev/AndroidStudioProjects/Egoridze/app/src/main/assets/models/wakeword/embedding_model.tflite)

Их роль:

- `melspectrogram.tflite` переводит PCM16 `16 kHz mono` в mel-спектрограмму,
- `embedding_model.tflite` переводит mel-окна `76 x 32` в embedding-векторы размера `96`.

Эти два файла должны быть одинаковыми для всех wake-model тестов. Менять их имеет смысл только если вы сознательно переходите на другой frontend bundle.

#### 2. Wake classifier, отдельная сменяемая TFLite-модель

Поверх frontend-моделей используется один classifier `.tflite`, который и решает, услышали ли мы wake phrase.

Базовый встроенный вариант:

- [app/src/main/assets/models/wakeword/hey_rex.tflite](/Users/egortrytnev/AndroidStudioProjects/Egoridze/app/src/main/assets/models/wakeword/hey_rex.tflite)

Что теперь поддерживает приложение:

- bundled classifier из `assets`,
- импорт своей wake-model через UI,
- возврат к bundled-модели кнопкой `Use bundled wake`.

Импортированная wake-модель копируется в:

- `filesDir/models/wakeword/`

То есть для отладки на телефоне вы можете держать frontend фиксированным, а менять только classifier и сразу смотреть `Wake self-check`, `wake score` и реальные срабатывания.

Если рядом в папке еще лежат старые `.onnx` файлы, текущий код их **не использует**. Рабочая ветка приложения сейчас ориентирована только на TFLite wake bundle.

#### 3. STT engine и веса

Для распознавания речи проект сейчас использует:

- `whisper.cpp` как нативный движок,
- `ggml` модель как весовой файл.

Базовый встроенный вариант:

- [app/src/main/assets/models/STT/ggml-base.bin](/Users/egortrytnev/AndroidStudioProjects/Egoridze/app/src/main/assets/models/STT/ggml-base.bin)

Импортированная whisper-модель копируется в:

- `filesDir/models/stt/`

### Что именно нужно скачать, если собирать модельный набор с нуля

Обязательный минимум для текущего кода:

1. `melspectrogram.tflite`
2. `embedding_model.tflite`
3. Один wake classifier `.tflite`, стартово `hey_rex.tflite`
4. `ggml-base.bin` для STT

Опционально для отладки:

1. Один или два reference wake classifier `.tflite`, чтобы сравнить ваш `hey_rex` с заведомо рабочим openWakeWord classifier
2. `ggml-tiny.bin` как быстрый fallback
3. `ggml-small.bin` как quality-upgrade после успешной проверки `base`

Если вы хотите, я дальше могу помочь отдельно составить “где какой файл искать”, но на уровне кода проект сейчас ожидает именно эти имена и форматы.

### Как это работает в приложении

Wake word:

1. `melspectrogram.tflite` и `embedding_model.tflite` читаются из `assets`.
2. Wake classifier берется либо из импортированного файла, либо из bundled `hey_rex.tflite`.
3. Bundled classifier при первом использовании копируется в `filesDir/models/wakeword/hey_rex.tflite`, чтобы и bundled, и imported сценарии шли по одной логике.

STT:

1. По умолчанию выбрана встроенная `ggml-base.bin`.
2. При первом реальном использовании она копируется в `filesDir/models/stt/ggml-base.bin`.
3. Если пользователь импортирует свою `.bin` модель, она получает приоритет над встроенной.

### Как добавить свои модели через UI

Wake model:

1. Открываете приложение.
2. Нажимаете `Import wake model`.
3. Выбираете локальный `.tflite` classifier.
4. Файл копируется в `filesDir/models/wakeword/`.
5. Имя файла сохраняется в настройках приложения.

Whisper model:

1. Открываете приложение.
2. Нажимаете `Import whisper model`.
3. Выбираете локальный `.bin` файл.
4. Файл копируется в `filesDir/models/stt/`.
5. Имя файла сохраняется в настройках приложения.

Таблица выбора:

| Модель | Когда брать | Плюсы | Минусы | Моя рекомендация |
| --- | --- | --- | --- | --- |
| `ggml-tiny.bin` | Очень слабый или старый телефон, быстрый прототип | Самая быстрая, меньше нагрузка на CPU и RAM | Хуже качество распознавания, сильнее ошибается на русском и в шуме | Брать, если `base` работает слишком медленно |
| `ggml-base.bin` | Универсальный v1 для большинства Android-устройств | Хороший баланс скорости и качества | Медленнее `tiny`, но все еще заметно легче `small` | Лучший стартовый вариант для этого проекта |
| `ggml-small.bin` | Мощный телефон, если нужен более высокий quality STT | Лучше понимает сложную речь, акцент и шум | Тяжелее по памяти и latency | Имеет смысл только после проверки `base` на реальном устройстве |
| `ggml-tiny.en.bin` | Только английский интерфейс и английские команды | Быстрее multilingual-аналогов | Для русского не подходит | Не рекомендую для вашего сценария |
| `ggml-base.en.bin` | Только английские команды | Чуть выгоднее на английском | Русский не поддерживает как основной сценарий | Не рекомендую для вашего сценария |

Практические рекомендации по выбору:

- Если агент должен понимать русские голосовые команды, выбирайте multilingual модели без `.en`.
- Для первого реального запуска на телефоне начинайте с `ggml-base.bin`.
- Если увидите слишком большую задержку на команде, попробуйте `ggml-tiny.bin`.
- Если задержка приемлемая, но хочется лучшее качество распознавания, пробуйте `ggml-small.bin`.
- Для команд вроде `включи музыку`, `пауза`, `который час`, `открой Telegram` чаще всего достаточно `ggml-base.bin`.

Код:

- [app/src/main/java/com/example/egoridze/agent/audio/ModelFileHelper.kt](/Users/egortrytnev/AndroidStudioProjects/Egoridze/app/src/main/java/com/example/egoridze/agent/audio/ModelFileHelper.kt)
- [app/src/main/java/com/example/egoridze/agent/storage/AgentPreferences.kt](/Users/egortrytnev/AndroidStudioProjects/Egoridze/app/src/main/java/com/example/egoridze/agent/storage/AgentPreferences.kt)
- [app/src/main/java/com/example/egoridze/ui/AgentViewModel.kt](/Users/egortrytnev/AndroidStudioProjects/Egoridze/app/src/main/java/com/example/egoridze/ui/AgentViewModel.kt)

## Будут ли модели работать

Короткий честный ответ: **скорее всего да, но wake word и STT еще нужно проверить на реальном Android-устройстве**.

### Что уже подтверждено

- проект собирается в debug APK,
- unit tests проходят,
- androidTest APK собирается,
- `whisper.cpp` реально компилируется под:
  - `arm64-v8a`
  - `armeabi-v7a`
  - `x86`
  - `x86_64`
- `hey_rex.tflite` уже лежит в `assets` и подключен к TFLite runtime,
- встроенная `ggml-base.bin` уже лежит в `assets`,
- встроенная whisper-модель автоматически доступна как default-вариант,
- импорт пользовательской модели через UI реализован.

### Что еще не подтверждено живым прогоном

- фактическая точность `hey_rex.tflite` на Android-микрофоне,
- насколько хорошо выбранный threshold `0.5` подходит для вашего голоса и устройства,
- стабильность детекта в шумной комнате,
- реальная скорость `ggml-base.bin` на вашем телефоне,
- качество русской речи именно на выбранной whisper-модели,
- корректность управления конкретными музыкальными приложениями на вашем телефоне.

### Мой вывод по текущему состоянию

#### Wake word

Должен заработать, потому что:

- используется именно ваш `.tflite` файл,
- аудио подается в ожидаемом формате `16 kHz mono`,
- длина кадра выбрана под стандартный openWakeWord сценарий `1280` сэмплов.

Но возможна донастройка:

- threshold,
- логика выбора выходного score,
- чувствительность к шуму.

#### STT

Должен заработать даже без ручного импорта модели, потому что:

- `whisper.cpp` успешно встроен и собирается,
- JNI слой подключен,
- аудио конвертируется в `FloatArray`,
- встроенная модель автоматически копируется во внутреннее хранилище приложения,
- пользовательская модель тоже может быть подключена из UI.

Но есть нюанс:

- сейчас safest path для вас это именно `ggml-base.bin`,
- код UI ориентирован на `.bin` файл,
- я не проверял на устройстве latency и качество конкретно на русском.

## Что именно не переносилось из Python

В Android-приложение **не переносились** Python-зависимости:

- `openwakeword`
- `onnxruntime`
- `faster-whisper`
- `ctranslate2`
- `sounddevice`

Причина:

- это тяжело и нестабильно для прямой упаковки в Android APK,
- на Android надежнее нативный стек:
  - TFLite для wake word,
  - `AudioRecord` для микрофона,
  - `whisper.cpp` для STT,
  - системный `TextToSpeech` для ответа.

## Какие разрешения и компоненты добавлены

В `AndroidManifest.xml` добавлены:

- `RECORD_AUDIO`
- `FOREGROUND_SERVICE`
- `FOREGROUND_SERVICE_MICROPHONE`
- `POST_NOTIFICATIONS`
- foreground `VoiceAgentService`
- `NotificationListenerService` для media control

Файл:

- [app/src/main/AndroidManifest.xml](/Users/egortrytnev/AndroidStudioProjects/Egoridze/app/src/main/AndroidManifest.xml)

## Тесты

Добавлены unit tests:

- [RuleFirstIntentResolverTest.kt](/Users/egortrytnev/AndroidStudioProjects/Egoridze/app/src/test/java/com/example/egoridze/agent/intent/RuleFirstIntentResolverTest.kt)
- [VoiceAgentStateMachineTest.kt](/Users/egortrytnev/AndroidStudioProjects/Egoridze/app/src/test/java/com/example/egoridze/agent/state/VoiceAgentStateMachineTest.kt)
- [SystemMediaControlGatewayTest.kt](/Users/egortrytnev/AndroidStudioProjects/Egoridze/app/src/test/java/com/example/egoridze/agent/media/SystemMediaControlGatewayTest.kt)
- [WakeWordCooldownGateTest.kt](/Users/egortrytnev/AndroidStudioProjects/Egoridze/app/src/test/java/com/example/egoridze/agent/audio/WakeWordCooldownGateTest.kt)

Добавлен instrumented test:

- [AppManifestInstrumentedTest.kt](/Users/egortrytnev/AndroidStudioProjects/Egoridze/app/src/androidTest/java/com/example/egoridze/AppManifestInstrumentedTest.kt)

Успешно выполнены:

- `./gradlew :app:assembleDebug`
- `./gradlew :app:testDebugUnitTest`
- `./gradlew :app:assembleDebugAndroidTest`

## Как запустить

1. Установить APK.
2. Выдать `RECORD_AUDIO`.
3. Выдать `POST_NOTIFICATIONS`.
4. Включить `Notification Listener` для приложения.
5. При желании нажать `Import wake model` для своего classifier `.tflite` и `Import whisper model` для своей `.bin` STT-модели.
6. Выбрать preferred music app.
7. При необходимости добавить alias для `OpenApp`.
8. Нажать `Start agent`.

## Ограничения текущей версии

- LLM fallback пока не реализован, только интерфейс и заглушка.
- Intent parser rule-based.
- Для `OpenApp` лучше руками настроить alias map.
- VAD здесь простой, на основе амплитуды и тишины, без отдельной ML VAD модели.
- Управление музыкой зависит от того, публикует ли конкретное приложение корректную active media session.

## Что я рекомендую проверить следующим шагом

1. Прогнать wake word на реальном устройстве и подобрать threshold.
2. Проверить `ggml-base.bin` на вашей целевой модели телефона.
3. Протестировать Spotify, YouTube Music и другой нужный плеер.
4. Если latency окажется высокой, попробовать `ggml-tiny.bin`.
5. Если rule-based parser станет тесным, подключить LLM fallback как отдельный необязательный слой.
