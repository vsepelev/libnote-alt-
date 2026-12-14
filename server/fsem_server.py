import base64
import hashlib
import hmac
import json
import os
import re
import secrets
import sqlite3
import ssl
import threading
import time
import urllib.request
from datetime import datetime
from http.server import BaseHTTPRequestHandler, HTTPServer

HOST = "0.0.0.0"
PORT = 8000
DB_PATH = "fsem_registry.db"
UPDATE_INTERVAL_SEC = 86400  # автопроверка новой редакции раз в 24 часа

SHARED_SECRET = b"Libnote_FSEM_2026_Secure_Key_#9821"

# Актуальные ссылки на выгрузку реестра экстремистских материалов Минюста РФ (CSV)
MINJUST_FSEM_URLS = (
    "https://minjust.gov.ru/uploaded/files/exportfsm.csv",
    "https://minjust.gov.ru/ru/extremist-materials/export/",
)

BOOK_MARKERS = (
    "книг", "брошюр", "печатн", "издан", "сборник",
    "повест", "сочинен", "учебн", "пособи", "диссертац"
)

NOISE_MARKERS = (
    "исключен", "видеоролик", "видеофайл", "видеозапис",
    "аудиофайл", "аудиозапис", "музыкальн", "текст песни",
    "vk.com", "vkontakte", "youtube.com", "odnoklassniki",
    "livejournal", "интернет-ресурс", "интернет-сайт",
    "листовк", "плакат", "демотиватор", "фотографи", "графическ"
)

PUBLISHERS = {
    "бадр", "витязь", "сад", "умма", "ummah", "русская правда",
    "алгоритм", "алгоритм книга", "яуза пресс", "центрполиграф",
    "родович", "диля", "ансар", "новый свет", "камерон", "девиз",
    "наука", "свекрасаф", "традиция", "сфера", "источник", "мир"
}

BASE_BLOCKED_ROOTS = (
    "книга единобожия", "китаб ат-таухид", "ат-тамими", "ат тамими",
    "мухаммад ибн сулейман", "ибн абд аль-ваххаб", "отведение сомнений",
    "три основы", "крепость мусульманина", "личность мусульманина",
    "сады праведных", "жизнь пророка", "мубаракфури", "рисале-и нур", "саид нурси",
    "система ислама", "набхани", "хизб ут-тахрир", "хизб-ут-тахрир",
    "майн кампф", "mein kampf", "моя борьба", "гитлер", "геббельс", "гимлер", "розенберг",
    "доктрина фашизма", "муссолини", "удар русских богов", "истархов",
    "поваренная книга анархиста", "азбука домашнего терроризма",
    "международное еврейство", "генри форд", "протоколы сионских мудрецов",
    "свидетели иеговы", "саентология", "дианетика", "хаббард",
    "славяно-арийские веды", "кощуны финиста", "трехлебов",
    "фсб взрывает россию", "литвиненко", "реструкт", "марцинкевич",
    "экстремизм", "экстремист", "терроризм", "суицид", "самоубийств", "наркотик"
)

DB_LOCK = threading.Lock()


def _keystream(key: bytes, iv: bytes, length: int) -> bytes:
    out = bytearray()
    counter = 0
    while len(out) < length:
        block = hashlib.sha256(key + iv + counter.to_bytes(4, "big")).digest()
        out.extend(block)
        counter += 1
    return bytes(out[:length])


def encrypt_payload(plain_dict: dict) -> dict:
    raw = json.dumps(plain_dict, ensure_ascii=False).encode("utf-8")
    iv = secrets.token_bytes(16)
    stream = _keystream(SHARED_SECRET, iv, len(raw))
    cipher = bytes(a ^ b for a, b in zip(raw, stream))
    mac = hmac.new(SHARED_SECRET, iv + cipher, hashlib.sha256).hexdigest()
    return {
        "iv": base64.b64encode(iv).decode("ascii"),
        "data": base64.b64encode(cipher).decode("ascii"),
        "hmac": mac
    }


def decrypt_payload(envelope: dict) -> dict:
    iv = base64.b64decode(envelope["iv"])
    cipher = base64.b64decode(envelope["data"])
    received_mac = envelope["hmac"]

    expected_mac = hmac.new(SHARED_SECRET, iv + cipher, hashlib.sha256).hexdigest()
    if not hmac.compare_digest(expected_mac, received_mac):
        raise ValueError("Нарушена целостность пакета (неверный HMAC)")

    stream = _keystream(SHARED_SECRET, iv, len(cipher))
    plain = bytes(a ^ b for a, b in zip(cipher, stream))
    return json.loads(plain.decode("utf-8"))


def normalize(text: str) -> str:
    text = text.lower().replace("ё", "е")
    text = re.sub(r"[^a-zа-я0-9\s-]", " ", text)
    return re.sub(r"\s+", " ", text).strip()


def init_db():
    with DB_LOCK, sqlite3.connect(DB_PATH) as conn:
        conn.execute("PRAGMA journal_mode=WAL;")
        conn.execute("""
            CREATE TABLE IF NOT EXISTS banned_books (
                title_hash TEXT PRIMARY KEY,
                norm_title TEXT NOT NULL,
                edition_date TEXT NOT NULL
            )
        """)
        conn.execute("CREATE INDEX IF NOT EXISTS idx_norm_title ON banned_books(norm_title)")
        conn.execute("""
            CREATE TABLE IF NOT EXISTS editions_log (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                file_hash TEXT UNIQUE,
                checked_at TEXT NOT NULL,
                new_items_added INTEGER NOT NULL,
                total_books INTEGER NOT NULL
            )
        """)
        conn.commit()


def clean_csv_content(raw_bytes: bytes) -> set[str]:
    try:
        content = raw_bytes.decode("utf-8")
    except UnicodeDecodeError:
        content = raw_bytes.decode("cp1251", errors="ignore")

    # Игнорируем HTML-страницы заглушек, если сервер вернул не CSV
    head_sample = content[:500].lower()
    if "<!doctype html" in head_sample or "<html" in head_sample:
        return set()

    quote_pattern = re.compile(r'(?:""|«|")([^"»]{5,120})(?:""|»|")')
    cleaned = set()

    for line in content.splitlines():
        low = line.lower()
        if any(noise in low for noise in NOISE_MARKERS):
            continue
        if not any(marker in low for marker in BOOK_MARKERS):
            continue

        for match in quote_pattern.finditer(line):
            title = normalize(match.group(1))
            if len(title) >= 5 and title not in PUBLISHERS:
                cleaned.add(title)

    return cleaned


def sync_edition_to_db(raw_bytes: bytes) -> bool:
    file_hash = hashlib.sha256(raw_bytes).hexdigest()
    now_iso = datetime.now().strftime("%Y-%m-%d %H:%M:%S")

    with DB_LOCK, sqlite3.connect(DB_PATH) as conn:
        if conn.execute("SELECT 1 FROM editions_log WHERE file_hash = ?", (file_hash,)).fetchone():
            print(f"[DB] Редакция актуальна (хеш {file_hash[:10]}...).")
            return True

        titles = clean_csv_content(raw_bytes)
        if not titles:
            return False

        added_count = 0
        for t in titles:
            t_hash = hmac.new(SHARED_SECRET, t.encode("utf-8"), hashlib.sha256).hexdigest()
            cur = conn.execute(
                "INSERT OR IGNORE INTO banned_books (title_hash, norm_title, edition_date) VALUES (?, ?, ?)",
                (t_hash, t, now_iso)
            )
            added_count += cur.rowcount

        total = conn.execute("SELECT COUNT(*) FROM banned_books").fetchone()[0]
        conn.execute(
            "INSERT INTO editions_log (file_hash, checked_at, new_items_added, total_books) VALUES (?, ?, ?, ?)",
            (file_hash, now_iso, added_count, total)
        )
        conn.commit()
        print(f"[DB] Загружена новая редакция: +{added_count} книг (всего в БД: {total}).")
        return True


def _download_with_tls_fallback(url: str) -> bytes:
    req = urllib.request.Request(
        url,
        headers={"User-Agent": "Mozilla/5.0 (compatible; LibnoteFsemSync/1.0)"}
    )
    try:
        ctx = ssl.create_default_context()
        with urllib.request.urlopen(req, timeout=20, context=ctx) as resp:
            return resp.read()
    except ssl.SSLError:
        # Минцифры/российские сертификаты могут отсутствовать в системном хранилище Python
        unverified_ctx = ssl._create_unverified_context()
        with urllib.request.urlopen(req, timeout=20, context=unverified_ctx) as resp:
            return resp.read()


def background_sync_worker():
    while True:
        synced = False
        for url in MINJUST_FSEM_URLS:
            try:
                raw_bytes = _download_with_tls_fallback(url)
                if sync_edition_to_db(raw_bytes):
                    synced = True
                    break
            except Exception as e:
                print(f"[DB] Не удалось загрузить реестр с {url}: {e}")

        if not synced and os.path.exists("fsem.csv"):
            try:
                with open("fsem.csv", "rb") as f:
                    sync_edition_to_db(f.read())
            except Exception as e:
                print(f"[DB] Ошибка чтения локального fsem.csv: {e}")

        time.sleep(UPDATE_INTERVAL_SEC)


def check_text_in_db(conn: sqlite3.Connection, text: str) -> tuple[bool, str]:
    norm = normalize(text)
    if not norm:
        return False, ""

    t_hash = hmac.new(SHARED_SECRET, norm.encode("utf-8"), hashlib.sha256).hexdigest()
    row = conn.execute("SELECT norm_title FROM banned_books WHERE title_hash = ?", (t_hash,)).fetchone()
    if row:
        return True, f"Запрещено в РФ (реестр Минюста): «{row[0]}»"

    sub_row = conn.execute(
        "SELECT norm_title FROM banned_books WHERE length(norm_title) >= 8 AND instr(?, norm_title) > 0 LIMIT 1",
        (norm,)
    ).fetchone()
    if sub_row:
        return True, f"Совпадение с запрещённым материалом: «{sub_row[0]}»"

    for root in BASE_BLOCKED_ROOTS:
        if root in norm:
            return True, "Доступ к материалу ограничен законодательством РФ"

    return False, ""


class EncryptedFsemHandler(BaseHTTPRequestHandler):
    def _send_encrypted(self, data: dict, status: int = 200):
        encrypted = encrypt_payload(data)
        body = json.dumps(encrypted, ensure_ascii=False).encode("utf-8")
        self.send_response(status)
        self.send_header("Content-Type", "application/json; charset=utf-8")
        self.send_header("Content-Length", str(len(body)))
        self.end_headers()
        self.wfile.write(body)

    def do_POST(self):
        if self.path != "/secure-filter":
            self.send_response(404)
            self.end_headers()
            return

        length = int(self.headers.get("Content-Length", 0))
        raw = self.rfile.read(length).decode("utf-8")

        try:
            req_data = decrypt_payload(json.loads(raw))
            query = req_data.get("query", "")
            books = req_data.get("books", [])

            with DB_LOCK, sqlite3.connect(DB_PATH) as conn:
                query_blocked, reason = check_text_in_db(conn, query)
                if query_blocked:
                    self._send_encrypted({
                        "query_blocked": True,
                        "reason": reason,
                        "blocked_ids": [b.get("id") for b in books]
                    })
                    return

                blocked_ids = []
                for b in books:
                    combined = f"{b.get('title', '')} {b.get('authors', '')} {b.get('description', '')}"
                    is_bad, _ = check_text_in_db(conn, combined)
                    if is_bad:
                        blocked_ids.append(b.get("id"))

                self._send_encrypted({
                    "query_blocked": False,
                    "reason": "",
                    "blocked_ids": blocked_ids
                })
        except Exception as e:
            self._send_encrypted({"error": str(e)}, status=400)


if __name__ == "__main__":
    init_db()
    threading.Thread(target=background_sync_worker, daemon=True).start()
    server = HTTPServer((HOST, PORT), EncryptedFsemHandler)
    print(f"[FSEM] Защищённый Python-сервер с БД SQLite запущен на http://127.0.0.1:{PORT}")
    server.serve_forever()
