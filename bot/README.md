# Тренажёр: проверка ответов на тест

Присылаете Telegram-боту фото вопроса с вариантами, бот отвечает:

```
Правильный D: первые три слова

Короткое пояснение, почему (можно отключить).
```

## Запуск на компьютере

1. Установите Python 3.10+ с [python.org](https://www.python.org/downloads/) (на Windows отметьте «Add Python to PATH»).
2. Откройте терминал в этой папке и выполните:
   ```
   python -m venv .venv
   .venv\Scripts\activate        # Windows
   source .venv/bin/activate     # macOS / Linux
   pip install -r requirements.txt
   ```
3. Скопируйте `.env.example` в `.env` и впишите токен бота, свой Telegram ID и ключ OpenAI.
4. Запустите: `python bot.py`. Пока окно открыто, бот работает.

## Настройки в `.env`

- `SHOW_EXPLANATION=0` — только «Правильный D: ...», без пояснения.
- `OPENAI_MODEL` — модель (по умолчанию `gpt-6.3-astra`). Дешевле: `gpt-6.2-sol` или `gpt-6-luna`.

Бот отвечает только пользователю с `ALLOWED_USER_ID`, остальных игнорирует.

## Android-приложение

Папка `android/` — приложение «Тренажёр»: камера + кнопка «Проверить». Фото уходит в OpenAI, ответ показывается на экране и приходит вам в Telegram от вашего бота.
APK собирается автоматически на GitHub: вкладка Actions → «Build Android APK» → последний запуск → Artifacts → `ExamTrainer-apk`.
