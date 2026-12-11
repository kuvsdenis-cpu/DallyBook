import os
import sys
import shutil
import json
import time
import hashlib
import urllib.parse
import urllib.request
import re
import subprocess

BASE_DIR = os.getcwd()
ASSETS_DIR = os.path.join(BASE_DIR, 'app', 'src', 'main', 'assets')
IMAGES_DIR = os.path.join(ASSETS_DIR, 'images')
CONTENT_DIR = os.path.join(ASSETS_DIR, 'content')
STORIES_DIR = os.path.join(CONTENT_DIR, 'stories')
CATALOG_FILE = os.path.join(CONTENT_DIR, 'catalog.json')
AUDIO_DIR = os.path.join(ASSETS_DIR, 'audio')
DOWNLOADS_DIR = os.path.join(os.environ.get('USERPROFILE', os.path.expanduser('~')), 'Downloads')
FRESH_SECONDS = int(os.environ.get('FRESH_SECONDS', 34 * 3600))

# ================= НАСТРОЙКИ ОЗВУЧКИ (SILERO) =================
# ИЗМЕНЕНО: 48000 -> 24000. Silero v4_ru нативно обучен на 24000 Гц.
# При 48000 модель делает апсемплинг и даёт «песок/вибрацию» на высоких частотах.
SAMPLE_RATE = 24000
PAUSE_MS = 450             # пауза между кадрами, мс
SILERO_SPEAKER = "kseniya" # baya / aidar / xenia / eugene / random
# ИЗМЕНЕНО: 64 -> 96. На 24000 Гц 64 kbps даёт шорох, 96 — запас.
MP3_BITRATE = 96

# Метки ударений после словаря:
#   "silero" - конвертировать в плюс-метки Silero (плюс ПЕРЕД ударной гласной)
#   "strip"  - убрать полностью
#   "acute"  - комбинирующий акут U+0301 (на будущее)
STRESS_MODE = "silero"

# ================= НАСТРОЙКИ СЖАТИЯ КАРТИНОК =================
IMG_MAX_WIDTH = 800
IMG_JPEG_QUALITY = 75
STYLE = ("Classic children's picture book illustration, hand-drawn watercolor with colored pencil shading, visible paper texture, soft ink outlines, warm cozy light, detailed homey background. "
         "Dally: blond boy 6 y.o., blue baseball cap with yellow lightning bolt, small blond bangs under the cap, blue eyes, gap-tooth smile, green t-shirt with green pixel cube. "
         "Terrier Knopka. ")
STYLE_TAIL = " Hand-painted watercolor storybook art, soft outlines, warm palette, 2D illustration."

DEFAULTS = {"title": "Без названия", "moral": "", "color": "#cccccc", "free": False,
            "tags": [], "minutes": 5, "chars": [], "private": False,
            "cover": "", "isNew": True, "type": "normal"}
# ИЗМЕНЕНО: добавлены "private" и "free", иначе при --sync приватность слетает на False
META_KEYS = ["title", "moral", "color", "tags", "minutes", "chars", "type", "private", "free"]

# ================= ЗАГРУЗКА ПРОМПТОВ ПЕРСОНАЖЕЙ =================
CHARACTERS_FILE = os.path.join(CONTENT_DIR, 'characters.json')
CHARACTERS = {}
CHARACTERS_NEGATIVE = {}

def load_characters():
    """Загружает промпты персонажей из characters.json"""
    global CHARACTERS, CHARACTERS_NEGATIVE
    if not os.path.exists(CHARACTERS_FILE):
        print(f"⚠️  Файл characters.json не найден: {CHARACTERS_FILE}")
        return
    try:
        with open(CHARACTERS_FILE, 'r', encoding='utf-8') as f:
            data = json.load(f)
        for key, value in data.items():
            if key.endswith('_negative'):
                CHARACTERS_NEGATIVE[key.replace('_negative', '')] = value
            elif key != 'global_style':
                CHARACTERS[key] = value
        print(f"✅ Загружено {len(CHARACTERS)} промптов персонажей")
    except Exception as e:
        print(f"❌ Ошибка загрузки characters.json: {e}")

def substitute_characters_in_prompt(prompt, story_chars=None):
    """Заменяет имена персонажей в промпте на их полные описания"""
    if not CHARACTERS:
        return prompt
    result = prompt
    sorted_names = sorted(CHARACTERS.keys(), key=len, reverse=True)
    for name in sorted_names:
        pattern = r'\b' + re.escape(name) + r'\b'
        if re.search(pattern, result, re.IGNORECASE):
            result = re.sub(pattern, CHARACTERS[name], result, flags=re.IGNORECASE)
    return result

def get_negative_prompt(story_chars=None):
    """Собирает негативный промпт из всех персонажей в истории"""
    if not CHARACTERS_NEGATIVE:
        return ""
    negatives = []
    if story_chars:
        for char in story_chars:
            char_clean = char.strip()
            if char_clean in CHARACTERS_NEGATIVE:
                negatives.append(CHARACTERS_NEGATIVE[char_clean])
    negatives.append("blurry, low quality, distorted, deformed, ugly, bad anatomy, bad proportions, watermark, text, signature")
    # ИЗМЕНЕНО: было "negicates" (опечатка) -> "negatives"
    return ", ".join(negatives)

# Загружаем персонажей при старте
load_characters()

# ================= СЛОВАРЬ ПРОИЗНОШЕНИЯ (компактно: слово=произношение) =================
# ИЗМЕНЕНО: убраны пробелы внутри слов (Ра зруши'тель -> Разруши'тель и т.д.)
_PRON_RAW = """
Даллий=Далл'ий
Кнопка=Кно'пка
Штука=Шту'ка
Пиксель=Пи'ксель
Тобот=То'бот
Тобот Дельта=То'бот Де'льта
Тобот Икс=То'бот Икс
Тобот Вай=То'бот Вай
Тобот Зет=То'бот Зет
Разрушитель=Разруши'тель
Ревдактиль=Ревда'ктиль
Скричер=Скри'чер
Эггман=Э'ггман
Бамблби=Ба'мблби
Оптимус=О'птимус
Гром=Гром
Зелёный Трансформер=Зелёный Трансфо'рмер
Красное Крыло=Кра'сное Крыло
Эхо-Машина=Э'хо-Маши'на
Робот Тихо=Ро'бот Ти'хо
Минифиг=Мини'фиг
Миньоны=Миньо'ны
Маккуин=Макку'ин
Мэтр=Мэтр
Молния Маккуин=Мо'лния Макку'ин
По=По
Шифу=Ши'фу
Бука=Бу'ка
Соня-Сонька=Со'ня-Со'нька
Клякса=Кля'кса
Кропа=Кро'па
Шуршик=Шу'ршик
Тёма=Тё'ма
Соня=Со'ня
Миша=Ми'ша
Стёпка=Стё'пка
Тиха=Ти'ха
Пыхтя=Пыхтя'
Квактович=Квакто'вич
Фитя=Фи'тя
Капля=Ка'пля
Топа=То'па
Мира=Ми'ра
Клик=Клик
Тимофеич=Тимофе'ич
Яша=Я'ша
Агата=Ага'та
Сеня=Се'ня
Фра=Фра
Света=Све'та
Мурка=Му'рка
Лесной Дух=Лесно'й Дух
Голубь=Го'лубь
Том=Том
Анджела=Андже'ла
Бен=Бен
Хэнк=Хэнк
Фея Искра=Фе'я И'скра
Искра=И'скра
Огонёк=Огонё'к
Топтыга=Топты'га
Пушок=Пушо'к
Топоток=Топото'к
Коржик=Ко'ржик
Компот=Компо'т
Карамелька=Караме'лька
Соник=Со'ник
Маршалл=Марша'лл
Акула=Аку'ла
Мишка=Ми'шка
Бабушка Оля=Ба'бушка О'ля
Бабушка Люся=Ба'бушка Лю'ся
Бабушка Нина=Ба'бушка Ни'на
дед Саша=дед Са'ша
Дед Дуб=Дед Дуб
Кузьмич=Кузьми'ч
Тётя Вера=Тё'тя Ве'ра
Михаил Потапыч=Михаи'л Пота'пыч
Настасья Петровна=Наста'сья Петро'вна
Мишутка=Мишу'тка
Иванушка=Ивану'шка
Печка=Пе'чка
Яблоня=Я'блоня
Речка=Ре'чка
Морозко=Моро'зко
Падчерица=Падче'рица
Мачеха=Ма'чеха
Емеля=Еме'ля
Щука=Щу'ка
Царь=Царь
Иван-царевич=Ива'н-царе'вич
Василиса=Васили'са
Илья Муромец=Илья' Му'ромец
Соловей-разбойник=Солове'й-разбо'йник
Князь Владимир=Князь Влади'мир
Марьюшка=Марью'шка
Финист=Фи'нист
Баба-Яга=Ба'ба-Яга'
Царица=Цари'ца
Солдат=Солда'т
Старуха=Стару'ха
Молодой Мороз=Молодо'й Моро'з
Старый Мороз=Ста'рый Моро'з
Серый Волк=Се'рый Волк
Жар-птица=Жар-пти'ца
Елена Прекрасная=Еле'на прекра'сная
Алёнушка=Алё'нушка
Ведьма=Ве'дьма
Купец=Купе'ц
Давид=Дави'д
Голиаф=Голиа'ф
Царь Саул=Царь Сау'л
Самаритянин=Самаритя'нин
Священник=Свяще'нник
Левит=Леви'т
Учитель=Учи'тель
Андрей=Андре'й
Мальчик=Ма'льчик
Даниил=Дании'л
Царь Дарий=Царь Да'рий
Завистники=Зави'стники
Мария=Мария
Иосиф=Ио'сиф
Ангел=А'нгел
Пастухи=Пастухи'
Волхвы=Волхвы'
Иона=Ио'на
Капитан=Капита'н
Кит=Кит
Закхей=Закхе'й
Строители=Строи'тели
Ноеминь=Ноеми'нь
Вооз=Во'оз
Эсфирь=Эсфи'рь
Мардохей=Мардохе'й
Аман=Ама'н
Иов=Иов
Друзья=Друзья'
Павел=Па'вел
Сила=Си'ла
Темничщик=Темни'щщик
Марфа=Ма'рфа
Руфь=Руфь
Хозяин=Хозя'ин
Слуги=Слу'ги
Гости=Го'сти
Старший сын=Ста'рший сын
Младший сын=Мла'дший сын
Колобок=Колобо'к
Маша=Ма'ша
Медведь=Медве'дь
Заяц=За'яц
Лиса=Лиса'
Волк=Волк
Мышка=Мы'шка
Лягушка=Лягу'шка
Коза=Коза'
Козлята=Козля'та
Собаки=Соба'ки
Петух=Пету'х
Журавль=Жура'вль
Дед=Дед
Баба=Ба'ба
Курочка Ряба=Ку'рочка Ря'ба
Сивка-Бурка=Си'вка-Бу'рка
Царевна=Царе'вна
Сестрица Алёнушка=Сестри'ца Алё'нушка
Царевна-лягушка=Царе'вна-лягу'шка
Каша из топора=Ка'ша из топора'
Два Мороза=Два Моро'за
"""

PRONUNCIATION_DICT = {}
for _line in _PRON_RAW.strip().splitlines():
    _line = _line.strip()
    if _line and "=" in _line:
        _k, _v = _line.split("=", 1)
        PRONUNCIATION_DICT[_k.strip()] = _v.strip()

# ================= ЗАВИСИМОСТИ =================
HAS_PIL = False
try:
    from PIL import Image
    HAS_PIL = True
except ImportError:
    pass

def _pip_install(*packages):
    subprocess.check_call([sys.executable, "-m", "pip", "install", *packages])

HAS_TTS = False
try:
    import torch
    import lameenc
    HAS_TTS = True
except ImportError:
    print("⚠️ torch/lameenc не установлены — пробую установить автоматически...")
    try:
        _pip_install("torch", "omegaconf", "lameenc")
        import torch
        import lameenc
        HAS_TTS = True
        print("✅ зависимости установлены")
    except Exception as e:
        print(f"❌ не удалось установить: {e}")

try:
    from tqdm import tqdm
    HAS_TQDM = True
except ImportError:
    try:
        _pip_install("tqdm")
        from tqdm import tqdm
        HAS_TQDM = True
        print("✅ tqdm установлен")
    except Exception:
        HAS_TQDM = False
        print("⚠️ tqdm недоступен — прогресс будет без полосы")


def ensure_dirs():
    os.makedirs(IMAGES_DIR, exist_ok=True)
    os.makedirs(STORIES_DIR, exist_ok=True)
    os.makedirs(AUDIO_DIR, exist_ok=True)
    os.makedirs(CONTENT_DIR, exist_ok=True)


def clean_obj(o):
    if isinstance(o, dict):
        return {k.strip(): clean_obj(v) for k, v in o.items()}
    if isinstance(o, list):
        return [clean_obj(x) for x in o]
    if isinstance(o, str):
        return o.strip()
    return o


def norm_id(v):
    if isinstance(v, int):
        return v
    if isinstance(v, str) and v.strip().isdigit():
        return int(v.strip())
    return None


def story_meta(data):
    m = {}
    for k in META_KEYS:
        if k in data:
            m[k] = data[k]
    return m


def story_path(sid):
    if sid < 100:
        name = "story_" + str(sid).zfill(2) + ".json"
    else:
        name = "story_" + str(sid) + ".json"
    return os.path.join(STORIES_DIR, name)


def prompts_path(sid):
    return os.path.join(BASE_DIR, "prompts_" + str(sid) + ".json")


def download_image(prompt, path, seed):
    url = "https://image.pollinations.ai/prompt/" + urllib.parse.quote(STYLE + prompt + STYLE_TAIL)
    url += "?width=1280&height=768&model=flux&nologo=true&seed=" + str(seed)
    req = urllib.request.Request(url, headers={"User-Agent": "Mozilla/5.0"})
    with urllib.request.urlopen(req, timeout=300) as r:
        data = r.read()
    if len(data) < 1000:
        raise Exception("пустой ответ от генератора")
    with open(path, "wb") as f:
        f.write(data)
    return hashlib.md5(data).hexdigest()


# ================= АВТОИСПРАВЛЕНИЕ ССЫЛОК НА КАРТИНКИ =================
def fix_img_ref(img):
    """Пытается починить битую ссылку на картинку."""
    if not img:
        return None
    name = img.strip().replace('\\', '/')
    if name.lower().startswith('images/'):
        name = name[7:]
    cands = [name]
    low = name.lower()
    if not low.endswith(('.jpg', '.jpeg', '.png', '.webp')):
        if low.endswith('jpg'):
            cands.append(name[:-3] + '.jpg')
        elif low.endswith('jpeg'):
            cands.append(name[:-4] + '.jpg')
        cands.append(name + '.jpg')
    norm = re.sub(r'[^a-zа-яё0-9_]', '', low)
    if norm:
        try:
            for f in os.listdir(IMAGES_DIR):
                if re.sub(r'[^a-zа-яё0-9_]', '', f.lower()) == norm:
                    if os.path.exists(os.path.join(IMAGES_DIR, f)):
                        cands.append(f)
                        break
        except OSError:
            pass
    for c in cands:
        if c and os.path.exists(os.path.join(IMAGES_DIR, c)):
            return c
    return None


def fix_broken_refs(data):
    """Ищет и чинит битые ссылки на картинки в JSON истории."""
    fixed, unresolved = [], []
    def do(fr, label):
        img = fr.get('img')
        if not img:
            return
        if os.path.exists(os.path.join(IMAGES_DIR, img)):
            return
        new = fix_img_ref(img)
        if new:
            fr['img'] = new
            fixed.append((label, img, new))
        else:
            unresolved.append((label, img))
    if data.get('frames'):
        for i, fr in enumerate(data['frames']):
            do(fr, "кадр " + str(i + 1))
    else:
        for ci, ch in enumerate(data.get('chapters', [])):
            for fi, fr in enumerate(ch.get('frames', [])):
                do(fr, "глава " + str(ci + 1) + ", кадр " + str(fi + 1))
    return fixed, unresolved


# ================= ПРОИЗНОШЕНИЕ И НОРМАЛИЗАЦИЯ =================
def apply_pronunciation(text):
    for word in sorted(PRONUNCIATION_DICT.keys(), key=len, reverse=True):
        pronunciation = PRONUNCIATION_DICT[word]
        pattern = re.compile(r'\b' + re.escape(word) + r'\b', re.IGNORECASE)
        text = pattern.sub(pronunciation, text)
    return text


def normalize_text(text):
    text = re.sub(r'\s+', ' ', text).strip()
    text = text.replace('...', '. ')
    text = text.replace('!!', '!')
    text = text.replace('??', '?')
    text = apply_pronunciation(text)
    if STRESS_MODE == "silero":
        text = re.sub(r"([аеёиоуыэюяАЕЁИОУЫЭЮЯ])(['\u0301])", r"+\1", text)
        text = text.replace("'", "")
    elif STRESS_MODE == "acute":
        text = text.replace("'", "\u0301")
    else:
        text = text.replace("'", "").replace("\u0301", "")
    return text


# ================= РАЗМЕТКА КАДРОВ (timeOffsetMs) =================
def iter_frames(data, chrange=None):
    for fr in data.get('frames', []):
        yield fr
    for ci, ch in enumerate(data.get('chapters', [])):
        if chrange is not None and not (chrange[0] <= ci + 1 <= chrange[1]):
            continue
        for fr in ch.get('frames', []):
            yield fr


def build_tts_payload(data, chrange=None):
    """Чистый текст для TTS + границы текста каждого кадра."""
    chunks, frames = [], []
    for fr in iter_frames(data, chrange):
        chunk = normalize_text(" ".join(fr.get('paras', [])))
        if chunk:
            chunks.append(chunk)
            frames.append(fr)
    text = " ".join(chunks)
    spans = []
    p = 0
    for fr, ch in zip(frames, chunks):
        spans.append((fr, p, p + len(ch)))
        p += len(ch) + 1
    return text, spans


# ================= СЖАТИЕ КАРТИНОК =================
def compress_image(path, max_width=IMG_MAX_WIDTH, quality=IMG_JPEG_QUALITY):
    if not HAS_PIL:
        print("   ⚠️ Pillow не установлен - сжатие картинок пропущено")
        return False
    if not path.lower().endswith(('.jpg', '.jpeg', '.png', '.webp')):
        return False
    try:
        original_size = os.path.getsize(path)
        with Image.open(path) as img:
            if img.mode in ('RGBA', 'P', 'LA'):
                img = img.convert('RGB')
            if img.width > max_width:
                ratio = max_width / img.width
                new_height = int(img.height * ratio)
                img = img.resize((max_width, new_height), Image.LANCZOS)
            if path.lower().endswith(('.png', '.webp')):
                jpg_path = os.path.splitext(path)[0] + '.jpg'
            else:
                jpg_path = path
            img.save(jpg_path, 'JPEG', quality=quality, optimize=True)
            if jpg_path != path and os.path.exists(path):
                os.remove(path)
            new_size = os.path.getsize(jpg_path)
            saved_pct = (1 - new_size / original_size) * 100
            print(f"   🗜️ сжато: {original_size // 1024}KB -> {new_size // 1024}KB ({saved_pct:.0f}% экономии)")
            return True
    except Exception as e:
        print(f"   ❌ ошибка сжатия {path}: {e}")
        return False


# ================= ГЕНЕРАЦИЯ АУДИО (SILERO TTS, ТАЙМИНГИ ПО КАДРАМ) =================
SILERO_MODEL = None

def get_silero():
    """Ленивая загрузка модели: один раз скачивается, дальше — из локального кэша."""
    global SILERO_MODEL
    if SILERO_MODEL is None:
        print("🤖 загружаю модель Silero (первый раз — скачается, потом из кэша)...")
        SILERO_MODEL, _ = torch.hub.load(
            "snakers4/silero-models", "silero_tts",
            language="ru", speaker="v4_ru"
        )
        SILERO_MODEL.to("cpu")
    return SILERO_MODEL


# ИЗМЕНЕНО: max_len 1100 -> 1100. Меньше стыков = ровнее звук.
def _split_long_text(text, max_len=800):
    """Режет длинный кадр на куски по предложениям — Silero лучше работает с короткими."""
    if len(text) <= max_len:
        return [text]
    parts = re.split(r'(?<=[.!?…])\s+', text)
    chunks, buf = [], ""
    for p in parts:
        if buf and len(buf) + len(p) + 1 > max_len:
            chunks.append(buf)
            buf = p
        else:
            buf = (buf + " " + p).strip()
    if buf:
        chunks.append(buf)
    return chunks


# НОВОЕ: плавное нарастание и затухание на краях куска — убирает щелчки на стыках
def _fade_in_out(samples, fade_ms=25, sr=SAMPLE_RATE):
    n = int(sr * fade_ms / 1000)
    if samples.numel() < 2 * n:
        return samples
    fade = torch.linspace(0, 1, n)
    out = samples.clone()
    out[:n] *= fade
    out[-n:] *= fade.flip(0)
    return out


def _encode_mp3(samples, sr=SAMPLE_RATE, bitrate=MP3_BITRATE):
    pcm = (samples.clamp(-1, 1).numpy() * 32767).astype("int16")
    enc = lameenc.Encoder()
    enc.set_bit_rate(bitrate)
    enc.set_in_sample_rate(sr)
    enc.set_channels(1)
    enc.set_quality(2)
    data = enc.encode(pcm.tobytes()) + enc.flush()
    return bytes(data)


def _frame_iter(spans):
    for fr, _s, _e in spans:
        yield fr


def generate_audio_with_timings(sid, text, spans):
    out = os.path.join(AUDIO_DIR, "story_" + str(sid).zfill(2) + ".mp3")
    try:
        model = get_silero()
        sr = SAMPLE_RATE
        silence = torch.zeros(int(sr * PAUSE_MS / 1000))
        pieces, offset_ms, done = [], 0, 0

        total = len(spans)
        print(f"   синтез {sid}: {total} кадров с текстом")

        if HAS_TQDM:
            frames_iter = tqdm(_frame_iter(spans), total=total,
                               desc=f"story_{sid}", unit="кадр",
                               ncols=100, leave=True)
        else:
            frames_iter = _frame_iter(spans)

        for idx, fr in enumerate(frames_iter):
            raw = normalize_text(" ".join(fr.get("paras", [])))
            if not raw:
                fr["timeOffsetMs"] = offset_ms if done else 0
                continue
            audio = []
            for chunk in _split_long_text(raw):
                audio.append(model.apply_tts(text=chunk,
                                             speaker=SILERO_SPEAKER,
                                             sample_rate=sr))
            frag = torch.cat(audio)
            # НОВОЕ: плавные края — убирает щелчки между кусками
            frag = _fade_in_out(frag, fade_ms=25)
            fr["timeOffsetMs"] = offset_ms
            pieces.append(frag)
            pieces.append(silence)
            offset_ms += round(frag.numel() / sr * 1000) + PAUSE_MS
            done += 1
            if HAS_TQDM:
                frames_iter.set_postfix({"аудио": f"{offset_ms/1000:.0f}с"})

        if not pieces:
            print(f"   ⚠️ {sid}: нечего озвучивать")
            return False
        full = torch.cat(pieces)
        with open(out, "wb") as f:
            f.write(_encode_mp3(full))
        print(f"   ✅ аудио {sid} готово ({os.path.getsize(out) // 1024} KB), кадров: {done}")
        return True
    except Exception as e:
        print(f"   ❌ ошибка синтеза {sid}: {e}")
        return False


def generate_audio_parallel_timed(items_data):
    """На CPU Silero честнее гонять последовательно — так стабильнее."""
    if not HAS_TTS:
        print("⚠️ Silero недоступна, аудио пропущено")
        return
    total = len(items_data)
    ok = 0
    for idx, (sid, text, spans) in enumerate(items_data):
        print(f"\n🎙️ [{idx+1}/{total}] история {sid}")
        if generate_audio_with_timings(sid, text, spans):
            ok += 1
    print(f"\n🏁 готово аудио: {ok}/{total}")


# ================= КАТАЛОГ =================
def load_catalog():
    candidates = [CATALOG_FILE, os.path.join(ASSETS_DIR, 'catalog.json')]
    for p in candidates:
        if os.path.exists(p):
            try:
                with open(p, 'r', encoding='utf-8-sig') as f:
                    data = json.load(f)
                if isinstance(data, list):
                    return clean_obj(data), p
            except Exception as e:
                print("ошибка чтения каталога " + p + ": " + str(e))
    return [], None


def save_catalog(by_id, cat_path):
    if os.path.exists(cat_path):
        shutil.copy2(cat_path, cat_path + ".bak")
    with open(cat_path, 'w', encoding='utf-8') as f:
        json.dump(sorted(by_id.values(), key=lambda x: x.get('id', 0)), f, ensure_ascii=False, indent=2)
    print("каталог обновлён: " + cat_path + " (" + str(len(by_id)) + " записей, бекап .bak)")


def fresh_images():
    now = time.time()
    files = []
    for f in os.listdir(DOWNLOADS_DIR):
        if f.lower().endswith(('.jpg', '.jpeg', '.png', '.webp')):
            if (now - os.path.getmtime(os.path.join(DOWNLOADS_DIR, f))) < FRESH_SECONDS:
                files.append(f)
    return sorted(files, key=lambda f: os.path.getmtime(os.path.join(DOWNLOADS_DIR, f)))


def parse_arg(a):
    if ':' in a:
        sid, ch = a.split(':', 1)
        if '-' in ch:
            lo, hi = ch.split('-', 1)
            return int(sid), (int(lo), int(hi))
        return int(sid), (int(ch), int(ch))
    return int(a), None


def embed_meta():
    catalog, cat_path = load_catalog()
    by_id = {}
    for c in catalog:
        cid = norm_id(c.get('id'))
        if cid is not None:
            by_id[cid] = c
    n = 0
    for fn in sorted(os.listdir(STORIES_DIR)):
        if not fn.endswith('.json'):
            continue
        p = os.path.join(STORIES_DIR, fn)
        try:
            with open(p, 'r', encoding='utf-8-sig') as f:
                data = clean_obj(json.load(f))
        except Exception:
            continue
        sid = norm_id(data.get('id'))
        meta = by_id.get(sid)
        if not meta:
            continue
        changed = False
        for k in META_KEYS:
            if k in meta and data.get(k) != meta[k]:
                data[k] = meta[k]
                changed = True
        if changed:
            with open(p, 'w', encoding='utf-8') as f:
                json.dump(data, f, ensure_ascii=False, indent=1)
            n += 1
            print("мета вписана: story_" + str(sid))
    print("готово, файлов обновлено: " + str(n))


def rebuild_catalog():
    catalog, cat_path = load_catalog()
    if cat_path is None:
        cat_path = CATALOG_FILE
    by_id = {}
    for c in catalog:
        cid = norm_id(c.get('id'))
        if cid is not None:
            by_id[cid] = c
    added = 0
    for fn in sorted(os.listdir(STORIES_DIR)):
        if not fn.endswith('.json'):
            continue
        try:
            with open(os.path.join(STORIES_DIR, fn), 'r', encoding='utf-8-sig') as f:
                data = clean_obj(json.load(f))
        except Exception:
            continue
        sid = norm_id(data.get('id'))
        if sid is None:
            continue
        meta = by_id.get(sid, {"id": sid})
        for k, v in DEFAULTS.items():
            meta.setdefault(k, v)
        meta.update(story_meta(data))
        meta['id'] = sid
        if data.get('audio'):
            meta['audio'] = data['audio']
        first = data.get('frames') or (data.get('chapters') or [{}])[0].get('frames', [])
        if first and first[0].get('img') and not meta.get('cover'):
            meta['cover'] = first[0]['img']
        if sid not in by_id:
            added += 1
        by_id[sid] = meta
    save_catalog(by_id, cat_path)
    print("восстановлено из stories: " + str(added) + " историй")


# ================= СТАТИСТИКА =================
def stats_report():
    if not os.path.isdir(STORIES_DIR):
        print("папка историй не найдена: " + STORIES_DIR)
        return
    total = 0
    audio_ok, audio_no = [], []
    img_full, img_part = [], []
    fixable = []
    unresolved = []
    for fn in sorted(os.listdir(STORIES_DIR)):
        if not fn.endswith('.json'):
            continue
        try:
            with open(os.path.join(STORIES_DIR, fn), 'r', encoding='utf-8-sig') as f:
                data = clean_obj(json.load(f))
        except Exception:
            continue
        sid = norm_id(data.get('id'))
        if sid is None:
            continue
        total += 1
        out_file = os.path.join(AUDIO_DIR, "story_" + str(sid).zfill(2) + ".mp3")
        if os.path.exists(out_file) and os.path.getsize(out_file) > 1000:
            audio_ok.append(sid)
        else:
            audio_no.append(sid)
        fixed, unres = fix_broken_refs(data)
        problems = []
        if data.get('frames'):
            for i, fr in enumerate(data['frames']):
                if not fr.get('img'):
                    problems.append(f"кадр {i + 1}: img не вписан (пусто)")
        else:
            for ci, ch in enumerate(data.get('chapters', [])):
                for fi, fr in enumerate(ch.get('frames', [])):
                    if not fr.get('img'):
                        problems.append(f"глава {ci + 1}, кадр {fi + 1}: img не вписан (пусто)")
        for label, old, new in fixed:
            fixable.append((sid, label, old, new))
        for label, img in unres:
            problems.append(f"{label}: файла нет: {img}")
        if problems or fixable:
            img_part.append(sid)
            for p in problems:
                unresolved.append((sid, p, ""))
    print("\n" + "=" * 60)
    print("📊 СТАТИСТИКА ПО ИСТОРИЯМ")
    print("=" * 60)
    print(f"Всего историй:                 {total}")
    print(f"С аудио:                       {len(audio_ok)}")
    print(f"Без аудио:                     {len(audio_no)}")
    print(f"Полностью с картинками:        {len(img_full)}")
    print(f"С проблемами по картинкам:     {len(img_part)}")
    print(f"Битых ссылок:                  {len(fixable) + len(unresolved)}")
    print(f"   из них исправимо автофиксом: {len(fixable)}")
    if audio_no:
        print(f"\n❌ Без аудио ({len(audio_no)}): {', '.join(map(str, audio_no))}")
    if fixable:
        print(f"\n🔧 Исправимо автофиксом ({len(fixable)}):")
        for sid, label, old, new in fixable:
            print(f"   story_{sid} {label}: '{old}' -> '{new}'")
    hard = [(sid, p) for sid, p, _ in unresolved]
    if hard:
        print(f"\n⚠️ НЕ исправимо автоматически ({len(hard)}):")
        for sid, p in hard:
            print(f"   story_{sid}: {p}")
    if not audio_no and not img_part:
        print("\n🎉 Проблем не найдено: у всех историй есть аудио и картинки.")
    print("=" * 60)


# ================= СВЕРКА (SYNC) =================
def sync_stories():
    ensure_dirs()
    catalog, cat_path = load_catalog()
    if cat_path is None:
        cat_path = CATALOG_FILE
    by_id = {}
    for c in catalog:
        cid = norm_id(c.get('id'))
        if cid is not None:
            by_id[cid] = c
    added, linked, regenerated, fixed_total = 0, 0, 0, 0
    for fn in sorted(os.listdir(STORIES_DIR)):
        if not fn.endswith('.json'):
            continue
        path = os.path.join(STORIES_DIR, fn)
        try:
            with open(path, 'r', encoding='utf-8-sig') as f:
                data = clean_obj(json.load(f))
        except Exception as e:
            print(f"⚠️ не прочитан {fn}: {e}")
            continue
        sid = norm_id(data.get('id'))
        if sid is None:
            print(f"⚠️ {fn}: нет id, пропущен")
            continue
        changed = False
        print(f"--- story_{sid} ---")
        fixed, unres = fix_broken_refs(data)
        if fixed:
            for label, old, new in fixed:
                print(f"   🔧 починена ссылка {label}: '{old}' -> '{new}'")
            fixed_total += len(fixed)
            changed = True
        if unres:
            for label, img in unres:
                print(f"   ⚠️ битая ссылка, не исправима: {label}: {img}")
        if data.get('frames'):
            for i, fr in enumerate(data['frames']):
                name = "s" + str(sid) + "_f" + str(i + 1) + ".jpg"
                if fr.get('img'):
                    if not os.path.exists(os.path.join(IMAGES_DIR, fr['img'])):
                        print(f"   ⚠️ картинка есть в файле, но файла нет: {fr['img']}")
                elif os.path.exists(os.path.join(IMAGES_DIR, name)):
                    fr['img'] = name
                    linked += 1
                    changed = True
                    print(f"   🖼️ вписана картинка: {name}")
        else:
            for ci, ch in enumerate(data.get('chapters', [])):
                cnum = ci + 1
                for fi, fr in enumerate(ch.get('frames', [])):
                    name = "s" + str(sid) + "_c" + str(cnum) + "_f" + str(fi + 1) + ".jpg"
                    if fr.get('img'):
                        if not os.path.exists(os.path.join(IMAGES_DIR, fr['img'])):
                            print(f"   ⚠️ картинка есть в файле, но файла нет: {fr['img']}")
                    elif os.path.exists(os.path.join(IMAGES_DIR, name)):
                        ch['frames'][fi]['img'] = name
                        linked += 1
                        changed = True
                        print(f"   🖼️ вписана картинка: {name}")
        audio = "audio/story_" + str(sid).zfill(2) + ".mp3"
        out_file = os.path.join(AUDIO_DIR, "story_" + str(sid).zfill(2) + ".mp3")
        have_audio = os.path.exists(out_file) and os.path.getsize(out_file) > 1000
        text, spans = build_tts_payload(data)
        if have_audio:
            print("   🔊 аудио на месте — не трогаю")
        elif text.strip():
            if HAS_TTS:
                print("   🔊 аудио отсутствует — генерирую...")
                if generate_audio_with_timings(sid, text, spans):
                    regenerated += 1
                    changed = True
            else:
                print("   ⚠️ аудио отсутствует, но Silero недоступна")
        else:
            print("   (нечего озвучивать)")
        if data.get('audio') != audio:
            data['audio'] = audio
            changed = True
        if changed:
            with open(path, 'w', encoding='utf-8') as f:
                json.dump(data, f, ensure_ascii=False, indent=1)
        meta = by_id.get(sid)
        if meta is None:
            meta = {"id": sid}
            for k, v in DEFAULTS.items():
                meta.setdefault(k, v)
            added += 1
            print("   ➕ добавлена в каталог")
        meta.update(story_meta(data))
        meta['id'] = sid
        if data.get('audio'):
            meta['audio'] = data['audio']
        first = data.get('frames') or (data.get('chapters') or [{}])[0].get('frames', [])
        if first and first[0].get('img') and not meta.get('cover'):
            meta['cover'] = first[0]['img']
        by_id[sid] = meta
    save_catalog(by_id, cat_path)
    print(f"\n✅ сверка завершена: вписано картинок — {linked}, починено ссылок — {fixed_total}, аудио создано — {regenerated}, в каталог добавлено — {added}")
    stats_report()


# ================= ОБРАБОТКА ИСТОРИЙ =================
def process_stories(items, gen):
    ensure_dirs()
    imgs = fresh_images()
    catalog, cat_path = load_catalog()
    if cat_path is None:
        cat_path = CATALOG_FILE
        print("внимание: существующий каталог не найден, будет создан " + cat_path)
    by_id = {}
    for c in catalog:
        cid = norm_id(c.get('id'))
        if cid is not None:
            by_id[cid] = c

    audio_tasks = []
    pending_saves = []
    for sid, chrange in items:
        path = story_path(sid)
        if not os.path.exists(path):
            print("нет файла истории: " + path)
            continue
        with open(path, 'r', encoding='utf-8-sig') as f:
            data = clean_obj(json.load(f))
        fixed, unres = fix_broken_refs(data)
        if fixed:
            for label, old, new in fixed:
                print(f"   🔧 починена ссылка {label}: '{old}' -> '{new}'")
        if unres:
            for label, img in unres:
                print(f"   ⚠️ битая ссылка, не исправима: {label}: {img}")
        prompts = None
        if gen and os.path.exists(prompts_path(sid)):
            with open(prompts_path(sid), 'r', encoding='utf-8') as f:
                prompts = json.load(f)
        targets = []
        if data.get('frames'):
            for i, fr in enumerate(data['frames']):
                if not fr.get('img'):
                    targets.append(('f', i, None, "s" + str(sid) + "_f" + str(i + 1) + ".jpg"))
        else:
            for ci, ch in enumerate(data.get('chapters', [])):
                cnum = ci + 1
                if chrange is not None and not (chrange[0] <= cnum <= chrange[1]):
                    continue
                for fi, fr in enumerate(ch.get('frames', [])):
                    if not fr.get('img'):
                        targets.append(('c', fi, ci, "s" + str(sid) + "_c" + str(cnum) + "_f" + str(fi + 1) + ".jpg"))
        if targets:
            if gen and prompts is not None:
                prev_hash = None
                for target in targets:
                    kind, idx, ci, name = target
                    p = None
                    if kind == 'f':
                        if isinstance(prompts, list) and idx < len(prompts):
                            p = prompts[idx]
                    else:
                        if isinstance(prompts, list) and ci < len(prompts) and isinstance(prompts[ci], list) and idx < len(prompts[ci]):
                            p = prompts[ci][idx]
                    if not p:
                        print("нет промта для " + name)
                        continue
                    dst = os.path.join(IMAGES_DIR, name)
                    # ИЗМЕНЕНО: seed теперь уникален для каждой главы
                    if ci is not None:
                        seed = sid * 10000 + ci * 100 + idx + 1
                    else:
                        seed = sid * 100 + idx + 1
                    try:
                        print("генерирую " + name + " (seed " + str(seed) + ") ...")
                        # ИЗМЕНЕНО: убран лишний 4-й аргумент story_chars (функция принимает 3)
                        h = download_image(p, dst, seed)
                        print(name + " готова")
                        compress_image(dst)
                        if prev_hash and h == prev_hash:
                            print("ВНИМАНИЕ: " + name + " побайтно совпал с предыдущим кадром!")
                        prev_hash = h
                        time.sleep(2)
                    except Exception as e:
                        print("ошибка генерации " + name + ": " + str(e))
                        continue
                    if kind == 'f':
                        data['frames'][idx]['img'] = name
                    else:
                        data['chapters'][ci]['frames'][idx]['img'] = name
            else:
                if len(imgs) < len(targets):
                    print("история " + str(sid) + ": нужно " + str(len(targets)) + " картинок, свежих в Downloads только " + str(len(imgs)))
                    take = []
                else:
                    take = imgs[:len(targets)]
                    imgs = imgs[len(targets):]
                for target, src in zip(targets, take):
                    kind, idx, ci, name = target
                    src_path = os.path.join(DOWNLOADS_DIR, src)
                    shutil.copy2(src_path, os.path.join(IMAGES_DIR, name))
                    try:
                        os.remove(src_path)
                        print(src + " -> " + name + " (оригинал удалён)")
                    except Exception:
                        print(src + " -> " + name + " (не удалось удалить оригинал)")
                    compress_image(os.path.join(IMAGES_DIR, name))
                    if kind == 'f':
                        data['frames'][idx]['img'] = name
                    else:
                        data['chapters'][ci]['frames'][idx]['img'] = name
        else:
            print("история " + str(sid) + ": все кадры уже с картинками")
        audio = "audio/story_" + str(sid).zfill(2) + ".mp3"
        text, spans = build_tts_payload(data, chrange)
        if text.strip():
            audio_tasks.append((sid, text, spans))
            pending_saves.append((path, data))
        data['audio'] = audio
        with open(path, 'w', encoding='utf-8') as f:
            json.dump(data, f, ensure_ascii=False, indent=1)
        print("story_" + str(sid) + ": img + audio вписаны")
        meta = by_id.get(sid, {"id": sid})
        for k, v in DEFAULTS.items():
            meta.setdefault(k, v)
        meta.update(story_meta(data))
        meta['id'] = sid
        meta['audio'] = audio
        first = data.get('frames') or (data.get('chapters') or [{}])[0].get('frames', [])
        if first and first[0].get('img'):
            meta['cover'] = first[0]['img']
        by_id[sid] = meta
    save_catalog(by_id, cat_path)
    if audio_tasks:
        print(f"\n🎙️ Генерация аудио для {len(audio_tasks)} историй...")
        generate_audio_parallel_timed(audio_tasks)
        for path, data in pending_saves:
            with open(path, 'w', encoding='utf-8') as f:
                json.dump(data, f, ensure_ascii=False, indent=1)
        print("   ✅ timeOffsetMs вписаны в кадры")
    print("готово: " + str(len(items)) + " историй")
    stats_report()


# ================= MAIN =================
def main():
    print("=" * 60)
    print("📦 Зависимости:")
    print(f"   Silero (torch+lameenc): {'✅' if HAS_TTS else '❌ (pip install torch lameenc)'}")
    print(f"   Pillow:                 {'✅' if HAS_PIL else '❌ (pip install Pillow) - сжатие картинок отключено'}")
    print(f"   tqdm (прогресс):        {'✅' if HAS_TQDM else '❌ (без полосы)'}")
    print("=" * 60)
    print(f"   Словарь произношения: {len(PRONUNCIATION_DICT)} слов")
    print(f"   Режим ударений: {STRESS_MODE}")
    print(f"   Голос: {SILERO_SPEAKER}, {SAMPLE_RATE} Гц, пауза {PAUSE_MS} мс")
    print("=" * 60)

    if len(sys.argv) <= 1:
        print("Режим по умолчанию: сверка (--sync)\n")
        ensure_dirs()
        sync_stories()
        return
    if '--embed' in sys.argv:
        ensure_dirs()
        embed_meta()
        return
    if '--rebuild' in sys.argv:
        ensure_dirs()
        rebuild_catalog()
        return
    if '--sync' in sys.argv:
        ensure_dirs()
        sync_stories()
        return
    if '--stats' in sys.argv:
        ensure_dirs()
        stats_report()
        return
    if '--all' in sys.argv:
        ensure_dirs()
        catalog, cat_path = load_catalog()
        if not catalog:
            print("Каталог пуст или не найден")
            return
        force_delete = '--force' in sys.argv
        if not force_delete:
            print(f"\n⚠️ Найдено {len(catalog)} историй в каталоге.")
            print("   Существующие аудиофайлы будут УДАЛЕНЫ и сгенерированы заново.")
            print("   Добавьте --force для автоматического подтверждения.\n")
            answer = input("Продолжить? (да/нет): ").strip().lower()
            if answer not in ('да', 'yes', 'y'):
                print("Отмена.")
                return
        deleted = 0
        for f in os.listdir(AUDIO_DIR):
            if f.endswith('.mp3'):
                try:
                    os.remove(os.path.join(AUDIO_DIR, f))
                    deleted += 1
                except Exception as e:
                    print(f"   ⚠️ Не удалось удалить {f}: {e}")
        print(f"🗑️ Удалено старых аудио: {deleted}")
        items = [(c['id'], None) for c in catalog]
        print(f"\n🎙️ Перегенерация аудио для {len(items)} историй...\n")
        process_stories(items, False)
        return
    gen = '--gen' in sys.argv
    items = []
    for a in sys.argv[1:]:
        if a in ('--gen', '--all', '--force'):
            continue
        try:
            items.append(parse_arg(a))
        except Exception:
            print("не понял аргумент: " + a)
    if items:
        process_stories(items, gen)
    else:
        print("использование:")
        print("  python auto_story.py                   — сверка: дозаполнить, починить ссылки, синтез недостающего")
        print("  python auto_story.py 28 29 30          — конкретные истории")
        print("  python auto_story.py 31 --gen          — с генерацией картинок")
        print("  python auto_story.py --sync            — то же, что запуск без аргументов")
        print("  python auto_story.py --stats           — только статистика, без изменений")
        print("  python auto_story.py --all             — перегенерировать ВСЁ аудио")
        print("  python auto_story.py --all --force     — то же, без подтверждения")
        print("  python auto_story.py --embed           — вписать мету из каталога")
        print("  python auto_story.py --rebuild         — восстановить каталог")
        print("  python auto_story.py 203:10            — большая история, глава 10")
        print("  python auto_story.py 203:10-12         — главы 10-12")


main()