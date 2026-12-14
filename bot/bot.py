"""Telegram-бот-тренажёр: присылаете фото вопроса теста, получаете правильный ответ."""

import asyncio
import base64
import logging
import os

import openai
from dotenv import load_dotenv
from openai import OpenAI
from telegram import Update
from telegram.ext import Application, CommandHandler, ContextTypes, MessageHandler, filters

load_dotenv()

TELEGRAM_TOKEN = os.environ["TELEGRAM_TOKEN"]
ALLOWED_USER_ID = int(os.environ["ALLOWED_USER_ID"])
SHOW_EXPLANATION = os.getenv("SHOW_EXPLANATION", "1") == "1"
MODEL = os.getenv("OPENAI_MODEL", "gpt-6.3-astra")

logging.basicConfig(level=logging.INFO, format="%(asctime)s %(levelname)s %(message)s")
log = logging.getLogger("trainer")

client = OpenAI()  # ключ берётся из OPENAI_API_KEY

SYSTEM_PROMPT = """Ты помогаешь готовиться к экзамену. На фото вопрос теста и варианты ответа.
Прочитай вопрос и варианты, определи правильный вариант (или несколько, если в вопросе их несколько).

Ответь строго в таком формате:
Строка 1: «Правильный <буква>: <первые три слова этого варианта>».
Если правильных вариантов несколько, по одной такой строке на каждый.
{explanation}
Если на фото нет вопроса с вариантами или текст не читается, напиши одну строку: «Не удалось прочитать вопрос».
Если варианты не помечены буквами, обозначь их A, B, C, D по порядку сверху вниз."""

EXPLANATION_ON = "Затем пустая строка и одно-два коротких предложения, почему этот ответ верный."
EXPLANATION_OFF = "Больше ничего не пиши."


def ask_ai(image_bytes: bytes, media_type: str) -> str:
    image_b64 = base64.b64encode(image_bytes).decode("utf-8")
    response = client.responses.create(
        model=MODEL,
        instructions=SYSTEM_PROMPT.format(
            explanation=EXPLANATION_ON if SHOW_EXPLANATION else EXPLANATION_OFF
        ),
        input=[{
            "role": "user",
            "content": [
                {"type": "input_image", "image_url": f"data:{media_type};base64,{image_b64}", "detail": "high"},
                {"type": "input_text", "text": "Какой ответ правильный?"},
            ],
        }],
    )
    text = (response.output_text or "").strip()
    return text or "Пустой ответ, попробуйте ещё раз."


def is_allowed(update: Update) -> bool:
    return update.effective_user is not None and update.effective_user.id == ALLOWED_USER_ID


async def start(update: Update, context: ContextTypes.DEFAULT_TYPE) -> None:
    if not is_allowed(update):
        return
    await update.message.reply_text("Пришлите фото вопроса с вариантами ответа.")


async def handle_photo(update: Update, context: ContextTypes.DEFAULT_TYPE) -> None:
    if not is_allowed(update):
        log.warning("Сообщение от чужого пользователя %s проигнорировано", update.effective_user.id)
        return
    message = update.message
    if message.photo:
        file = await message.photo[-1].get_file()  # самое большое разрешение
        media_type = "image/jpeg"
    else:
        file = await message.document.get_file()
        media_type = message.document.mime_type or "image/jpeg"
    image_bytes = bytes(await file.download_as_bytearray())

    await message.chat.send_action("typing")
    try:
        answer = await asyncio.to_thread(ask_ai, image_bytes, media_type)
    except openai.AuthenticationError:
        answer = "Ошибка: неверный ключ OpenAI (OPENAI_API_KEY)."
    except openai.NotFoundError:
        answer = f"Модель {MODEL} не найдена. Поменяйте OPENAI_MODEL в .env."
    except openai.RateLimitError:
        answer = "Лимит запросов или закончился баланс OpenAI. Проверьте Billing."
    except openai.APIStatusError as e:
        log.exception("Ошибка API")
        answer = f"Ошибка нейросети ({e.status_code}). Попробуйте ещё раз."
    except openai.APIConnectionError:
        answer = "Нет связи с нейросетью. Попробуйте ещё раз."
    await message.reply_text(answer)


def main() -> None:
    app = Application.builder().token(TELEGRAM_TOKEN).build()
    app.add_handler(CommandHandler("start", start))
    app.add_handler(MessageHandler(filters.PHOTO | filters.Document.IMAGE, handle_photo))
    log.info("Бот запущен")
    app.run_polling()


if __name__ == "__main__":
    main()
